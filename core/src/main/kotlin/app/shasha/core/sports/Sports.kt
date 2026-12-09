package app.shasha.core.sports

import app.shasha.core.service.NameNormalizer
import java.time.LocalDate
import java.time.ZoneId

/** Sports with their own drawn scene behind the hero. */
enum class SportKind { FOOTBALL, BASKETBALL, MOTORSPORT, TENNIS, FIGHT, HORSE_RACING, ATHLETICS, ICE_HOCKEY, CRICKET, BOXING, BASEBALL, HANDBALL, VOLLEYBALL, RUGBY, AMERICAN_FOOTBALL }

enum class GameStatus { SCHEDULED, LIVE, FINISHED }

/** Why a game is bigger than usual (sports doc › importance score). */
enum class GameTag { DERBY, FINAL, TITLE_FIGHT, KNOCKOUT }

/**
 * [color] is ARGB (0xFFRRGGBB). [short] is the crest's initials. [crestUrl]: the club badge from the sports provider
 * (https only); the app draws a shield with [short] until it loads or without one. [names]: other names the team
 * goes by ("Man City", "Barça", "Spurs"), for finding it in guide titles.
 */
data class Team(val id: String, val name: String, val short: String, val color: Long, val crestUrl: String? = null, val names: List<String> = emptyList())

enum class EventKind { GOAL, YELLOW_CARD, RED_CARD, SUBSTITUTION }

/** [penalty]: a goal scored from the penalty spot; [ownGoal]: [player] put it in their own net. */
data class GameEvent(val minute: Int, val teamId: String, val player: String, val kind: EventKind = EventKind.GOAL, val penalty: Boolean = false, val ownGoal: Boolean = false)

/** Match statistics the panel draws as paired bars; the app names them in the viewer's language. */
enum class StatKind { POSSESSION, SHOTS, ON_TARGET, CORNERS, FOULS, YELLOW_CARDS }

/** One statistic for both sides; possession is a percentage, the rest are counts. */
data class GameStat(val kind: StatKind, val home: Int, val away: Int) {
    /** The home side's share of the bar, 0..1 (half each when both are 0). */
    val homeShare: Float get() = if (home + away == 0) 0.5f else home.toFloat() / (home + away)
}

/** One player on a team sheet; [position] is the provider's letter (G, D, M, F). */
data class LineupPlayer(val number: Int?, val name: String, val position: String? = null)

/** A team's sheet for the game: shape, starting eleven in the provider's order (goalkeeper first), bench and coach. */
data class Lineup(
    val teamId: String,
    val formation: String?,
    val starters: List<LineupPlayer>,
    val substitutes: List<LineupPlayer> = emptyList(),
    val coach: String? = null,
)

data class Game(
    val id: String,
    val sport: SportKind,
    val competition: String,
    val home: Team,
    val away: Team,
    val status: GameStatus,
    val kickoffMs: Long,
    /** Minute played (football) for the timeline, null when not live. */
    val minute: Int? = null,
    /** What the card shows as the clock: "67′", "Q4 3:12". */
    val clock: String? = null,
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    val events: List<GameEvent> = emptyList(),
    val venue: String? = null,
    /** Channel-name fragments of the competition's usual broadcasters, for "Likely". */
    val broadcasterHints: List<String> = emptyList(),
    /** Full length in minutes, for the timeline (90 for football). */
    val lengthMin: Int = 90,
    val stats: List<GameStat> = emptyList(),
    /** The provider's competition id, when it has one. */
    val competitionId: String? = null,
    /** Team sheets, usually published about an hour before kick-off (detail requests only). */
    val lineups: List<Lineup> = emptyList(),
    /** What makes it a big game (derby, final, title fight, knockout), from the provider or the fake feed. */
    val tags: Set<GameTag> = emptySet(),
    /** Points between the two teams in the table, when both are near the top; null when unknown. */
    val tableGap: Int? = null,
    /** The provider's round name ("Regular Season - 17", "Quarter-finals"), for the hero's matchday line. */
    val round: String? = null,
    /** The provider's season (start year: 2025 for 2025/26), when it says. */
    val season: Int? = null,
) {
    fun involves(teamIds: Collection<String>) = home.id in teamIds || away.id in teamIds
}

/** Scores and fixtures: [ShashaSports] (ESPN through the Shasha sports proxy); [FakeSportsFeed] in debug builds without a proxy. */
interface SportsFeed {
    suspend fun games(fromMs: Long, toMs: Long): List<Game>

    /** While scores are frozen (the provider's requests for the day are used up): when they update again. */
    val resumeAtMs: Long? get() = null

    /** The same for one sport: each sport's API has its own daily allowance. */
    fun resumeAtFor(kind: SportKind): Long? = resumeAtMs

    /**
     * Whether the provider's plan lets the app see [date]'s fixtures (the free API-Football plan: yesterday to
     * tomorrow). True until a feed has been told otherwise.
     */
    fun covers(date: LocalDate): Boolean = true

    /**
     * The games of these sports that kick off on [date] in [zone] (the Sports screen's day picker). Feeds ask for
     * another day only when it is picked; today is the list [games] already keeps.
     */
    suspend fun day(date: LocalDate, zone: ZoneId, kinds: Set<SportKind>): List<Game> {
        val (start, end) = dayBounds(date, zone)
        return games(start, end).filter { it.sport in kinds && it.kickoffMs in start until end }
    }

    /** One game with its events and stats (the list may leave them out). Null when unknown or out of requests. */
    suspend fun game(id: String): Game? {
        val now = System.currentTimeMillis()
        return games(now - 36 * HOUR_MS, now + 36 * HOUR_MS).firstOrNull { it.id == id }
    }
}

private const val HOUR_MS = 60 * 60_000L

/** 00:00 on [date] and on the next day in [zone], in epoch ms. */
fun dayBounds(date: LocalDate, zone: ZoneId): Pair<Long, Long> =
    date.atStartOfDay(zone).toInstant().toEpochMilli() to date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

/** Sample games around "now": two live, one tonight, one finished. Team ids match the onboarding teams. */
class FakeSportsFeed(private val now: () -> Long = System::currentTimeMillis) : SportsFeed {
    override suspend fun games(fromMs: Long, toMs: Long): List<Game> {
        val t = now()
        val min = 60_000L
        val riverside = Team("riverside", "Riverside FC", "RFC", 0xFF2F6FD6)
        val northgate = Team("northgate", "Northgate United", "NGU", 0xFFC8423A)
        val all = listOf(
            Game(
                "g1", SportKind.FOOTBALL, "Premier Division", riverside, northgate, GameStatus.LIVE, t - 77 * min,
                minute = 67, clock = "67′", homeScore = 2, awayScore = 1,
                events = listOf(GameEvent(23, "riverside", "Okafor"), GameEvent(38, "northgate", "Brandt", EventKind.YELLOW_CARD), GameEvent(51, "riverside", "Lind"), GameEvent(64, "northgate", "Reyes")),
                stats = listOf(
                    GameStat(StatKind.POSSESSION, 58, 42), GameStat(StatKind.SHOTS, 11, 7), GameStat(StatKind.ON_TARGET, 5, 3),
                    GameStat(StatKind.CORNERS, 6, 2), GameStat(StatKind.FOULS, 9, 13), GameStat(StatKind.YELLOW_CARDS, 1, 2),
                ),
                venue = "Riverside Park", broadcasterHints = listOf("sports one"),
                lineups = listOf(
                    sampleSheet("riverside", "4-3-3", "M. Hale", listOf("Varga", "Coyle", "Mensah", "Ortiz", "Pike", "Lind", "Duarte", "Sato", "Okafor", "Banks", "Rowe"), listOf("Hughes", "Ivanov", "Tran")),
                    sampleSheet("northgate", "4-4-2", "J. Rinaldi", listOf("Kerr", "Abara", "Holm", "Fitch", "Quinn", "Reyes", "Brandt", "Moss", "Patel", "Lowe", "Dunn"), listOf("Ng", "Silva")),
                ),
            ),
            Game(
                "g2", SportKind.BASKETBALL, "City League", Team("capital", "Capital Kings", "CK", 0xFFD6A419), Team("harbor", "Harbor City", "HC", 0xFF2E9E5B),
                GameStatus.LIVE, t - 110 * min, clock = "Q4 3:12", homeScore = 88, awayScore = 91, venue = "Harbor Arena", broadcasterHints = listOf("sports two"), lengthMin = 48,
            ),
            Game(
                "g3", SportKind.FOOTBALL, "Euro Cup · QF", Team("lakeside", "Lakeside", "LAK", 0xFF6E56CF), Team("oldtown", "Old Town", "OT", 0xFFE0E4EA),
                GameStatus.SCHEDULED, t + 140 * min, venue = "Lakeside Stadium", broadcasterHints = listOf("sports extra"),
                tags = setOf(GameTag.KNOCKOUT), round = "Quarter-finals",
            ),
            Game(
                "g4", SportKind.FOOTBALL, "Premier Division", Team("westfield", "Westfield", "WES", 0xFF2F6FD6), Team("southbank", "Southbank", "SOU", 0xFFE07B39),
                GameStatus.FINISHED, t - 230 * min, clock = "FT", homeScore = 1, awayScore = 1, broadcasterHints = listOf("sports one"),
            ),
        )
        return all.filter { it.kickoffMs + it.lengthMin * 2 * min >= fromMs && it.kickoffMs <= toMs }
    }
}

/** How sure we are that a channel shows a game. */
enum class ChannelConfidence { IN_GUIDE, LIKELY, MIGHT }

/** A guide entry on a channel. */
data class GuideSlot(val title: String, val startMs: Long, val stopMs: Long)

/** A channel to rank for a game: its name, group and guide entries around kick-off. */
data class ChannelForGame(val key: String, val name: String, val group: String?, val slots: List<GuideSlot>)

data class RankedChannel(val key: String, val confidence: ChannelConfidence)

/** Channels with their search keys worked out, from [GameChannelRanker.prepare]. */
class PreparedChannels internal constructor(internal val list: List<PreparedChannel>)

internal class PreparedChannel(val channel: ChannelForGame, val nameKeys: List<String>, val slotKeys: List<String>)

/**
 * Ranks the user's channels for a game, most confident first:
 * - IN_GUIDE: a guide entry within ±30 min of kick-off names both teams.
 * - LIKELY: the channel's name or group names one of the competition's usual broadcasters ([Broadcasters]), as whole words.
 * - MIGHT: a guide entry around kick-off names one of the teams.
 * Channels with none of these are left out. Ties keep the input order (channel number).
 * [rankAll] ranks a day's games together: a channel whose guide shows one game is not offered for another at the
 * same time.
 */
object GameChannelRanker {
    private const val WINDOW_MS = 30 * 60_000L
    /** Games this close in time compete for the same channel. */
    private const val CLASH_MS = 2 * 60 * 60_000L

    fun rank(game: Game, channels: List<ChannelForGame>): List<RankedChannel> = rank(game, prepare(channels))

    /** Every game's channels, game id → ranked list; a channel confirmed by the guide for one game leaves the others near it. */
    fun rankAll(games: List<Game>, channels: PreparedChannels): Map<String, List<RankedChannel>> {
        val ranked = games.associate { it.id to rank(it, channels) }
        // channel key → games it shows according to the guide
        val shows = HashMap<String, MutableList<Game>>()
        for (g in games) for (r in ranked[g.id].orEmpty()) if (r.confidence == ChannelConfidence.IN_GUIDE) shows.getOrPut(r.key) { ArrayList() } += g
        if (shows.isEmpty()) return ranked
        return games.associate { g ->
            g.id to ranked[g.id].orEmpty().filter { r ->
                r.confidence == ChannelConfidence.IN_GUIDE ||
                    shows[r.key].orEmpty().none { other -> other.id != g.id && Math.abs(other.kickoffMs - g.kickoffMs) < CLASH_MS }
            }
        }
    }

    /**
     * Search keys for [channels], worked out once: Home ranks every game of the day against the same
     * channels, and redoing the text work per game cost seconds on a TV box.
     */
    fun prepare(channels: List<ChannelForGame>): PreparedChannels {
        val titles = HashMap<String, String>()
        return PreparedChannels(channels.map { c ->
            PreparedChannel(
                c,
                listOf(c.name, c.group.orEmpty()).map(Broadcasters::key),
                c.slots.map { titles.getOrPut(it.title) { NameNormalizer.searchKey(it.title) } },
            )
        })
    }

    fun rank(game: Game, channels: PreparedChannels): List<RankedChannel> {
        val home = names(game.home)
        val away = names(game.away)
        val hints = game.broadcasterHints.map(NameNormalizer::searchKey).filter { it.isNotEmpty() }
        return channels.list.mapNotNull { p ->
            val c = p.channel
            val near = c.slots.indices.filter { i -> c.slots[i].let { it.stopMs >= game.kickoffMs - WINDOW_MS && it.startMs <= game.kickoffMs + WINDOW_MS } }
                .map { p.slotKeys[it] }
            val conf = when {
                near.any { t -> home.any { Broadcasters.matches(it, t) } && away.any { Broadcasters.matches(it, t) } } -> ChannelConfidence.IN_GUIDE
                hints.isNotEmpty() && hints.any { h -> p.nameKeys.any { Broadcasters.matches(h, it) } } -> ChannelConfidence.LIKELY
                near.any { t -> (home + away).any { Broadcasters.matches(it, t) } } -> ChannelConfidence.MIGHT
                else -> null
            }
            conf?.let { RankedChannel(c.key, it) }
        }.sortedBy { it.confidence.ordinal }
    }

    /**
     * The names a guide may use for [t]: its full name and the provider's other names ("Man City", "Barça"), each
     * also without a club suffix ("Arsenal FC" → "arsenal"), and the first word alone only when it is distinctive
     * ("Northgate United" → "northgate", but not "manchester", "real" or "al").
     */
    internal fun names(t: Team): List<String> {
        val all = (listOf(t.name) + t.names).map(NameNormalizer::searchKey).filter { it.isNotBlank() }
        val trimmed = all.map { n -> n.split(' ').filterNot { it in CLUB_WORDS }.joinToString(" ") }
        val first = all.firstOrNull()?.split(' ')?.firstOrNull { it !in CLUB_WORDS }?.takeIf { it.length >= 5 && it !in COMMON_WORDS && it != all.first() }
        return (all + trimmed + listOfNotNull(first)).filter { it.length >= 3 }.distinct()
    }

    /** Words clubs add to their names that guides often leave out. */
    private val CLUB_WORDS = setOf("al", "el", "fc", "cf", "afc", "sc", "ac", "cd", "ud", "sv", "fk", "sk", "if", "bk", "club", "de", "the")

    /** First words shared by many clubs: never enough alone. */
    private val COMMON_WORDS = setOf(
        "manchester", "real", "atletico", "athletic", "sporting", "inter", "united", "city", "deportivo", "olympique", "dynamo", "dinamo",
        "borussia", "racing", "union", "newcastle", "bayer", "hertha", "eintracht", "west", "north", "south", "east", "saint", "royal",
        "red", "young", "new", "san", "santa", "sheffield", "bristol", "wolverhampton", "nottingham", "queens", "crystal",
        "partizan", "steaua", "shabab", "ahli", "ittihad", "hilal", "nassr", "wasl", "jazira", "gharafa", "sadd", "arabi", "rayyan", "zamalek",
        "boston", "los", "new", "golden", "oklahoma", "portland", "san", "tampa", "kansas", "las", "green",
    )
}

/** Made-up team sheet for the sample games: goalkeeper, four defenders, then midfield and attack. */
private fun sampleSheet(team: String, formation: String, coach: String, starters: List<String>, bench: List<String>): Lineup {
    val pos = listOf("G", "D", "D", "D", "D", "M", "M", "M", "F", "F", "F")
    return Lineup(team, formation, starters.mapIndexed { i, n -> LineupPlayer(listOf(1, 2, 4, 5, 3, 8, 6, 10, 7, 9, 11)[i], n, pos[i]) },
        bench.mapIndexed { i, n -> LineupPlayer(12 + i * 2, n) }, coach)
}

/** Release builds until a provider is chosen: no games, so Sports rows and the game hero stay hidden. */
object NoSportsFeed : SportsFeed {
    override suspend fun games(fromMs: Long, toMs: Long): List<Game> = emptyList()
}
