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

const slug = (name) => name.toLowerCase().normalize('NFKD').replace(/\p{M}/gu, '').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '').slice(0, 80);
const drop = (o) => Object.fromEntries(Object.entries(o).filter(([, v]) => v !== undefined && v !== null && !(Array.isArray(v) && v.length === 0)));
const time = (s) => (typeof s === 'string' && s ? Date.parse(s.endsWith('Z') || /[+-]\d\d:?\d\d$/.test(s) ? s : `${s}Z`) : NaN);

/** A division code ("lhea", "w_fea") → its name ("Light heavyweight", "Women's featherweight"). */
export function division(code) {
  if (typeof code !== 'string') return undefined;
  const women = code.startsWith('w_');
  const name = DIVISIONS[women ? code.slice(2) : code];
  return name ? (women ? `Women's ${name.toLowerCase()}` : name) : undefined;
}

/**
 * One side of a bout → Team. The id is Boxerbook's slug ("anthony-joshua-q573463"): it ends with the boxer's Wikidata
 * id, where his photo, age and height are. Boxers without a page have no slug: their name stands in.
 */
export function boxer(side) {
  const name = (side?.name || '').trim();
  if (!name) return undefined;
  const key = typeof side.slug === 'string' && /^[a-z0-9-]{1,80}$/.test(side.slug) ? side.slug : slug(name);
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
    const t = boxer({ slug: r.slug, name: r.name });
    return t && { ...t, league: LEAGUE.id, leagueName: [LEAGUE.name, division(r.division)].filter(Boolean).join(' · ') };
  }).filter(Boolean).slice(0, 10);
}

/** A boxer's id → the Wikidata id at the end of his slug ("anthony-joshua-q573463" → "Q573463"), or null. */
export function wikidataId(id) {
  const m = /-q(\d{1,12})$/.exec(String(id || '').split(':').pop());
  return m ? `Q${m[1]}` : null;
}

/** The name in a slug, for a boxer we only know by id: "anthony-joshua-q573463" → "Anthony Joshua". */
export function nameOf(id) {
  return String(id || '').split(':').pop().replace(/-(q|b)\d+$/, '').split('-').filter(Boolean).map((w) => w[0].toUpperCase() + w.slice(1)).join(' ');
}

const CM = 'http://www.wikidata.org/entity/Q174728';
const M = 'http://www.wikidata.org/entity/Q11573';

/**
 * A Wikidata entity → the boxer's photo (Wikimedia Commons, freely licensed), age and height. [now] for the age.
 */
export function wikiProfile(body, qid, now) {
  const e = body?.entities?.[qid];
  if (!e) return {};
  const claim = (p) => (e.claims?.[p] || []).find((c) => c.rank !== 'deprecated')?.mainsnak?.datavalue?.value;
  const file = claim('P18');
  const born = Date.parse(String(claim('P569')?.time || '').replace(/^\+/, ''));
  const h = claim('P2048');
  const cm = h ? Number(h.amount) * (h.unit === M ? 100 : h.unit === CM ? 1 : NaN) : NaN;
  const inches = Math.round(cm / 2.54);
  const age = Number.isFinite(born) ? Math.floor((now - born) / (365.2425 * 24 * 3600 * 1000)) : undefined;
  return drop({
    photo: typeof file === 'string' ? `https://commons.wikimedia.org/wiki/Special:FilePath/${encodeURIComponent(file.replace(/ /g, '_'))}?width=400` : undefined,
    age: age > 0 && age < 100 ? age : undefined,
    height: Number.isFinite(inches) && inches > 48 ? `${Math.floor(inches / 12)}'${inches % 12}"` : undefined,
  });
}

/**
 * A boxer's profile in the Shasha athlete format: his name, record, division and country from the search, photo,
 * age and height from Wikidata, and his next fight (or his last one, with its result) from the boxing answer.
 */
export function athlete(id, { found, wiki, games = [], now }) {
  const name = found?.name || nameOf(id);
  if (!name) return null;
  const mine = games.filter((g) => g.home.id === id || g.away.id === id).sort((a, b) => a.start - b.start);
  const next = mine.find((g) => g.status === 'scheduled' && g.start > now - 6 * 3600 * 1000);
  const last = [...mine].reverse().find((g) => g.status === 'finished');
  const g = next || last;
  const them = g && (g.home.id === id ? g.away : g.home);
  // "WBA junior lightweight title" from the round's parts; a result's "… won · UD R12" gives method and round.
  const parts = String(g?.round || '').split(' · ');
  const title = parts.find((x) => /title/i.test(x));
  const won = parts.find((x) => / won$/.test(x));
  const how = parts.find((x, i) => i > 0 && parts[i - 1] === won);
  const fight = g && drop({
    next: !!next,
    card: parts[0] && !/title|won$/i.test(parts[0]) && parts[0] !== 'Main event' ? parts[0] : LEAGUE.name,
    start: g.start,
    opponent: them?.name,
    opponentId: them?.id,
    result: next ? undefined : won ? (won === `${name} won` ? 'W' : 'L') : /Draw/.test(g.round || '') ? 'D' : undefined,
    method: next || !how ? undefined : how.replace(/\s*R\d+$/, ''),
    round: next || !how ? undefined : Number(/R(\d+)$/.exec(how)?.[1]) || undefined,
    title,
  });
  return drop({
    id,
    name,
    ...wiki,
    country: countryName(found?.country),
    division: division(found?.division),
    record: found?.record || undefined,
    fight,
  });
}

function countryName(code) {
  if (typeof code !== 'string' || !/^[A-Z]{2}$/.test(code)) return undefined;
  try {
    return new Intl.DisplayNames(['en'], { type: 'region' }).of(code);
  } catch {
    return undefined;
  }
}
