// beIN's TV guide (MENA): which beIN channel shows which game, live. Read from the AJAX page behind bein.com's
// guide (the same one iptv-org/epg reads): not an API, so the parser is kept small and fails soft.

/** The guide page for one Qatar date (YYYY-MM-DD). The Arabic page answers when the English one is down; titles are English in both. */
export function url(date) {
  return `https://www.bein.com/ar/epg-ajax-template/?action=epg_fetch&category=sports&cdate=${date}&language=AR&loadindex=0&mins=00&offset=0&postid=25344&serviceidentity=bein.net`;
}

/**
 * A channel from its logo's file name: beIN SPORTS 1–9 (Arabic, iptv-org id "beINSports1.qa"), the English and French
 * channels, XTRA, the free channel, 4K and Alkass. News and unknown logos give null.
 */
export function channelOf(img) {
  const f = String(img || '').split('/').pop();
  let m;
  if (/NEWS/i.test(f)) return null;
  if ((m = /SPORTS(\d)_(ENGLISH|FRENCH)/i.exec(f))) {
    const en = m[2].toUpperCase() === 'ENGLISH';
    return { name: `beIN SPORTS ${m[1]} ${en ? 'English' : 'French'}`, lang: en ? 'en' : 'fr' };
  }
  if ((m = /XTRA[_\s]*(?:Digital_)?0?(\d)/i.exec(f))) return { name: `beIN SPORTS XTRA ${m[1]}`, lang: 'ar' };
  if ((m = /beIN_?SPORTS(\d)(?:_DIGITAL|\.png)/i.exec(f))) return { name: `beIN SPORTS ${m[1]}`, id: `beINSports${m[1]}.qa`, lang: 'ar' };
  if (/FTA/i.test(f)) return { name: 'beIN SPORTS', lang: 'ar' };
  if (/4k/i.test(f)) return { name: 'beIN 4K' };
  if ((m = /Alkass_(\d)/i.exec(f))) return { name: `Alkass ${m[1]}`, lang: 'ar' };
  return null;
}

const QATAR_OFFSET_MS = 3 * 3600000; // Asia/Qatar is UTC+3 all year

/** The page → live airings of games: { channel, start (UTC ms), home, away, competition }. Replays (live='0') are left out. */
export function airings(html) {
  const out = [];
  for (const li of String(html || '').match(/<li[^>]*>[\s\S]*?<\/li>/g) || []) {
    if (!/live='1'/.test(li)) continue;
    const channel = channelOf(/data-img='([^']*)'/.exec(li)?.[1]);
    const title = /<p class=title>([\s\S]*?)<\/p>/.exec(li)?.[1]?.trim();
    const start = /data-start='(\d{4}-\d{2}-\d{2}) (\d{2}:\d{2}):\d{2}'/.exec(li);
    if (!channel || !title || !start) continue;
    const [match, competition] = decode(title).split(' - ');
    const sides = match.split(/\s+vs\.?\s+/i);
    if (sides.length !== 2) continue;
    out.push({ channel, start: Date.parse(`${start[1]}T${start[2]}:00Z`) - QATAR_OFFSET_MS, home: sides[0].trim(), away: sides[1].trim(), competition: competition?.trim() });
  }
  return out;
}

function decode(s) {
  return s.replace(/&amp;/g, '&').replace(/&#0?39;|&apos;/g, "'").replace(/&quot;/g, '"').replace(/&nbsp;/g, ' ');
}

/** Words many clubs share: never enough alone to say two names are the same team. */
const COMMON = new Set(['de', 'del', 'la', 'le', 'les', 'el', 'al', 'the', 'fc', 'cf', 'sc', 'ac', 'afc', 'cd', 'club', 'city', 'united', 'real',
  'athletic', 'atletico', 'sporting', 'manchester', 'inter', 'sport', 'sports', 'olympique', 'deportivo', 'racing', 'new', 'saint', 'st']);

function words(name) {
  return String(name || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim().split(' ').filter(Boolean);
}

/** Does a guide's side name a team (any of its names)? A distinctive word in common, or one that starts the other ("lyonnais", "lyon"). */
export function sameTeam(guideName, team) {
  const g = words(guideName).filter((w) => !COMMON.has(w));
  const t = [team.name, ...(team.names || [])].flatMap(words).filter((w) => !COMMON.has(w));
  // A name of only common words ("Deportivo", "New York"): all its words in the guide's name.
  const all = new Set(words(guideName));
  if ([team.name, ...(team.names || [])].some((n) => { const w = words(n); return w.length && w.every((x) => all.has(x)) && !w.every((x) => COMMON.has(x) && x.length < 4); })) {
    if (!g.length || !t.length) return true;
  }
  if (!g.length || !t.length) return false;
  return g.some((a) => t.some((b) => a === b || (Math.min(a.length, b.length) >= 4 && (a.startsWith(b) || b.startsWith(a)))));
}

/** A slot opens up to 45 minutes before kick-off (the build-up) and at most 20 after. */
const BEFORE_MS = 45 * 60000;
const AFTER_MS = 20 * 60000;

/** Games → the beIN channels airing each live: { [gameId]: [{ name, id?, lang? }] }. */
export function join(games, list) {
  const out = {};
  for (const a of list) {
    // American leagues write the away side first: either order counts.
    const g = games.find((x) => a.start >= x.start - BEFORE_MS && a.start <= x.start + AFTER_MS &&
      ((sameTeam(a.home, x.home) && sameTeam(a.away, x.away)) || (sameTeam(a.home, x.away) && sameTeam(a.away, x.home))));
    if (!g) continue;
    const have = (out[g.id] ||= []);
    if (!have.some((c) => c.name === a.channel.name)) have.push(a.channel);
  }
  return out;
}
