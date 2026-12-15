package app.shasha.core.sports

import app.shasha.core.service.ContentFilters
import app.shasha.core.service.NameNormalizer
import app.shasha.core.service.QualityParser

/** How sure we are that a channel shows a game. */
enum class ChannelConfidence { CONFIRMED, IN_GUIDE, LIKELY, MIGHT }

/** A guide entry on a channel; [description] is searched too (guides often title a match "Premier League"). */
data class GuideSlot(val title: String, val startMs: Long, val stopMs: Long, val description: String? = null)

/** A channel to rank for a game: its name, group, guide entries around kick-off and guide id ("beINSports1.qa"). */
data class ChannelForGame(val key: String, val name: String, val group: String?, val slots: List<GuideSlot>, val guideId: String? = null)

data class RankedChannel(val key: String, val confidence: ChannelConfidence)

/**
 * What the viewer told us. [languages]: ISO 639-1 codes, preferred first. [gamePicks]: game id → channel key they
 * chose for that game. [leaguePicks]: competition id → the channel they settled on for its last game.
 */
data class ChannelPrefs(
    val languages: List<String> = emptyList(),
    val gamePicks: Map<String, String> = emptyMap(),
    val leaguePicks: Map<String, String> = emptyMap(),
)

/** Channels with their search keys worked out, from [GameChannelRanker.prepare]. */
class PreparedChannels internal constructor(internal val list: List<PreparedChannel>)

internal class PreparedChannel(
    val channel: ChannelForGame,
    val order: Int,
    val nameKey: String,
    val groupKey: String,
    val slotKeys: List<String>,
    val language: String?,
    val quality: Int,
    val guide: GuideId?,
)

/**
 * Ranks the user's channels for a game (ported from Aurora TV's match finder):
 * - CONFIRMED: the broadcaster's own guide lists this channel for the game ([Game.airings]): the same guide id, or
 *   the same channel name and number in the same language ("AR| beIN SPORTS 1 HD" for beIN SPORTS 1).
 * - IN_GUIDE: confirmed. A guide entry around kick-off names both teams in its title or description, or the
 *   channel itself is named after the game ("Arsenal vs Chelsea 20:00" event channels).
 * - LIKELY: a guess. The channel's guide id is a family that holds the competition's rights in that id's country
 *   ([Rights]: beIN MENA for the Premier League, not beIN France), or, when the table doesn't cover that country or the
 *   channel has no such id, its name or group names one of the competition's usual broadcasters ([Broadcasters]).
 *   Rights-table guesses come before name-word guesses.
 * - MIGHT: a guide entry around kick-off names one of the teams.
 * Channels with none of these are left out. Order: the viewer's own pick for this game, then confidence; within a
 * level the channel they settled on for this competition before, then their languages (unknown before other
 * languages), then picture quality, then channel order.
 * [rankAll] ranks a day's games together: a channel confirmed for one game is not offered for another at the same time,
 * and keeps only the best guesses ([shortlist]).
 */
object GameChannelRanker {
    /** A guide entry counts when it starts up to [BEFORE_MS] before kick-off or [AFTER_MS] after, or is on at kick-off. */
    private const val BEFORE_MS = 45 * 60_000L
    private const val AFTER_MS = 60 * 60_000L
    private const val ON_AT_KICKOFF_MS = 15 * 60_000L
    /** Games this close in time compete for the same channel. */
    private const val CLASH_MS = 2 * 60 * 60_000L
    private const val DESCRIPTION_CHARS = 300
    /** Guesses shown for a game: with nothing confirmed, and beside a confirmed channel. */
    private const val GUESSES = 2
    private const val GUESSES_BESIDE_SURE = 1

    fun rank(game: Game, channels: List<ChannelForGame>, prefs: ChannelPrefs = ChannelPrefs()): List<RankedChannel> =
        rank(game, prepare(channels), prefs)

    /** Every game's channels, game id → ranked list; a channel confirmed for one game leaves the others near it. */
    fun rankAll(games: List<Game>, channels: PreparedChannels, prefs: ChannelPrefs = ChannelPrefs()): Map<String, List<RankedChannel>> {
        val ranked = games.associate { it.id to rank(it, channels, prefs) }
        // channel key → games it shows according to the guide
        val shows = HashMap<String, MutableList<Game>>()
        for (g in games) for (r in ranked[g.id].orEmpty()) if (r.confidence <= ChannelConfidence.IN_GUIDE) shows.getOrPut(r.key) { ArrayList() } += g
        return games.associate { g ->
            g.id to shortlist(ranked[g.id].orEmpty().filter { r ->
                r.confidence <= ChannelConfidence.IN_GUIDE || prefs.gamePicks[g.id] == r.key ||
                    shows[r.key].orEmpty().none { other -> other.id != g.id && Math.abs(other.kickoffMs - g.kickoffMs) < CLASH_MS }
            }, prefs.gamePicks[g.id])
        }
    }

    /**
     * Every channel the guide or the broadcaster confirms, and the viewer's own pick, but only the best guesses: two
     * when nothing is confirmed, one beside a confirmed channel. "Might" (a guide entry naming one team) only when
     * there is nothing better.
     */
    internal fun shortlist(ranked: List<RankedChannel>, picked: String?): List<RankedChannel> {
        val sure = ranked.count { it.confidence <= ChannelConfidence.IN_GUIDE }
        val likely = ranked.any { it.confidence == ChannelConfidence.LIKELY }
        var room = if (sure > 0) GUESSES_BESIDE_SURE else GUESSES
        return ranked.filter { r ->
            when {
                r.confidence <= ChannelConfidence.IN_GUIDE || r.key == picked -> true
                r.confidence == ChannelConfidence.MIGHT && (sure > 0 || likely) -> false
                room > 0 -> { room--; true }
                else -> false
            }
        }
    }

    /**
     * Search keys for [channels], worked out once: Home ranks every game of the day against the same
     * channels, and redoing the text work per game cost seconds on a TV box.
     */
    fun prepare(channels: List<ChannelForGame>): PreparedChannels {
        val texts = HashMap<String, String>()
        return PreparedChannels(channels.mapIndexed { i, c ->
            val guide = GuideId.parse(c.guideId)
            PreparedChannel(
                c, i, Broadcasters.key(c.name), Broadcasters.key(c.group.orEmpty()),
                c.slots.map { s ->
                    val text = s.title + " " + s.description.orEmpty().take(DESCRIPTION_CHARS)
                    texts.getOrPut(text) { NameNormalizer.searchKey(text) }
                },
                ChannelLanguages.of(c.name, c.group) ?: guide?.let(GuideId::languageOf),
                QualityParser.parse(c.name).rank,
                guide,
            )
        })
    }

    fun rank(game: Game, channels: PreparedChannels, prefs: ChannelPrefs = ChannelPrefs()): List<RankedChannel> {
        val home = names(game.home)
        val away = names(game.away)
        val hints = game.broadcasterHints.map(NameNormalizer::searchKey).filter { it.isNotEmpty() }
        val picked = prefs.gamePicks[game.id]
        val leaguePick = prefs.leaguePicks[leagueKey(game)]
        fun names(text: String, team: List<String>) = team.any { Broadcasters.matches(it, text) }
        val rights = HashMap<PreparedChannel, Rights.Verdict>()
        val found = channels.list.mapNotNull { p ->
            val c = p.channel
            val verdict = Rights.verdict(game.competitionId, p.guide).also { rights[p] = it }
            val near = c.slots.indices.filter { i -> fits(c.slots[i], game.kickoffMs) }.map { p.slotKeys[it] }
            val aired = aired(game.airings, p)
            // beIN listed the game elsewhere: its other channels are not guessed (the viewer's own guide still counts).
            val ruledOut = aired == false && game.airings.isNotEmpty() && sameFamily(game.airings, p)
            val conf = when {
                aired == true -> ChannelConfidence.CONFIRMED
                ruledOut -> if (near.any { t -> names(t, home) && names(t, away) }) ChannelConfidence.IN_GUIDE else null
                near.any { t -> names(t, home) && names(t, away) } -> ChannelConfidence.IN_GUIDE
                names(p.nameKey, home) && names(p.nameKey, away) -> ChannelConfidence.IN_GUIDE
                verdict == Rights.Verdict.YES || aired == null -> ChannelConfidence.LIKELY
                verdict == Rights.Verdict.UNKNOWN && hints.any { h -> Broadcasters.matches(h, p.nameKey) || Broadcasters.matches(h, p.groupKey) } ->
                    ChannelConfidence.LIKELY
                near.any { t -> names(t, home) || names(t, away) } -> ChannelConfidence.MIGHT
                c.key == picked -> ChannelConfidence.MIGHT // the guide changed since they picked it
                else -> null
            }
            conf?.let { p to it }
        }
        val languages = prefs.languages.distinct()
        fun languageRank(p: PreparedChannel): Int = p.language?.let { l -> languages.indexOf(l).takeIf { it >= 0 } ?: (languages.size + 1) } ?: languages.size
        return found.sortedWith(
            compareBy<Pair<PreparedChannel, ChannelConfidence>> { if (it.first.channel.key == picked) 0 else 1 }
                .thenBy { it.second.ordinal }
                .thenBy { if (rights[it.first] == Rights.Verdict.YES) 0 else 1 }
                .thenBy { if (it.first.channel.key == leaguePick) 0 else 1 }
                .thenBy { languageRank(it.first) }
                .thenByDescending { it.first.quality }
                .thenBy { it.first.order },
        ).map { (p, conf) -> RankedChannel(p.channel.key, conf) }
    }

    /**
     * Is [p] one of the [airings]? true: the same guide id, or the same name and number in the same language. null: the
     * same name and number but the channel says no language (a bare "beIN Sports 1" may be another country's). false: no.
     */
    internal fun aired(airings: List<Airing>, p: PreparedChannel): Boolean? {
        if (airings.isEmpty()) return false
        var maybe = false
        // The broadcaster's country (beIN MENA: qa), from the airings' guide ids: the English feed has none of its own.
        val country = airings.firstNotNullOfOrNull { GuideId.parse(it.guideId)?.country }
        for (a in airings) {
            if (a.guideId != null && p.channel.guideId != null && sameGuideId(a.guideId, p.channel.guideId)) return true
            if (!sameChannelName(a.name, p.nameKey)) continue
            // Same name, another country's channel ("AU: beIN SPORTS 2", beINSports2.au): not this one.
            val own = GuideId.parse(a.guideId)?.country ?: country
            if (own != null && p.guide != null && p.guide.country != own) continue
            when {
                p.language == null -> maybe = true
                a.language == null || a.language == p.language -> return true
            }
        }
        return if (maybe) null else false
    }

    /** Is [p] from the family of the [airings] (beIN): the first word of their names, in its name or guide id? */
    private fun sameFamily(airings: List<Airing>, p: PreparedChannel): Boolean {
        val family = airings.mapNotNull { Broadcasters.key(it.name).substringBefore(' ').takeIf { w -> w.length >= 4 } }.toSet()
        return family.any { f -> p.nameKey.split(' ').any { it.startsWith(f) } || p.channel.guideId?.lowercase()?.startsWith(f) == true }
    }

    private fun sameGuideId(a: String, b: String) = a.substringBefore('@').equals(b.substringBefore('@'), ignoreCase = true)

    /** Language words a broadcaster puts in a channel's name ("beIN SPORTS 1 English"): the channel's language says it. */
    private val NAME_LANGUAGES = setOf("english", "french", "arabic", "en", "fr", "ar")

    /**
     * Does a channel's name (a search key) carry the airing's name, with the same number? "ar bein sports 1 hd" has
     * "beIN SPORTS 1"; "bein sports 10" and "bein sports 1 max" don't.
     */
    internal fun sameChannelName(airing: String, nameKey: String): Boolean {
        val want = Broadcasters.key(airing).split(' ').filter { it.isNotEmpty() && it !in NAME_LANGUAGES }
        val words = nameKey.split(' ').filter { it.isNotEmpty() }
        if (want.isEmpty() || words.size < want.size) return false
        // A number stuck to the last word counts ("beinsports1", "sports1").
        val joined = words.joinToString(" ").replace(Regex("([a-z])(\\d)"), "$1 $2").split(' ')
        for (list in listOf(words, joined).distinct()) {
            for (i in 0..list.size - want.size) {
                if (want.indices.all { list[i + it] == want[it] }) {
                    val next = list.getOrNull(i + want.size)
                    if (next == null || !(next.all(Char::isDigit) || next in setOf("max", "xtra", "premium", "plus"))) return true
                }
            }
        }
        // "beinsports 1": the family's words written together.
        val compact = (listOf(want.dropLast(1).joinToString("")) + want.last()).filter { it.isNotEmpty() }
        return want.size > 2 && words.windowed(compact.size).any { it == compact }
    }

    /** The key a competition's remembered channel is kept under. */
    fun leagueKey(game: Game): String = game.competitionId ?: game.competition

    /** Whether a guide entry is plausibly the game: it starts around kick-off, or is on at kick-off and well after. */
    internal fun fits(s: GuideSlot, kickoffMs: Long): Boolean =
        s.startMs <= kickoffMs + AFTER_MS && (s.startMs >= kickoffMs - BEFORE_MS || s.stopMs > kickoffMs + ON_AT_KICKOFF_MS)

    /**
     * The names a guide may use for [t]: its full name and the provider's other names ("Man City", "Barça"), each
     * also without a club suffix ("Arsenal FC" → "arsenal"), and the first word alone only when it is distinctive
     * ("Northgate United" → "northgate", but not "manchester", "real" or "al").
     */
    fun names(t: Team): List<String> {
        val all = (listOf(t.name) + t.names).map(NameNormalizer::searchKey).filter { it.isNotBlank() }
        val trimmed = all.map { n -> n.split(' ').filterNot { it in CLUB_WORDS }.joinToString(" ") }
        val first = all.firstOrNull()?.split(' ')?.firstOrNull { it !in CLUB_WORDS }?.takeIf { it.length >= 5 && it !in COMMON_WORDS && it != all.first() }
        return (all + trimmed + listOfNotNull(first)).filter { it.length >= 3 }.distinct()
    }

    /** Words clubs add to their names that guides often leave out. */
    private val CLUB_WORDS = setOf("al", "el", "fc", "cf", "afc", "sc", "ac", "cd", "ud", "sv", "fk", "sk", "if", "bk", "club", "de", "the") +
        listOf("نادي", "فريق").map(NameNormalizer::searchKey) // "club" and "team" in Arabic names from Wikidata

    /** First words shared by many clubs: never enough alone. */
    private val COMMON_WORDS = setOf(
        "manchester", "real", "atletico", "athletic", "sporting", "inter", "united", "city", "deportivo", "olympique", "dynamo", "dinamo",
        "borussia", "racing", "union", "newcastle", "bayer", "hertha", "eintracht", "west", "north", "south", "east", "saint", "royal",
        "red", "young", "new", "san", "santa", "sheffield", "bristol", "wolverhampton", "nottingham", "queens", "crystal",
        "partizan", "steaua", "shabab", "ahli", "ittihad", "hilal", "nassr", "wasl", "jazira", "gharafa", "sadd", "arabi", "rayyan", "zamalek",
        "boston", "los", "golden", "oklahoma", "portland", "tampa", "kansas", "las", "green",
    )
}

/**
 * A channel's language from its name and group (ported from Aurora TV): a prefix ("AR|", "[FR]", "UK:"), a code at the
 * end ("beIN Sports 1 AR", "Sport TV FHD PT"), a language word, or the script. Unlabelled channels give null: never
 * assumed to be English.
 */
object ChannelLanguages {
    private val words = mapOf(
        "english" to "en", "arabic" to "ar", "arabe" to "ar", "french" to "fr", "francais" to "fr", "spanish" to "es", "espanol" to "es",
        "german" to "de", "deutsch" to "de", "turkish" to "tr", "portuguese" to "pt", "italian" to "it", "hebrew" to "he",
    )
    private val trailing = Regex("""[\s|\[(:-]([A-Za-z]{2,3})[\])|]?\s*$""")
    private val quality = Regex("""(?i)\s+(uhd|4k|fhd|hd|sd|hevc|h265|raw|50fps|60fps)\b""")

    fun of(name: String, group: String?): String? =
        sequenceOf(name, group).filterNotNull().firstNotNullOfOrNull { ContentFilters.languageOf(it) }
            ?: sequenceOf(name, group).filterNotNull().firstNotNullOfOrNull(::fromText)

    private fun fromText(text: String): String? {
        val bare = quality.replace(text, " ").trim()
        trailing.find(bare)?.groupValues?.get(1)?.let { code -> ContentFilters.languageOfCode(code)?.let { return it } }
        NameNormalizer.searchKey(text).split(' ').firstNotNullOfOrNull { words[it] }?.let { return it }
        return when {
            text.any { it in '؀'..'ۿ' } -> "ar"
            text.any { it in '֐'..'׿' } -> "he"
            text.any { it in 'Ѐ'..'ӿ' } -> "ru"
            else -> null
        }
    }
}
