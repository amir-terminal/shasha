package app.shasha.core.sports

import app.shasha.core.client.SourceException
import app.shasha.core.client.getAndRead
import kotlinx.coroutines.async
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import java.time.Instant
import java.time.ZoneId

/**
 * One of API-Sports' other sports (basketball, baseball, handball, volleyball…) through the Shasha sports proxy:
 * `GET <proxy>/<sport>/games?date=…&timezone=…`. These APIs share one shape (`id`, `timestamp`, `status.short`,
 * `league`, `country`, `teams`, `scores`) with the score either a number or `{ total }`. They have no live list:
 * the day list carries the scores, and the proxy refreshes it often while a game is on.
 * Checked against real answers for basketball, baseball, handball and volleyball (2026-12-04), ice hockey
 * and rugby (2026-12-05).
 */
class ApiSportsGamesFeed(
    private val http: OkHttpClient,
    private val base: String,
    private val sport: Sport,
    private val headers: Map<String, String>,
    private val budget: RequestBudget,
    private val listTtlMs: Long = 5 * 60_000L,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val now: () -> Long = System::currentTimeMillis,
) : SportsFeed {

    /** A sport's path on the proxy, how the app names it, its usual length and the leagues shown first. */
    data class Sport(val path: String, val kind: SportKind, val lengthMin: Int, val priority: List<Int>) {
        companion object {
            // League ids are API-Sports' own; the first ones seen in real answers, the rest VERIFY.
            val BASKETBALL = Sport("basketball", SportKind.BASKETBALL, 48, listOf(12, 120, 194, 117, 52, 2, 31, 56, 20))
            val BASEBALL = Sport("baseball", SportKind.BASEBALL, 180, listOf(1, 2, 5, 11, 49))
            val HANDBALL = Sport("handball", SportKind.HANDBALL, 60, listOf(131, 145, 39, 103, 35))
            val VOLLEYBALL = Sport("volleyball", SportKind.VOLLEYBALL, 120, listOf(25, 97, 88, 113, 140))
            // NHL, KHL, SHL, Liiga, Swiss National League, AHL, UK Elite League (seen 2026-12-05).
            val ICE_HOCKEY = Sport("hockey", SportKind.ICE_HOCKEY, 80, listOf(57, 35, 47, 16, 51, 58, 55))
            // United Rugby Championship, Top 14, Premiership Rugby, Sevens World Series, Europe Super Cup (seen 2026-12-05).
            val RUGBY = Sport("rugby", SportKind.RUGBY, 80, listOf(76, 16, 13, 112, 128, 83))
            val ALL = listOf(BASKETBALL, ICE_HOCKEY, BASEBALL, RUGBY, HANDBALL, VOLLEYBALL)
        }
    }

    private class Timed<T>(val value: T, val atMs: Long)

    @Volatile private var day: Timed<Pair<String, List<Game>>>? = null
    @Volatile private var pausedAtMs: Long? = null

    override val resumeAtMs: Long?
        get() = pausedAtMs?.let { at -> Instant.ofEpochMilli(at).atZone(java.time.ZoneOffset.UTC).toLocalDate().plusDays(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() }
            ?.takeIf { it > now() }

    override fun resumeAtFor(kind: SportKind): Long? = if (kind == sport.kind) resumeAtMs else null

    override suspend fun games(fromMs: Long, toMs: Long): List<Game> {
        val t = now()
        val today = Instant.ofEpochMilli(t).atZone(zone()).toLocalDate().toString()
        val cached = day?.takeIf { it.value.first == today }
        val list = if (cached != null && t - cached.atMs < budget.stretch(listTtlMs)) cached.value.second else {
            fetch("${sport.path}/games?date=$today&timezone=${zone().id}")?.let { r ->
                pick(r.mapNotNull { toGame(it, sport) }).also { day = Timed(today to it, t) }
            } ?: cached?.value?.second ?: emptyList()
        }
        return list.filter { it.kickoffMs + it.lengthMin * 2 * 60_000L >= fromMs && it.kickoffMs <= toMs }
    }

    private val otherDays = java.util.concurrent.ConcurrentHashMap<String, Timed<List<Game>>>()

    /** Another day's games: asked when the day is picked, then kept ([listTtlMs] ahead, for good once past). */
    override suspend fun day(date: java.time.LocalDate, zone: ZoneId, kinds: Set<SportKind>): List<Game> {
        if (sport.kind !in kinds) return emptyList()
        val t = now()
        val today = Instant.ofEpochMilli(t).atZone(zone()).toLocalDate()
        if (date == today) return super.day(date, zone, kinds)
        val key = date.toString()
        val cached = otherDays[key]
        val fresh = cached != null && (date < today && cached.value.isNotEmpty() || t - cached.atMs < budget.stretch(listTtlMs))
        if (fresh) return cached.value
        val got = fetch("${sport.path}/games?date=$key&timezone=${zone().id}")?.let { r -> pick(r.mapNotNull { toGame(it, sport) }) }
        if (got != null) {
            otherDays[key] = Timed(got, t)
            if (otherDays.size > 8) otherDays.keys.maxByOrNull { kotlin.math.abs(java.time.LocalDate.parse(it).toEpochDay() - today.toEpochDay()) }?.let(otherDays::remove)
        }
        return got ?: cached?.value ?: emptyList()
    }

    /** A game from today's list (these APIs' day list already has the score); asks only if the list is old. */
    override suspend fun game(id: String): Game? {
        if (!id.startsWith(prefix(sport))) return null
        day?.value?.second?.firstOrNull { it.id == id }?.let { cached -> if (now() - (day?.atMs ?: 0) < budget.stretch(listTtlMs)) return cached }
        val t = now()
        return games(t - 36 * 3_600_000L, t + 36 * 3_600_000L).firstOrNull { it.id == id } ?: day?.value?.second?.firstOrNull { it.id == id }
    }

    private suspend fun fetch(path: String): List<SportGame>? {
        if (base.isBlank()) return null
        if (!budget.take(RequestBudget.Kind.LIST)) { pausedAtMs = now(); return null }
        return try {
            http.getAndRead("$base/$path", headers = headers, secrets = headers.values.filter { it.isNotBlank() }) { res ->
                val body = json.decodeFromString(GamesEnvelope.serializer(), res.body.string())
                if (res.header(ApiFootballFeed.STALE_HEADER) == "1") pausedAtMs = now() else pausedAtMs = null
                body.response
            }
        } catch (e: SourceException) {
            if (e is SourceException.Http && e.code == 503) pausedAtMs = now()
            null
        }
    }

    /** The leagues people watch most first, then kick-off; from the other leagues only games being played. */
    private fun pick(games: List<Game>): List<Game> {
        val rank = { g: Game -> sport.priority.indexOf(g.competitionId?.substringAfterLast(':')?.toIntOrNull() ?: -1).let { if (it < 0) Int.MAX_VALUE else it } }
        val top = games.filter { rank(it) != Int.MAX_VALUE }.sortedWith(compareBy({ rank(it) }, { it.kickoffMs }))
        val live = games.filter { rank(it) == Int.MAX_VALUE && it.status == GameStatus.LIVE }.sortedBy { it.kickoffMs }
        return (top + live.take(MAX_OTHER_LIVE)).take(MAX_GAMES)
    }

    companion object {
        private const val MAX_GAMES = 20
        private const val MAX_OTHER_LIVE = 5
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

        fun viaProxy(http: OkHttpClient, url: String, appToken: String, sport: Sport, budget: RequestBudget, zone: () -> ZoneId = ZoneId::systemDefault, now: () -> Long = System::currentTimeMillis) =
            ApiSportsGamesFeed(http, url.trimEnd('/'), sport, if (appToken.isBlank()) emptyMap() else mapOf(ApiFootballFeed.APP_HEADER to appToken), budget, zone = zone, now = now)

        /** Called off, postponed or abandoned: not shown. */
        private val DROPPED = setOf("POST", "CANC", "ABD", "AWD", "WO", "SUSP", "INTR", "PST", "TBD", "AW")
        private val FINISHED = setOf("FT", "AOT", "AET", "AP", "PEN")

        internal fun toGame(g: SportGame, sport: Sport): Game? {
            val short = g.status.short
            if (short in DROPPED) return null
            val status = when (short) {
                "NS" -> GameStatus.SCHEDULED
                in FINISHED -> GameStatus.FINISHED
                else -> GameStatus.LIVE
            }
            val home = ApiFootballFeed.team(g.teams.home.id, g.teams.home.name, g.teams.home.logo, prefix(sport))
            val away = ApiFootballFeed.team(g.teams.away.id, g.teams.away.name, g.teams.away.logo, prefix(sport)).let { a -> ApiFootballFeed.distinct(home, a) }
            val country = (g.country?.name ?: g.league.country?.name)?.takeIf { it.isNotBlank() && !it.equals("World", true) }?.replace('-', ' ')
            return Game(
                id = prefix(sport) + g.id,
                sport = sport.kind,
                competition = listOfNotNull(country, g.league.name).joinToString(" · "),
                home = home, away = away, status = status,
                kickoffMs = g.timestamp * 1000,
                clock = when (status) { GameStatus.FINISHED -> "FT"; GameStatus.LIVE -> clock(short); else -> null },
                homeScore = if (status == GameStatus.SCHEDULED) null else score(g.scores?.home),
                awayScore = if (status == GameStatus.SCHEDULED) null else score(g.scores?.away),
                lengthMin = sport.lengthMin,
                competitionId = prefix(sport) + g.league.id,
                broadcasterHints = Broadcasters.forLeague(sport.kind, g.league.id),
            )
        }

        private fun prefix(sport: Sport) = "as-${sport.path}:"

        /** "Q2", "OT", "HT", "S3" (volleyball set), "IN7" (baseball inning), "P2" (hockey period): the provider's own short codes. */
        private fun clock(short: String): String = short

        /** The score is a number (handball, volleyball) or an object with a total (basketball, baseball). */
        private fun score(e: JsonElement?): Int? = when (e) {
            is JsonPrimitive -> e.intOrNull
            is JsonObject -> (e["total"] as? JsonPrimitive)?.intOrNull
            else -> null
        }
    }
}

@Serializable internal data class GamesEnvelope(val response: List<SportGame> = emptyList())
@Serializable internal data class SportGame(
    val id: Long, val timestamp: Long, val status: SportStatus, val league: SportLeague, val country: Named? = null,
    val teams: Teams, val scores: SportScores? = null,
)
@Serializable internal data class SportStatus(val short: String = "NS")
@Serializable internal data class SportLeague(val id: Int, val name: String, val country: Named? = null)
@Serializable internal data class Named(val name: String? = null)
@Serializable internal data class SportScores(val home: JsonElement? = null, val away: JsonElement? = null)

/**
 * Every sport in one feed: football first (it has details: events, stats, line-ups), then the others. A game is
 * looked up in each feed in turn; scores are paused when any feed says so.
 */
class CombinedSportsFeed(private val feeds: List<SportsFeed>) : SportsFeed {
    override suspend fun games(fromMs: Long, toMs: Long): List<Game> = kotlinx.coroutines.coroutineScope {
        feeds.map { f -> async { runCatching { f.games(fromMs, toMs) }.getOrDefault(emptyList()) } }.flatMap { it.await() }
    }

    override suspend fun day(date: java.time.LocalDate, zone: ZoneId, kinds: Set<SportKind>): List<Game> = kotlinx.coroutines.coroutineScope {
        feeds.map { f -> async { runCatching { f.day(date, zone, kinds) }.getOrDefault(emptyList()) } }.flatMap { it.await() }
    }

    override suspend fun game(id: String): Game? = feeds.firstNotNullOfOrNull { f -> runCatching { f.game(id) }.getOrNull() }

    override val resumeAtMs: Long? get() = feeds.firstNotNullOfOrNull { it.resumeAtMs }

    override fun resumeAtFor(kind: SportKind): Long? = feeds.firstNotNullOfOrNull { it.resumeAtFor(kind) }

    /** Football's plan decides (the other API-Sports feeds don't report theirs yet). */
    override fun covers(date: java.time.LocalDate): Boolean = feeds.all { it.covers(date) }
}
