// Run: node --test server/sports-proxy/test/*.test.mjs
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import * as bein from '../src/bein.js';

const page = readFileSync(new URL('./fixtures/bein-epg.html', import.meta.url), 'utf8');
const team = (name, names = []) => ({ name, names });
const at = (hhmm) => Date.parse(`2026-12-13T${hhmm}:00Z`);

test('the guide gives live airings only, with the channel, UTC start and both sides', () => {
  const list = bein.airings(page);
  assert.ok(list.length >= 5);
  assert.ok(list.every((a) => a.channel && a.home && a.away && Number.isFinite(a.start)));
  const arsenal = list.find((a) => a.home === 'Arsenal' && a.channel.lang === 'ar');
  assert.deepEqual(arsenal.channel, { name: 'beIN SPORTS 1', id: 'beINSports1.qa', lang: 'ar' });
  assert.equal(arsenal.start, at('13:30'), '16:30 in Qatar');
  assert.equal(arsenal.competition, 'English Premier League 2026/2027');
  assert.ok(!list.some((a) => a.home === 'Al Hilal'), 'replays are left out');
  assert.ok(list.some((a) => a.channel.name === 'beIN SPORTS 1 English' && a.channel.lang === 'en'));
});

test('channels come from their logos', () => {
  assert.equal(bein.channelOf('x/logos-_beINSPORTS8.png').id, 'beINSports8.qa');
  assert.equal(bein.channelOf('x/beIN_SPORTS2_FRENCH_Digital_Mono.png').lang, 'fr');
  assert.equal(bein.channelOf('x/beIN_SPORTS_XTRA_04_bein.com_.png').name, 'beIN SPORTS XTRA 4');
  assert.equal(bein.channelOf('x/2023_Alkass_3.png').name, 'Alkass 3');
  assert.equal(bein.channelOf('x/NEWS_DIGITAL_Mono.png'), null);
});

test('guide names meet the provider names', () => {
  assert.ok(bein.sameTeam('Atlético de Madrid', team('Atlético Madrid')));
  assert.ok(bein.sameTeam('Olympique Lyonnais', team('Lyon')));
  assert.ok(bein.sameTeam('Deportivo de A Coruña', team('Deportivo')));
  assert.ok(!bein.sameTeam('Real Madrid', team('Real Sociedad')));
  assert.ok(!bein.sameTeam('Manchester City', team('Manchester United')));
});

test('airings join games around kick-off, either way round', () => {
  const games = [
    { id: 'g1', start: at('14:00'), home: team('Arsenal'), away: team('AFC Bournemouth', ['Bournemouth']) },
    { id: 'g2', start: at('18:00'), home: team('Cincinnati Bengals'), away: team('Kansas City Chiefs') },
    { id: 'g3', start: at('20:00'), home: team('Arsenal'), away: team('AFC Bournemouth') }, // too late for the 13:30 slot
  ];
  const list = [
    { channel: { name: 'beIN SPORTS 1', id: 'beINSports1.qa', lang: 'ar' }, start: at('13:30'), home: 'Arsenal', away: 'Bournemouth' },
    { channel: { name: 'beIN SPORTS 1 English', lang: 'en' }, start: at('13:30'), home: 'Arsenal', away: 'Bournemouth' },
    { channel: { name: 'beIN SPORTS 1 French', lang: 'fr' }, start: at('17:55'), home: 'Kansas City Chiefs', away: 'Cincinnati Bengals' },
  ];
  const j = bein.join(games, list);
  assert.deepEqual(j.g1.map((c) => c.name), ['beIN SPORTS 1', 'beIN SPORTS 1 English']);
  assert.equal(j.g2[0].lang, 'fr');
  assert.equal(j.g3, undefined);
});
