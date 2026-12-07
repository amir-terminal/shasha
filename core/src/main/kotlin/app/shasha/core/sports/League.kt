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

/** A league's table, rounds, a round's games and top scorers (League page). Ids are the app's ("af:140"). */
interface LeagueFeed {
    suspend fun table(leagueId: String, season: Int): LeagueAnswer<List<TableRow>>
    suspend fun rounds(leagueId: String, season: Int): LeagueAnswer<List<String>>
    suspend fun currentRound(leagueId: String, season: Int): LeagueAnswer<String?>
    suspend fun roundGames(leagueId: String, season: Int, round: String): LeagueAnswer<List<Game>>
    suspend fun scorers(leagueId: String, season: Int): LeagueAnswer<List<Scorer>>
    /** A team's season in every competition (Team page). [teamId] is the app's ("af:541"). */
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
    /** MLS, Brazil (A, B), Argentina, Japan, Korea, China, Norway, Sweden, Finland (VERIFY with /leagues seasons). */
    private val CALENDAR_YEAR = setOf(253, 71, 72, 128, 98, 292, 169, 103, 113, 244)

    /** The season under way on [today] for [leagueId] ("af:140"); a game's own [known] season wins. */
    fun current(leagueId: String, today: LocalDate, known: Int? = null): Int {
        if (known != null) return known
        val id = leagueId.removePrefix(ApiFootballFeed.ID_PREFIX).toIntOrNull()
        return when {
            id in CALENDAR_YEAR -> today.year
            today.monthValue >= 7 -> today.year
            else -> today.year - 1
        }
    }

    /** "2025/26", or "2026" for a calendar-year league. */
    fun label(leagueId: String, season: Int): String {
        val id = leagueId.removePrefix(ApiFootballFeed.ID_PREFIX).toIntOrNull()
        return if (id in CALENDAR_YEAR) "$season" else "$season/" + ((season + 1) % 100).toString().padStart(2, '0')
    }
}

/**
 * The League page questions in API-Football's format, through the Shasha sports proxy (`/standings`,
 * `/fixtures/rounds`, `/fixtures?…&round=…`, `/players/topscorers`). Answers are kept in memory: a table, the
 * rounds and the scorers for [tableMs], a round's games for [roundMs] (shorter while one is live). A season the
 * plan doesn't have comes back as [LeagueAnswer.NotInPlan] and isn't asked again for a day.
 */
class ApiFootballLeague(
    private val http: OkHttpClient,
    private val base: String,
    private val headers: Map<String, String>,
    private val budget: RequestBudget,
    private val now: () -> Long = System::currentTimeMillis,
    private val tableMs: Long = 30 * 60_000L,
    private val roundMs: Long = 20 * 60_000L,
    private val liveRoundMs: Long = 2 * 60_000L,
) : LeagueFeed {
    private class Timed(val value: LeagueAnswer<*>, val atMs: Long, val ttlMs: Long)
    private val cache = ConcurrentHashMap<String, Timed>()

    override suspend fun table(leagueId: String, season: Int): LeagueAnswer<List<TableRow>> =
        ask("standings?league=${num(leagueId)}&season=$season", tableMs) { body ->
            val r = json.decodeFromString(StandingsEnvelope.serializer(), body).response
            val groups = r.firstOrNull()?.league?.standings.orEmpty()
            groups.flatten().map { s ->
                TableRow(
                    rank = s.rank, team = ApiFootballFeed.team(s.team.id, s.team.name, s.team.logo),
                    played = s.all.played ?: 0, won = s.all.win ?: 0, drawn = s.all.draw ?: 0, lost = s.all.lose ?: 0,
                    goalDiff = s.goalsDiff ?: 0, points = s.points ?: 0, form = s.form.orEmpty().filter { it in "WDL" },
                    zone = zone(s.description), group = s.group?.takeIf { groups.size > 1 },
                )
            }
        }

    override suspend fun rounds(leagueId: String, season: Int): LeagueAnswer<List<String>> =
        ask("fixtures/rounds?league=${num(leagueId)}&season=$season", 24 * tableMs) { body -> json.decodeFromString(RoundsEnvelope.serializer(), body).response }

    override suspend fun currentRound(leagueId: String, season: Int): LeagueAnswer<String?> =
        ask("fixtures/rounds?league=${num(leagueId)}&season=$season&current=true", tableMs) { body -> json.decodeFromString(RoundsEnvelope.serializer(), body).response.firstOrNull() }

    override suspend fun roundGames(leagueId: String, season: Int, round: String): LeagueAnswer<List<Game>> {
        val path = "fixtures?league=${num(leagueId)}&season=$season&round=${java.net.URLEncoder.encode(round, "UTF-8").replace("+", "%20")}"
        return ask(path, roundMs, liveTtl = { v -> if ((v as List<*>).any { (it as Game).status == GameStatus.LIVE }) liveRoundMs else roundMs }) { body ->
            json.decodeFromString(Envelope.serializer(), body).response.mapNotNull(ApiFootballFeed::toGame).sortedBy { it.kickoffMs }
        }
    }

    override suspend fun scorers(leagueId: String, season: Int): LeagueAnswer<List<Scorer>> =
        ask("players/topscorers?league=${num(leagueId)}&season=$season", tableMs) { body ->
            json.decodeFromString(ScorersEnvelope.serializer(), body).response.mapNotNull { s ->
                val st = s.statistics.firstOrNull() ?: return@mapNotNull null
                val name = s.player.name?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                Scorer(name, ApiFootballFeed.team(st.team.id, st.team.name, st.team.logo), st.goals.total ?: 0)
            }
        }

    override suspend fun teamGames(teamId: String, season: Int): LeagueAnswer<List<Game>> {
        val id = teamId.removePrefix(ApiFootballFeed.ID_PREFIX).toIntOrNull() ?: return LeagueAnswer.Unavailable
        if (!teamId.startsWith(ApiFootballFeed.ID_PREFIX)) return LeagueAnswer.Unavailable
        // Asked again sooner on a game day: while one is playing or starts within three hours.
        val near = { v: Any? -> (v as List<*>).any { g -> (g as Game).status == GameStatus.LIVE || kotlin.math.abs(g.kickoffMs - now()) < 3 * 3_600_000L } }
        return ask("fixtures?team=$id&season=$season", roundMs, liveTtl = { v -> if (near(v)) liveRoundMs else roundMs }) { body ->
            json.decodeFromString(Envelope.serializer(), body).response.mapNotNull(ApiFootballFeed::toGame).sortedBy { it.kickoffMs }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> ask(path: String, ttlMs: Long, liveTtl: ((Any?) -> Long)? = null, read: (String) -> T): LeagueAnswer<T> {
        val t = now()
        cache[path]?.takeIf { t - it.atMs < it.ttlMs }?.let { return it.value as LeagueAnswer<T> }
        if (base.isBlank()) return LeagueAnswer.Unavailable
        if (!budget.take(RequestBudget.Kind.DETAIL)) return (cache[path]?.value as? LeagueAnswer<T>) ?: LeagueAnswer.Unavailable
        val answer: LeagueAnswer<T> = try {
            http.getAndRead("$base/$path", headers = headers, secrets = headers.values.filter { it.isNotBlank() }) { res ->
                res.header("x-ratelimit-requests-remaining")?.toIntOrNull()?.let(budget::sync)
                val body = res.body.string()
                val env = json.decodeFromString(ErrorsOnly.serializer(), body)
                if (env.hasErrors()) refusal(env.errors.toString()) else LeagueAnswer.Ok(read(body))
            }
        } catch (e: SourceException) {
            if (e is SourceException.Http) refusal(e.body) else LeagueAnswer.Unavailable
        }
        when (answer) {
            is LeagueAnswer.Ok -> cache[path] = Timed(answer, t, liveTtl?.invoke(answer.value) ?: ttlMs)
            is LeagueAnswer.NotInPlan -> cache[path] = Timed(answer, t, DAY_MS)
            LeagueAnswer.Unavailable -> return (cache[path]?.value as? LeagueAnswer.Ok<T>) ?: answer
        }
        return answer
    }

    private fun refusal(said: String): LeagueAnswer<Nothing> {
        if (!said.contains("access to this season", true) && !said.contains("try from", true)) return LeagueAnswer.Unavailable
        val m = SEASONS.find(said)
        return LeagueAnswer.NotInPlan(m?.groupValues?.get(1)?.toIntOrNull(), m?.groupValues?.get(2)?.toIntOrNull())
    }

    private fun num(leagueId: String): Int = leagueId.removePrefix(ApiFootballFeed.ID_PREFIX).toIntOrNull() ?: -1

    companion object {
        private const val DAY_MS = 24 * 60 * 60_000L
        private val SEASONS = Regex("""try from (\d{4}) to (\d{4})""", RegexOption.IGNORE_CASE)
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

        /** "Promotion - Champions League (Group Stage: )" → CHAMPIONS; nothing said → no zone. */
        internal fun zone(description: String?): TableZone? {
            val d = description?.takeIf { it.isNotBlank() } ?: return null
            return when {
                d.contains("Champions League", true) -> TableZone.CHAMPIONS
                d.contains("Europa League", true) -> TableZone.EUROPA
                d.contains("Conference", true) -> TableZone.CONFERENCE
                d.contains("Relegation", true) -> TableZone.RELEGATION
                d.contains("Promotion", true) -> TableZone.PROMOTION
                else -> TableZone.OTHER
            }
        }

        /** Through the Shasha sports proxy, like [ApiFootballFeed.viaProxy]. */
        fun viaProxy(http: OkHttpClient, url: String, appToken: String, budget: RequestBudget) =
            ApiFootballLeague(http, url.trimEnd('/'), if (appToken.isBlank()) emptyMap() else mapOf(ApiFootballFeed.APP_HEADER to appToken), budget)
    }
}

@Serializable internal data class ErrorsOnly(val errors: JsonElement? = null) {
    fun hasErrors(): Boolean = Envelope(errors).hasErrors()
}
@Serializable internal data class StandingsEnvelope(val response: List<StandingsLeagueWrap> = emptyList())
@Serializable internal data class StandingsLeagueWrap(val league: StandingsLeague)
@Serializable internal data class StandingsLeague(val standings: List<List<StandingRow>> = emptyList())
@Serializable internal data class StandingRow(
    val rank: Int, val team: TeamRef, val points: Int? = null, val goalsDiff: Int? = null, val group: String? = null,
    val form: String? = null, val description: String? = null, val all: Record = Record(),
)
@Serializable internal data class Record(val played: Int? = null, val win: Int? = null, val draw: Int? = null, val lose: Int? = null)
@Serializable internal data class RoundsEnvelope(val response: List<String> = emptyList())
@Serializable internal data class ScorersEnvelope(val response: List<ScorerJson> = emptyList())
@Serializable internal data class ScorerJson(val player: Player = Player(), val statistics: List<ScorerStats> = emptyList())
@Serializable internal data class ScorerStats(val team: TeamRef, val goals: ScorerGoals = ScorerGoals())
@Serializable internal data class ScorerGoals(val total: Int? = null)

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
