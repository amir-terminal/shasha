/**
 * Boxerbook's boxing API (https://boxerbook.com/developers) → Shasha format v2 games. ESPN has no boxing, so the
 * Combat sports list gets its boxing here. Everything that knows Boxerbook's shape is in this file.
 *
 * Only the bouts people tune in for: cards with a start time (televised ones), and on them the main event, title
 * fights and 10- or 12-rounders. A bout is a game: sport "fight", league "boxing/pro", id "boxing/pro:<bout>",
 * the better-known boxer as home (Boxerbook's display order). The schedule drops a bout once it has been fought;
 * the results then give the winner, and the start is carried over from the schedule ([starts]).
 *
 * Terms: free for personal, non-commercial and testing use; apps need a key (BOXERBOOK_KEY) and, when sold, a
 * paid plan. Each answer credits Boxerbook (`credit` on the day list).
 */

export const BASE = 'https://boxerbook.com/v1';
export const LEAGUE = { id: 'boxing/pro', name: 'Boxing', short: 'BOX' };
export const CREDIT = { source: 'Boxerbook', url: 'https://boxerbook.com' };
/** Main event and title fights are 12 rounds of 3 minutes plus breaks; the whole main card runs longer. */
const LENGTH = 60;

const DIVISIONS = {
  min: 'Minimumweight', lfly: 'Light flyweight', fly: 'Flyweight', sfly: 'Super flyweight', ban: 'Bantamweight',
  sban: 'Super bantamweight', fea: 'Featherweight', sfea: 'Super featherweight', lig: 'Lightweight', slig: 'Super lightweight',
  wel: 'Welterweight', swel: 'Super welterweight', mid: 'Middleweight', smid: 'Super middleweight', lhea: 'Light heavyweight',
  cru: 'Cruiserweight', bri: 'Bridgerweight', hea: 'Heavyweight',
};

const drop = (o) => Object.fromEntries(Object.entries(o).filter(([, v]) => v !== undefined && v !== null && !(Array.isArray(v) && v.length === 0)));
const time = (s) => (typeof s === 'string' && s ? Date.parse(s.endsWith('Z') || /[+-]\d\d:?\d\d$/.test(s) ? s : `${s}Z`) : NaN);

/** A division code ("lhea", "w_fea") → its name ("Light heavyweight", "Women's featherweight"). */
export function division(code) {
  if (typeof code !== 'string') return undefined;
  const women = code.startsWith('w_');
  const name = DIVISIONS[women ? code.slice(2) : code];
  return name ? (women ? `Women's ${name.toLowerCase()}` : name) : undefined;
}

/** One side of a bout → Team. Boxers without a page have no id: their name stands in. */
export function boxer(side) {
  const name = (side?.name || '').trim();
  if (!name) return undefined;
  const key = side.id !== undefined && side.id !== null ? String(side.id) : name.toLowerCase().replace(/[^\p{L}\p{N}]+/gu, '-').replace(/^-|-$/g, '');
  const last = name.split(/\s+/).pop() || name;
  return drop({ id: `${LEAGUE.id}:${key}`, name, short: last.slice(0, 3).toUpperCase(), names: [name] });
}

/** Does a bout make the list: the main event, a title, or a 10- or 12-rounder. */
const big = (b) => b.main_event === true || !!b.title_text || (b.scheduled_rounds || 0) >= 10;

/**
 * The schedule (and the previous answer's starts) → { games, starts }: scheduled bouts of the cards with a start
 * time, and each kept bout's start by id for when it moves to the results.
 */
export function schedule(body, starts = {}) {
  const games = [];
  const next = { ...starts };
  for (const e of body?.events || []) {
    const opens = time(e.start_utc);
    if (!Number.isFinite(opens)) continue; // no time: not a televised card
    const main = time(e.main_card_utc);
    const bouts = (e.bouts || []).filter(big);
    const broadcasts = [...new Set((e.broadcasts || []).map((b) => (b.platform || '').trim()).filter(Boolean))].slice(0, 12);
    const venue = [e.venue, e.city].filter(Boolean).join(', ') || undefined;
    for (const b of bouts) {
      // The headline bouts are on the main card when the card opens with prelims.
      const start = Number.isFinite(main) && (b.main_event || b.title_text) ? main : opens;
      const g = bout(b, start, { broadcasts, venue, card: e.promoter });
      if (!g) continue;
      next[b.id] = start;
      games.push(g);
    }
  }
  return { games, starts: next };
}

/** The results of the last days → finished games, for the bouts the schedule had (their start is known). */
export function results(body, starts = {}) {
  return (body?.bouts || []).flatMap((b) => {
    const start = starts[b.id];
    if (!start) return [];
    const g = bout(b, start, {});
    if (!g) return [];
    const how = [b.method, b.round ? `R${b.round}` : undefined].filter(Boolean).join(' ');
    const winner = b.winner === 'a' || b.winner === 'b' ? b[b.winner]?.name : undefined;
    // "Dmitry Bivol won · UD R12", "Draw" or "No contest": the card shows no score for a fight.
    const result = b.winner === 'draw' ? 'Draw' : b.winner === 'nc' ? 'No contest' : winner ? [`${winner} won`, how].filter(Boolean).join(' · ') : undefined;
    return [drop({ ...g, status: 'finished', round: [g.round, result].filter(Boolean).join(' · ') })];
  });
}

function bout(b, start, { broadcasts, venue, card }) {
  const [first, second] = Array.isArray(b.display) && b.display.length === 2 ? b.display : ['a', 'b'];
  const home = boxer(b[first]);
  const away = boxer(b[second]);
  if (!home || !away) return null;
  const weight = b.title_text || division(b.division);
  const round = [card, b.main_event ? 'Main event' : undefined, weight].filter(Boolean).join(' · ') || undefined;
  const record = (s) => drop({ record: s?.record || undefined });
  const tape = b[first]?.record || b[second]?.record ? { home: record(b[first]), away: record(b[second]) } : undefined;
  return drop({
    id: `${LEAGUE.id}:${b.id}`,
    sport: 'fight',
    league: LEAGUE,
    status: 'scheduled',
    start,
    home,
    away,
    venue,
    round,
    tags: [],
    broadcasts,
    length: LENGTH,
    events: [],
    tape,
  });
}

/** Schedule and results together; [starts] from the previous answer keeps the start of a bout already fought. */
export function games(scheduleBody, resultsBody, starts = {}) {
  const s = schedule(scheduleBody, starts);
  const done = results(resultsBody, s.starts);
  const fought = new Set(done.map((g) => g.id));
  return { games: [...s.games.filter((g) => !fought.has(g.id)), ...done], starts: s.starts };
}

/** Boxerbook's boxer search → Teams, as the follow search lists them (active boxers with a record). */
export function search(body) {
  return (body?.results || []).map((r) => {
    const t = boxer({ id: r.id, name: r.name });
    return t && { ...t, league: LEAGUE.id, leagueName: [LEAGUE.name, division(r.division)].filter(Boolean).join(' · ') };
  }).filter(Boolean).slice(0, 10);
}
