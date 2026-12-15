/**
 * A team's names in other languages from Wikidata (free, no key), so a game is found in a guide written in Arabic,
 * French, Turkish… Ported from Aurora TV's TeamAliases. Two requests per team: a search for the entity, then its
 * labels and aliases. Everything that knows Wikidata's answers is here.
 */

export const API = 'https://www.wikidata.org/w/api.php';
/** Guide languages worth a name: the app's audience first. */
export const LANGUAGES = ['ar', 'fr', 'es', 'de', 'it', 'pt', 'tr', 'nl', 'pl', 'ru', 'el', 'he', 'en'];

const TEAM = /\b(football|soccer|basketball|hockey|baseball|rugby|handball|club|team|franchise|squad)\b/i;
const NOT_TEAM = /\b(genus|given name|family name|surname|neighbou?rhood|municipality|disambiguation|species|village|river|film|album|song|stadium|season|league|competition|player|footballer|wikimedia)\b/i;
const WOMEN = /\b(women|women's|ladies|female|feminine)\b/i;
const YOUTH = /\s+(U-?\d{2}|W|Women|Ladies)$/i;

export function searchUrl(name) {
  const q = new URLSearchParams({ action: 'wbsearchentities', search: name.replace(YOUTH, ''), language: 'en', type: 'item', limit: '7', format: 'json' });
  return `${API}?${q}`;
}

export function labelsUrl(id) {
  const q = new URLSearchParams({ action: 'wbgetentities', ids: id, props: 'labels|aliases', languages: LANGUAGES.join('|'), format: 'json' });
  return `${API}?${q}`;
}

/**
 * The entity for [name] in a `wbsearchentities` answer: the first that is described as a team or club, not a
 * person, place or season; a women's side only when [name] is one.
 */
export function pickEntity(body, name) {
  const women = WOMEN.test(name) || / W$/.test(name);
  for (const s of body?.search || []) {
    const d = String(s.description || '');
    if (!TEAM.test(d) || NOT_TEAM.test(d)) continue;
    if (WOMEN.test(d) !== women) continue;
    if (/^Q\d+$/.test(s.id || '')) return s.id;
  }
  return null;
}

/** Every label and alias of [id] in a `wbgetentities` answer, minus [name] itself; at most 30. */
export function names(body, id, name) {
  const e = body?.entities?.[id];
  if (!e) return [];
  const all = [
    ...Object.values(e.labels || {}).map((l) => l?.value),
    ...Object.values(e.aliases || {}).flatMap((list) => (list || []).map((a) => a?.value)),
  ];
  const own = fold(name);
  const seen = new Set([own]);
  const out = [];
  for (const v of all) {
    if (typeof v !== 'string') continue;
    const t = v.trim();
    const k = fold(t);
    if (k.length < 3 || t.length > 60 || seen.has(k)) continue;
    seen.add(k);
    out.push(t);
    if (out.length >= 30) break;
  }
  return out;
}

function fold(s) {
  return String(s).normalize('NFKD').replace(/\p{M}/gu, '').toLowerCase().replace(/[^\p{L}\p{N}]+/gu, ' ').trim();
}
