package app.shasha.core.sports

import app.shasha.core.client.SourceException
import app.shasha.core.client.getAndRead
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Football scores in API-Football's format (api-sports.io), read either through the Shasha sports proxy
 * ([viaProxy], how the app works: the proxy holds the key and asks the provider once for every TV) or straight
 * from the provider with a key ([direct], tests and development).
 * - today's fixtures: one request, kept [Ttl.dayMs];
 * - while games are live: `live=all` (one request) at most every [Ttl.liveMs] updates their scores;
 * - one game with events and stats (`id=`): kept [Ttl.detailMs] while live, for good once finished;
 * - [RequestBudget] keeps a reserve so a watched game keeps its score; intervals double when it runs low.
 * Credentials travel in headers, never in the URL, and are scrubbed from every error message.
 * Team crests come from the provider (owner's decision); the app draws a shield until they load.
 * When the day's requests run out, [resumeAtMs] says when scores update again (00:00 UTC).
 */
class ApiFootballFeed(
    private val http: OkHttpClient,
    private val base: String,
    private val headers: Map<String, String>,
    private val budget: RequestBudget,
    private val ttl: Ttl = Ttl.DIRECT,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val now: () -> Long = System::currentTimeMillis,
) : SportsFeed {

    /** How long each answer is kept before asking again. */
    data class Ttl(val dayMs: Long, val liveMs: Long, val detailMs: Long) {
        companion object {
            /** Straight to the provider: its 100 requests a day are this install's. */
            val DIRECT = Ttl(60 * 60_000L, 10 * 60_000L, 3 * 60_000L)
            /** Through the proxy: it decides how often the provider is asked; asking it is cheap. */
            val PROXY = Ttl(20 * 60_000L, 2 * 60_000L, 60_000L)
        }
    }

    private class Timed<T>(val value: T, val atMs: Long)

    @Volatile private var day: Timed<Pair<LocalDate, List<Game>>>? = null
    @Volatile private var live: Timed<List<Game>>? = null
    private val details = java.util.concurrent.ConcurrentHashMap<String, Timed<Game>>()

    /** Set when the last answer was old or refused because the day's requests ran out; cleared by a fresh answer. */
    @Volatile private var pausedAtMs: Long? = null

    override val resumeAtMs: Long?
        get() = pausedAtMs?.let { at -> Instant.ofEpochMilli(at).atZone(java.time.ZoneOffset.UTC).toLocalDate().plusDays(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() }
            ?.takeIf { it > now() }

    override fun resumeAtFor(kind: SportKind): Long? = if (kind == SportKind.FOOTBALL) resumeAtMs else null

    private fun pause() { pausedAtMs = now() }

    override suspend fun games(fromMs: Long, toMs: Long): List<Game> {
        val t = now()
        val today = Instant.ofEpochMilli(t).atZone(zone()).toLocalDate()
        val cached = day?.takeIf { it.value.first == today }
        val list = if (cached != null && t - cached.atMs < budget.stretch(ttl.dayMs)) cached.value.second else {
            fetch("fixtures?date=$today&timezone=${zone().id}", RequestBudget.Kind.LIST)?.let { r ->
                pick(r.mapNotNull(::toGame)).also { day = Timed(today to it, t) }
            } ?: cached?.value?.second ?: emptyList()
        }
        val withLive = mergeLive(list, t)
        // Events and stats come from the detail request; the score from whichever is newer (the list's live merge).
        return withLive.map { g -> details[g.id]?.value?.let { d -> g.copy(events = d.events.ifEmpty { g.events }, stats = d.stats.ifEmpty { g.stats }) } ?: g }
            .filter { it.kickoffMs + it.lengthMin * 2 * 60_000L >= fromMs && it.kickoffMs <= toMs }
    }

    /** Another day's fixtures: asked when the day is picked, then kept ([Ttl.dayMs] ahead, for good once past). */
    private val otherDays = java.util.concurrent.ConcurrentHashMap<LocalDate, Timed<List<Game>>>()

    /** The days the provider's plan shows, as days from today, once it has said so ("try from … to …"). */
    @Volatile private var planDays: IntRange? = null

    override fun covers(date: LocalDate): Boolean {
        val r = planDays ?: return true
        val today = Instant.ofEpochMilli(now()).atZone(zone()).toLocalDate()
        return (date.toEpochDay() - today.toEpochDay()).toInt() in r
    }

    /** "Free plans do not have access to this date, try from 2026-12-06 to 2026-12-08." */
    private fun learnPlan(body: String) {
        val m = PLAN_RANGE.find(body) ?: return
        val today = Instant.ofEpochMilli(now()).atZone(zone()).toLocalDate().toEpochDay()
        val from = runCatching { LocalDate.parse(m.groupValues[1]).toEpochDay() - today }.getOrNull() ?: return
        val to = runCatching { LocalDate.parse(m.groupValues[2]).toEpochDay() - today }.getOrNull() ?: return
        planDays = from.toInt()..to.toInt()
    }

    override suspend fun day(date: LocalDate, zone: ZoneId, kinds: Set<SportKind>): List<Game> {
        if (SportKind.FOOTBALL !in kinds) return emptyList()
        val t = now()
        val today = Instant.ofEpochMilli(t).atZone(zone()).toLocalDate()
        if (date == today) return super.day(date, zone, kinds)
        val cached = otherDays[date]
        if (!covers(date)) return cached?.value ?: emptyList()
        val fresh = cached != null && (date < today && cached.value.isNotEmpty() || t - cached.atMs < budget.stretch(ttl.dayMs))
        if (fresh) return cached.value
        val got = fetch("fixtures?date=$date&timezone=${zone().id}", RequestBudget.Kind.LIST)?.let { r -> pick(r.mapNotNull(::toGame)) }
        if (got != null) {
            otherDays[date] = Timed(got, t)
            if (otherDays.size > MAX_OTHER_DAYS) otherDays.keys.maxByOrNull { kotlin.math.abs(it.toEpochDay() - today.toEpochDay()) }?.let(otherDays::remove)
        }
        return got ?: cached?.value ?: emptyList()
    }

    override suspend fun game(id: String): Game? {
        val t = now()
        val cached = details[id]
        val ttl = when (cached?.value?.status) { GameStatus.FINISHED -> Long.MAX_VALUE; GameStatus.LIVE -> budget.stretch(ttl.detailMs); else -> budget.stretch(ttl.dayMs) }
        if (cached != null && t - cached.atMs < ttl) return cached.value
        val fixtureId = id.removePrefix(ID_PREFIX).takeIf { it.all(Char::isDigit) && it.isNotEmpty() } ?: return cached?.value
        val fresh = fetch("fixtures?id=$fixtureId&timezone=${zone().id}", RequestBudget.Kind.DETAIL)?.firstOrNull()?.let(::toGame)
        if (fresh != null) details[id] = Timed(fresh, t)
        return fresh ?: cached?.value ?: day?.value?.second?.firstOrNull { it.id == id }
    }

    /** Live scores for today's list: one `live=all` request at most every [Ttl.liveMs] while some game is on. */
    private suspend fun mergeLive(list: List<Game>, t: Long): List<Game> {
        val anyOn = list.any { it.status == GameStatus.LIVE || (it.status == GameStatus.SCHEDULED && it.kickoffMs <= t) }
        if (!anyOn) return list
        val cached = live
        val games = if (cached != null && t - cached.atMs < budget.stretch(ttl.liveMs)) cached.value else {
            fetch("fixtures?live=all&timezone=${zone().id}", RequestBudget.Kind.LIST)?.mapNotNull(::toGame)?.also { live = Timed(it, t) } ?: cached?.value
        } ?: return list
        val byId = games.associateBy { it.id }
        val ids = list.map { it.id }.toSet()
        return list.map { g ->
            byId[g.id]?.let { l -> g.copy(status = l.status, minute = l.minute, clock = l.clock, homeScore = l.homeScore, awayScore = l.awayScore, events = l.events.ifEmpty { g.events }) }
                // Gone from live=all after kick-off: finished meanwhile; the next day refresh confirms it.
                ?: g
        } + pick(games.filter { it.id !in ids }).take(MAX_EXTRA_LIVE)
    }

    private suspend fun fetch(path: String, kind: RequestBudget.Kind): List<Fixture>? {
        if (base.isBlank()) return null
        if (!budget.take(kind)) { pause(); return null }
        return try {
            http.getAndRead("$base/$path", headers = headers, secrets = headers.values.filter { it.isNotBlank() }) { res ->
                res.header("x-ratelimit-requests-remaining")?.toIntOrNull()?.let(budget::sync)
                val body = json.decodeFromString(Envelope.serializer(), res.body.string())
                if (body.hasErrors()) {
                    // "Too many requests … per minute" is not the day's limit: the next poll tries again.
                    val said = body.errors.toString()
                    if (said.contains("request", ignoreCase = true) && !said.contains("minute", ignoreCase = true)) { budget.exhaust(); pause() }
                    null
                } else {
                    // The proxy serves its last answer, marked, once the provider can't be asked today.
                    if (res.header(STALE_HEADER) == "1") pause() else pausedAtMs = null
                    body.response
                }
            }
        } catch (e: SourceException) {
            // 503 from the proxy: nothing saved and the provider's day is used up (or no key).
            if (e is SourceException.Http && e.code == 503) pause()
            if (e is SourceException.Http) learnPlan(e.body)
            null
        }
    }

    /** Games worth a row: the leagues people watch most first, then kick-off; finished ones last. */
    private fun pick(games: List<Game>): List<Game> {
        val rank = { g: Game -> PRIORITY.indexOf(g.leagueId).let { if (it < 0) PRIORITY.size else it } }
        val top = games.filter { rank(it) < PRIORITY.size }.sortedWith(compareBy({ rank(it) }, { it.kickoffMs }))
        val rest = games.filter { rank(it) == PRIORITY.size && it.status == GameStatus.LIVE }.sortedBy { it.kickoffMs }
        return (top + rest).take(MAX_GAMES)
    }

    private val Game.leagueId: Int get() = competitionId?.removePrefix(ID_PREFIX)?.toIntOrNull() ?: -1

    companion object {
        const val BASE = "https://v3.football.api-sports.io"
        const val KEY_HEADER = "x-apisports-key"
        const val ID_PREFIX = "af:"
        const val APP_HEADER = "x-shasha-app"
        const val STALE_HEADER = "x-shasha-stale"

        /** Straight to the provider with a key (tests, development). A blank key asks nothing. */
        fun direct(http: OkHttpClient, key: String, budget: RequestBudget, zone: () -> ZoneId = ZoneId::systemDefault, now: () -> Long = System::currentTimeMillis, base: String = BASE) =
            ApiFootballFeed(http, if (key.isBlank()) "" else base, mapOf(KEY_HEADER to key), budget, Ttl.DIRECT, zone, now)

        /** Through the Shasha sports proxy; [appToken] is the optional token the proxy may require. */
        fun viaProxy(http: OkHttpClient, url: String, appToken: String, budget: RequestBudget, zone: () -> ZoneId = ZoneId::systemDefault, now: () -> Long = System::currentTimeMillis) =
            ApiFootballFeed(http, url.trimEnd('/'), if (appToken.isBlank()) emptyMap() else mapOf(APP_HEADER to appToken), budget, Ttl.PROXY, zone, now)
        private const val MAX_GAMES = 40
        private const val MAX_EXTRA_LIVE = 10
        /** Days other than today kept at once (the day picker offers five). */
        private const val MAX_OTHER_DAYS = 8
        private val PLAN_RANGE = Regex("""access to this date.*?from (\d{4}-\d{2}-\d{2}) to (\d{4}-\d{2}-\d{2})""", RegexOption.IGNORE_CASE)

        /**
         * League ids people in the app's audience watch most, in order (VERIFY against the provider's /leagues):
         * world and continental cups, the big five, Arab leagues, then other popular ones.
         */
        val PRIORITY = listOf(
            1, 4, 9, 6, 2, 3, 848, 17, 12, // World Cup, Euro, Copa América, AFCON, UCL, UEL, UECL, AFC CL, CAF CL
            39, 140, 135, 78, 61, // England, Spain, Italy, Germany, France
            307, 305, 301, 233, 200, 202, 186, // Saudi, Qatar, UAE, Egypt, Morocco, Tunisia, Algeria
            45, 143, 137, 81, 66, // national cups
            88, 94, 253, // Netherlands, Portugal, MLS
        )

        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

        /** A provider fixture as the app's [Game]. */
        internal fun toGame(f: Fixture): Game? {
            val status = when (f.fixture.status.short) {
                "TBD", "NS" -> GameStatus.SCHEDULED
                "1H", "HT", "2H", "ET", "BT", "P", "LIVE", "INT", "SUSP" -> GameStatus.LIVE
                "FT", "AET", "PEN" -> GameStatus.FINISHED
                else -> return null // postponed, cancelled, abandoned, awarded
            }
            val elapsed = f.fixture.status.elapsed
            val extra = f.fixture.status.extra
            val clock = when (f.fixture.status.short) {
                "HT" -> "HT"
                "BT" -> "ET · HT"
                "P" -> "PENS"
                "FT", "AET", "PEN" -> "FT"
                else -> elapsed?.let { if (extra != null && extra > 0) "$it+$extra′" else "$it′" }
            }
            val home = team(f.teams.home.id, f.teams.home.name, f.teams.home.logo)
            val away = distinct(home, team(f.teams.away.id, f.teams.away.name, f.teams.away.logo))
            val events = f.events.orEmpty().mapNotNull { e ->
                val kind = when {
                    e.type.equals("Goal", true) && !e.detail.orEmpty().contains("Missed", true) -> EventKind.GOAL
                    e.type.equals("Card", true) && e.detail.orEmpty().contains("Yellow", true) && !e.detail.orEmpty().contains("Second", true) -> EventKind.YELLOW_CARD
                    e.type.equals("Card", true) -> EventKind.RED_CARD
                    e.type.equals("subst", true) -> EventKind.SUBSTITUTION
                    else -> null
                } ?: return@mapNotNull null
                GameEvent(e.time.elapsed ?: 0, ID_PREFIX + e.team.id, e.player.name.orEmpty(), kind,
                    penalty = kind == EventKind.GOAL && e.detail.orEmpty().equals("Penalty", true))
            }
            val country = f.league.country?.takeIf { it.isNotBlank() && !it.equals("World", true) }?.replace('-', ' ') // "Saudi-Arabia"
            return Game(
                id = ID_PREFIX + f.fixture.id,
                sport = SportKind.FOOTBALL,
                competition = listOfNotNull(country, f.league.name).joinToString(" · "),
                home = home, away = away, status = status,
                kickoffMs = f.fixture.timestamp * 1000,
                minute = if (status == GameStatus.LIVE) elapsed else null,
                clock = clock,
                homeScore = f.goals.home, awayScore = f.goals.away,
                events = events,
                venue = f.fixture.venue?.name,
                competitionId = ID_PREFIX + f.league.id,
                broadcasterHints = Broadcasters.football(f.league.id),
                lineups = lineups(f),
                stats = stats(f, home.id, away.id),
                tags = FollowCatalog.tagsOfRound(f.league.round),
                round = f.league.round,
                season = f.league.season,
            )
        }

        /** A team with initials, a tone and the provider's crest (https only); shared by every API-Sports sport. */
        internal fun team(id: Int, name: String, logo: String?, prefix: String = ID_PREFIX): Team {
            val words = name.split(' ', '-').filter { w -> w.any(Char::isLetter) }
            val short = when {
                words.size >= 3 -> words.take(3).joinToString("") { it.take(1) }
                words.size == 2 -> words[0].take(1) + words[1].take(2)
                else -> name.filter(Char::isLetter).take(3)
            }.uppercase()
            val crest = logo?.trim()?.takeIf { it.startsWith("https://") && it.length < 300 }
            return Team(prefix + id, name, short, TONES[Math.floorMod(id, TONES.size)], crest)
        }

        /** Two crests in the same colour read as one team: the away side moves to the next tone. */
        internal fun distinct(home: Team, away: Team): Team =
            if (away.color == home.color) away.copy(color = TONES[(TONES.indexOf(away.color) + 1) % TONES.size]) else away

        private fun lineups(f: Fixture): List<Lineup> = f.lineups.orEmpty().mapNotNull { l ->
            fun List<PlayerSlot>.players() = mapNotNull { s -> s.player.name?.trim()?.takeIf { it.isNotEmpty() }?.let { LineupPlayer(s.player.number, it, s.player.pos) } }
            val starters = l.startXI.players()
            if (starters.isEmpty()) null
            else Lineup(ID_PREFIX + l.team.id, l.formation?.takeIf { it.isNotBlank() }, starters, l.substitutes.players(), l.coach?.name?.takeIf { it.isNotBlank() })
        }

        private fun stats(f: Fixture, homeId: String, awayId: String): List<GameStat> {
            val by = f.statistics.orEmpty().associate { s -> (ID_PREFIX + s.team.id) to s.statistics.associate { it.type to number(it.value) } }
            val h = by[homeId] ?: return emptyList()
            val a = by[awayId] ?: return emptyList()
            return listOf(
                StatKind.POSSESSION to "Ball Possession", StatKind.SHOTS to "Total Shots", StatKind.ON_TARGET to "Shots on Goal",
                StatKind.CORNERS to "Corner Kicks", StatKind.FOULS to "Fouls", StatKind.YELLOW_CARDS to "Yellow Cards",
            ).mapNotNull { (kind, name) ->
                val hv = h[name]; val av = a[name]
                if (hv == null && av == null) null else GameStat(kind, hv ?: 0, av ?: 0)
            }
        }

        /** 11, "58%", null → 11, 58, null. */
        private fun number(v: JsonElement?): Int? = (v as? JsonPrimitive)?.let { p -> p.intOrNull ?: p.content.trimEnd('%').toIntOrNull() }

        /** Crest tones for teams (the provider gives no colours); the same team always gets the same one. */
        private val TONES = longArrayOf(
            0xFF2F6FD6, 0xFFC8423A, 0xFF2E9E5B, 0xFFD6A419, 0xFF6E56CF, 0xFFE07B39, 0xFF1F8A99, 0xFFB03A7A, 0xFF5E7A2E, 0xFF8A5A3C,
        ).toList()
    }
}

@Serializable internal data class Envelope(val errors: JsonElement? = null, val response: List<Fixture> = emptyList()) {
    fun hasErrors(): Boolean = when (val e = errors) {
        is JsonArray -> e.isNotEmpty()
        is JsonObject -> e.isNotEmpty()
        else -> false
    }
}
@Serializable internal data class Fixture(
    val fixture: FixtureInfo, val league: League, val teams: Teams, val goals: Goals,
    val events: List<Event>? = null, val statistics: List<TeamStats>? = null, val lineups: List<LineupJson>? = null,
)
@Serializable internal data class LineupJson(
    val team: TeamId, val formation: String? = null, val coach: Player? = null,
    val startXI: List<PlayerSlot> = emptyList(), val substitutes: List<PlayerSlot> = emptyList(),
)
@Serializable internal data class PlayerSlot(val player: SheetPlayer)
@Serializable internal data class SheetPlayer(val name: String? = null, val number: Int? = null, val pos: String? = null)
@Serializable internal data class FixtureInfo(val id: Long, val timestamp: Long, val status: Status, val venue: Venue? = null)
@Serializable internal data class Status(val short: String, val elapsed: Int? = null, val extra: Int? = null)
@Serializable internal data class Venue(val name: String? = null)
@Serializable internal data class League(val id: Int, val name: String, val country: String? = null, val round: String? = null, val season: Int? = null)
@Serializable internal data class Teams(val home: TeamRef, val away: TeamRef)
@Serializable internal data class TeamRef(val id: Int, val name: String, val logo: String? = null)
@Serializable internal data class Goals(val home: Int? = null, val away: Int? = null)
@Serializable internal data class Event(val time: EventTime, val team: TeamId, val player: Player = Player(), val type: String, val detail: String? = null)
@Serializable internal data class EventTime(val elapsed: Int? = null)
@Serializable internal data class TeamId(val id: Int)
@Serializable internal data class Player(val name: String? = null)
@Serializable internal data class TeamStats(val team: TeamId, val statistics: List<StatItem> = emptyList())
@Serializable internal data class StatItem(val type: String, val value: JsonElement? = null)
