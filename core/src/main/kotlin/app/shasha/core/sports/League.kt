package app.shasha.core.sports

import app.shasha.core.client.SourceException
import app.shasha.core.client.getAndRead
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.OkHttpClient
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/** Where a table position leads, from the provider's description of it (the row's colour on the League page). */
enum class TableZone { CHAMPIONS, EUROPA, CONFERENCE, PROMOTION, RELEGATION, OTHER }

/** One line of a league table. [form] is the last results, oldest first ("WWDLW"). */
data class TableRow(
    val rank: Int, val team: Team, val played: Int, val won: Int, val drawn: Int, val lost: Int,
    val goalDiff: Int, val points: Int, val form: String, val zone: TableZone?, val group: String?,
)

data class Scorer(val name: String, val team: Team, val goals: Int)

/** What the provider gave for a League page question. */
sealed interface LeagueAnswer<out T> {
    data class Ok<T>(val value: T) : LeagueAnswer<T>
    /** The plan doesn't have this season ("try from 2022 to 2024"): the page says so rather than showing an older one. */
    data class NotInPlan(val fromSeason: Int?, val toSeason: Int?) : LeagueAnswer<Nothing>
    /** Couldn't ask now (no proxy, busy, the day's requests used up, offline). */
    data object Unavailable : LeagueAnswer<Nothing>
}

fun <T> LeagueAnswer<T>.valueOrNull(): T? = (this as? LeagueAnswer.Ok<T>)?.value

/** A league's table, rounds, a round's games and top scorers (League page). Ids are the app's ("soccer/esp.1"). */
interface LeagueFeed {
    suspend fun table(leagueId: String, season: Int): LeagueAnswer<List<TableRow>>
    suspend fun rounds(leagueId: String, season: Int): LeagueAnswer<List<String>>
    suspend fun currentRound(leagueId: String, season: Int): LeagueAnswer<String?>
    suspend fun roundGames(leagueId: String, season: Int, round: String): LeagueAnswer<List<Game>>
    suspend fun scorers(leagueId: String, season: Int): LeagueAnswer<List<Scorer>>
    /** A team's season in every competition (Team page). [teamId] is the app's ("soccer:86"). */
    suspend fun teamGames(teamId: String, season: Int): LeagueAnswer<List<Game>>

    /** No league data (tests, no proxy set). */
    object None : LeagueFeed {
        override suspend fun teamGames(teamId: String, season: Int) = LeagueAnswer.Unavailable
        override suspend fun table(leagueId: String, season: Int) = LeagueAnswer.Unavailable
        override suspend fun rounds(leagueId: String, season: Int) = LeagueAnswer.Unavailable
        override suspend fun currentRound(leagueId: String, season: Int) = LeagueAnswer.Unavailable
        override suspend fun roundGames(leagueId: String, season: Int, round: String) = LeagueAnswer.Unavailable
        override suspend fun scorers(leagueId: String, season: Int) = LeagueAnswer.Unavailable
    }
}

/** Seasons by start year: most leagues run August to May; a few play within a calendar year. */
object Seasons {
    /** ESPN leagues that play within a calendar year. */
    private val CALENDAR_YEAR = setOf("soccer/usa.1", "soccer/conmebol.libertadores", "baseball/mlb")

    /** The season under way on [today] for [leagueId] ("soccer/eng.1"); a game's own [known] season wins. */
    fun current(leagueId: String, today: LocalDate, known: Int? = null): Int {
        if (known != null) return known
        return when {
            leagueId in CALENDAR_YEAR -> today.year
            today.monthValue >= 7 -> today.year
            else -> today.year - 1
        }
    }

    /** "2025/26", or "2026" for a calendar-year league. */
    fun label(leagueId: String, season: Int): String =
        if (leagueId in CALENDAR_YEAR) "$season" else "$season/" + ((season + 1) % 100).toString().padStart(2, '0')
}

/**
 * Sample league for debug builds without a sports proxy (and previews): an invented 20-club league on matchday
 * 17 of 38, one game live, with zones, form and scorers. Every competition id gets the same league.
 */
class FakeLeagueFeed(private val now: () -> Long = System::currentTimeMillis) : LeagueFeed {
    private val names = listOf(
        "Riverside FC", "Northgate United", "Lakeside", "Old Town", "Harbor City", "Capital FC", "Westbrook", "Hill Rovers",
        "Port Athletic", "Valley Town", "Castle United", "Bridgeford", "Eastmoor", "Kingsford", "Mill Lane", "Southbank",
        "Redcliff", "Greenfield", "Stonebury", "Ashford Town",
    )
    private val colors = listOf(0xFF2F6FD6, 0xFFC8423A, 0xFF6E56CF, 0xFFE0E4EA, 0xFF2E9E5B, 0xFFD6A419, 0xFF1F4FD8, 0xFFCB3524)
    private val teams = names.mapIndexed { i, n ->
        val id = if (i < 2) listOf("riverside", "northgate")[i] else "fake-" + n.lowercase().replace(' ', '-')
        Team(id, n, n.split(' ').joinToString("") { it.take(1) }.take(3).uppercase().padEnd(3, n[1].uppercaseChar()), colors[i % colors.size])
    }
    private val rounds = (1..38).map { "Regular Season - $it" }

    override suspend fun table(leagueId: String, season: Int) = LeagueAnswer.Ok(teams.mapIndexed { i, t ->
        val won = 13 - i / 2; val drawn = 1 + i % 3; val lost = 16 - won - drawn
        val zone = when (i) { in 0..3 -> TableZone.CHAMPIONS; in 4..5 -> TableZone.EUROPA; 6 -> TableZone.CONFERENCE; in 17..19 -> TableZone.RELEGATION; else -> null }
        TableRow(i + 1, t, 16, won, drawn, lost, 24 - i * 3, won * 3 + drawn, listOf("WWDWW", "WWWLW", "WDWWD", "LWWDW", "DDLWD")[i % 5], zone, null)
    })

    override suspend fun rounds(leagueId: String, season: Int) = LeagueAnswer.Ok(rounds)
    override suspend fun currentRound(leagueId: String, season: Int) = LeagueAnswer.Ok<String?>(rounds[16])

    override suspend fun roundGames(leagueId: String, season: Int, round: String): LeagueAnswer<List<Game>> {
        val n = rounds.indexOf(round).coerceAtLeast(0)
        val base = now() - now() % 3_600_000L
        return LeagueAnswer.Ok((0 until 10).map { k ->
            val home = teams[(k * 2 + n) % 20]; val away = teams[(k * 2 + 1 + n * 3) % 20].let { if (it == home) teams[(k * 2 + 5) % 20] else it }
            val offset = (k - 2) * 2 * 3_600_000L + (n - 16) * 7 * 86_400_000L
            val status = when { offset < -2 * 3_600_000L -> GameStatus.FINISHED; offset <= 0 -> GameStatus.LIVE; else -> GameStatus.SCHEDULED }
            Game("fake-$n-$k", SportKind.FOOTBALL, "Sample League", home, away, status, base + offset,
                minute = if (status == GameStatus.LIVE) 34 else null, clock = if (status == GameStatus.LIVE) "34′" else null,
                homeScore = if (status == GameStatus.SCHEDULED) null else k % 3, awayScore = if (status == GameStatus.SCHEDULED) null else (k + 1) % 2,
                competitionId = leagueId, tags = if (k == 2) setOf(GameTag.DERBY) else emptySet(), round = round, season = season)
        })
    }

    /** Ten games played and six to come around now, a week apart, the third from now live. */
    override suspend fun teamGames(teamId: String, season: Int): LeagueAnswer<List<Game>> {
        val me = teams.firstOrNull { it.id == teamId } ?: Team(teamId, "Riverside FC", "RFC", colors[0])
        val others = teams.filter { it.id != teamId }
        val base = now() - now() % 3_600_000L
        return LeagueAnswer.Ok((-10 until 6).map { k ->
            val other = others[(k + 10) % others.size]
            val home = k % 2 == 0
            val at = base + k * 7 * 86_400_000L + if (k == 0) -30 * 60_000L else 0
            val status = when { k < 0 -> GameStatus.FINISHED; k == 0 -> GameStatus.LIVE; else -> GameStatus.SCHEDULED }
            val f = if (status == GameStatus.SCHEDULED) null else (k + 12) % 4
            val a = if (status == GameStatus.SCHEDULED) null else (k + 11) % 3
            Game("fake-t-$k", SportKind.FOOTBALL, "Sample League", if (home) me else other, if (home) other else me, status, at,
                minute = if (k == 0) 34 else null, clock = if (k == 0) "34′" else null,
                homeScore = if (home) f else a, awayScore = if (home) a else f, venue = if (home) "Riverside Park" else null,
                competitionId = "af:140", round = "Regular Season - ${17 + k}", season = season, tags = if (k == 2) setOf(GameTag.DERBY) else emptySet())
        })
    }

    override suspend fun scorers(leagueId: String, season: Int) = LeagueAnswer.Ok(listOf(
        Scorer("M. Reyes", teams[0], 9), Scorer("A. Ferrer", teams[1], 8), Scorer("J. Ibarra", teams[2], 7), Scorer("L. Ortega", teams[0], 6),
    ))
}
