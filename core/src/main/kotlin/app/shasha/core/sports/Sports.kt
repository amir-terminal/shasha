package app.shasha.core.sports

import app.shasha.core.service.NameNormalizer
import java.time.LocalDate
import java.time.ZoneId

/** Sports with their own drawn scene behind the hero. */
enum class SportKind { FOOTBALL, BASKETBALL, MOTORSPORT, TENNIS, FIGHT, HORSE_RACING, ATHLETICS, ICE_HOCKEY, CRICKET, BOXING, BASEBALL, HANDBALL, VOLLEYBALL, RUGBY, AMERICAN_FOOTBALL, GOLF }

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
    /** A bout's tale of the tape (records with the card; height, reach and stance with the bout's details). */
    val tape: Tape? = null,
    /** A famous fixture ("El Clásico"): named on the hero and counted as big. */
    val rivalry: Rivalry? = null,
    /** League positions and points (big leagues, games still to play). */
    val homeSpot: TableSpot? = null,
    val awaySpot: TableSpot? = null,
    /** Last five results, oldest first ("WWDLW"). */
    val homeForm: String? = null,
    val awayForm: String? = null,
    /** The last meetings (detail requests only). */
    val headToHead: HeadToHead? = null,
    /** Channels a broadcaster's own guide lists for the game, live (beIN MENA): exact, not guessed. */
    val airings: List<Airing> = emptyList(),
) {
    fun involves(teamIds: Collection<String>) = home.id in teamIds || away.id in teamIds
}

/**
 * A channel a broadcaster lists for a game: its [name] ("beIN SPORTS 1", "beIN SPORTS 1 English"), its iptv-org
 * guide id when known ("beINSports1.qa") and its commentary [language] (ISO 639-1).
 */
data class Airing(val name: String, val guideId: String? = null, val language: String? = null)

/** One fighter's line of the tale of the tape, as the provider writes it ("37-11-0", "5'10\"", "74\"", "Orthodox"). */
data class FighterTape(val record: String? = null, val height: String? = null, val reach: String? = null, val stance: String? = null)

data class Tape(val home: FighterTape, val away: FighterTape)

/**
 * A fighter's, player's, driver's or golfer's profile. [photoUrl] is the provider's headshot (allowed by the
 * owner, 2026-12-10); fighters also have their record, KO and submission wins, measures and gym.
 */
data class Athlete(
    val id: String,
    val name: String,
    val nickname: String? = null,
    val photoUrl: String? = null,
    val country: String? = null,
    val flagUrl: String? = null,
    val age: Int? = null,
    val height: String? = null,
    val weight: String? = null,
    val reach: String? = null,
    val stance: String? = null,
    val division: String? = null,
    val gym: String? = null,
    val record: String? = null,
    val koWins: Int? = null,
    val subWins: Int? = null,
    /** A fighter's next fight, or their last one with its result. */
    val fight: AthleteFight? = null,
    /** Belts a fighter holds ("UFC Welterweight Title"). */
    val belts: List<String> = emptyList(),
)

/** [result] is "W", "L" or "D" once fought; [method] like "U Dec" or "KO/TKO"; [title] the belt at stake. */
data class AthleteFight(
    val next: Boolean,
    val card: String?,
    val startMs: Long?,
    val opponent: String?,
    val opponentId: String?,
    val opponentPhotoUrl: String?,
    val result: String? = null,
    val method: String? = null,
    val round: Int? = null,
    val title: String? = null,
)

/** An F1 session; golf tournaments have rounds instead. */
enum class FieldSession { PRACTICE_1, PRACTICE_2, PRACTICE_3, SPRINT_QUALIFYING, SPRINT, QUALIFYING, RACE }

/** A driver or a golfer in a field event: [position] once it has started ([tied]: golf's "T4"), golf's score to par. */
data class FieldEntry(
    val id: String,
    val name: String,
    val short: String? = null,
    val flagUrl: String? = null,
    val position: Int? = null,
    val tied: Boolean = false,
    val score: String? = null,
)

/**
 * An event with a field instead of two sides: an F1 session of a Grand Prix weekend, or a golf tournament (four
 * days, [round] the current one). [entries] are in order once it has started.
 */
data class FieldEvent(
    val id: String,
    val sport: SportKind,
    val competition: String,
    val competitionId: String,
    /** "Abu Dhabi Grand Prix", "CME Group Tour Championship". */
    val name: String,
    val session: FieldSession? = null,
    val round: Int? = null,
    val status: GameStatus,
    val startMs: Long,
    /** When it ends: a golf tournament's last day; a session is [startMs] plus [lengthMin]. */
    val endMs: Long? = null,
    val lengthMin: Int = 120,
    val venue: String? = null,
    val broadcasterHints: List<String> = emptyList(),
    val entries: List<FieldEntry> = emptyList(),
) {
    val untilMs: Long get() = endMs ?: (startMs + lengthMin * 60_000L)

    /** Where [ids] (followed drivers or golfers) stand, best first. */
    fun followed(ids: Set<String>): List<FieldEntry> = entries.filter { it.id in ids }

    /** "1", "T4": a position as a board shows it. */
    fun place(e: FieldEntry): String? = e.position?.let { if (e.tied) "T$it" else "$it" }
}

/** Scores and fixtures: [ShashaSports] (ESPN through the Shasha sports proxy); [FakeSportsFeed] in debug builds without a proxy. */
interface SportsFeed {
    suspend fun games(fromMs: Long, toMs: Long): List<Game>

    /** A person's profile (fighters, players, drivers, golfers); null for clubs, unknown ids or feeds without them. */
    suspend fun athlete(id: String): Athlete? = null

    /** F1 sessions and golf tournaments that overlap [fromMs]..[toMs]. Feeds without them have none. */
    suspend fun fields(fromMs: Long, toMs: Long): List<FieldEvent> = emptyList()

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
