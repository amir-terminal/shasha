// Run: node --test server/sports-proxy/test/*.test.mjs
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import * as boxerbook from '../src/boxerbook.js';

const fx = (name) => JSON.parse(readFileSync(new URL(`./fixtures/${name}`, import.meta.url), 'utf8'));

test('only televised cards and their big bouts, the better-known boxer first', () => {
  const { games, starts } = boxerbook.schedule(fx('boxerbook-schedule.json'));
  // The Tokyo card has no start time (not televised) and only 4- and 6-rounders: left out.
  assert.ok(!games.some((g) => g.home.name.includes('Chihiro') || g.away.name.includes('Chihiro')));
  const cacace = games.find((g) => g.id === 'boxing/pro:192178');
  assert.equal(cacace.sport, 'fight');
  assert.deepEqual(cacace.league, { id: 'boxing/pro', name: 'Boxing', short: 'BOX' });
  assert.equal(cacace.home.name, 'Nick Ball', 'display order b, a');
  assert.equal(cacace.away.name, 'Anthony Cacace');
  assert.equal(cacace.start, Date.parse('2026-12-19T21:00Z'));
  assert.equal(cacace.round, 'Queensberry Promotions · WBA junior lightweight title');
  assert.deepEqual(cacace.broadcasts, ['DAZN']);
  assert.equal(cacace.status, 'scheduled');
  // 8-rounders stay off; 10-rounders make it.
  assert.ok(games.some((g) => g.id === 'boxing/pro:204197'));
  assert.ok(!games.some((g) => g.id === 'boxing/pro:204200'));
  const haney = games.find((g) => g.id === 'boxing/pro:204154');
  assert.match(haney.round, /Main event · WBO welterweight title/);
  assert.equal(starts[204154], Date.parse('2026-12-20T01:05Z'));
});

test('a fought bout keeps its start and shows the winner', () => {
  const starts = { 192177: Date.parse('2026-12-12T22:00Z') };
  const out = boxerbook.games({ events: [] }, fx('boxerbook-results.json'), starts);
  // The other result was never on the schedule (no start): left out.
  assert.equal(out.games.length, 1);
  const g = out.games[0];
  assert.equal(g.id, 'boxing/pro:192177');
  assert.equal(g.status, 'finished');
  assert.equal(g.home.name, 'Dmitry Bivol');
  assert.equal(g.start, starts[192177]);
  assert.equal(g.round, 'WBA, IBF and WBO light heavyweight titles · Dmitry Bivol won · UD R12');
  assert.deepEqual(g.tape, { home: { record: '25-1-0' }, away: { record: '32-2-0' } });
});

test('division names', () => {
  assert.equal(boxerbook.division('lhea'), 'Light heavyweight');
  assert.equal(boxerbook.division('w_fea'), "Women's featherweight");
  assert.equal(boxerbook.division('other'), undefined);
});

test('a result gives a boxer his last fight with method and round', () => {
  const starts = { 192177: Date.parse('2026-12-12T22:00Z') };
  const { games } = boxerbook.games({ events: [] }, fx('boxerbook-results.json'), starts);
  const id = games[0].home.id;
  assert.equal(id, 'boxing/pro:dmitry-bivol-q18236558');
  assert.equal(boxerbook.wikidataId(id), 'Q18236558');
  assert.equal(boxerbook.nameOf(id), 'Dmitry Bivol');
  const a = boxerbook.athlete(id, { found: null, wiki: {}, games, now: Date.parse('2026-12-14T00:00Z') });
  assert.deepEqual(a.fight, { next: false, card: 'Boxing', start: starts[192177], opponent: 'Callum Smith', opponentId: 'boxing/pro:callum-smith-q16233579', result: 'W', method: 'UD', round: 12, title: 'WBA, IBF and WBO light heavyweight titles' });
  const smith = boxerbook.athlete('boxing/pro:callum-smith-q16233579', { games, now: Date.parse('2026-12-14T00:00Z') });
  assert.equal(smith.fight.result, 'L');
});
