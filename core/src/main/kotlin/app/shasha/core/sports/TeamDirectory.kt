package app.shasha.core.sports

import app.shasha.core.client.getAndRead
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneOffset

/** A team someone can follow; [id] is the same id games carry, so a followed team is found in any game. */
data class TeamChoice(val id: String, val name: String, val detail: String?, val crestUrl: String?, val sport: SportKind)

/**
 * Teams through the Shasha sports proxy: search by name (`/teams?search=`, `/<sport>/teams?search=`) and a
 * league's teams (`/teams?league=&season=`). The proxy keeps answers a week, so the provider is asked once per
 * name for everyone. Errors are thrown as [app.shasha.core.client.SourceException] (429: busy, try again shortly).
 */
class TeamDirectory(
    private val http: OkHttpClient,
    private val base: String,
    private val headers: Map<String, String>,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** A sport with teams on the proxy: football at the root, the others under their own path. */
    data class TeamSport(val kind: SportKind, val path: String?, val prefix: String) {
        companion object {
            val FOOTBALL = TeamSport(SportKind.FOOTBALL, null, ApiFootballFeed.ID_PREFIX)
            fun of(s: ApiSportsGamesFeed.Sport) = TeamSport(s.kind, s.path, "as-${s.path}:")
            val ALL = listOf(FOOTBALL) + ApiSportsGamesFeed.Sport.ALL.map(::of)
            fun forKind(kind: SportKind) = ALL.firstOrNull { it.kind == kind }
        }
    }

    /** A country's top football league; [country] as the provider writes it in competitions ("Saudi Arabia"). */
    data class Region(val code: String, val country: String, val league: Int, val calendarSeason: Boolean = false)

    /** Teams named like [query] (3+ letters), names starting with it first. */
    suspend fun search(query: String, sport: TeamSport = TeamSport.FOOTBALL): List<TeamChoice> {
        val q = query.trim()
        if (q.length < 3 || base.isBlank()) return emptyList()
        val found = read("${sport.path?.let { "$it/" }.orEmpty()}teams?search=${URLEncoder.encode(q, "UTF-8").replace("+", "%20")}", sport)
        return found.sortedBy { if (it.name.startsWith(q, ignoreCase = true)) 0 else 1 }.take(MAX_RESULTS)
    }

    /** The clubs of [region]'s top league (the proxy uses the newest season the plan allows). */
    suspend fun league(region: Region): List<TeamChoice> {
        if (base.isBlank()) return emptyList()
        return read("teams?league=${region.league}&season=${season(region, now())}", TeamSport.FOOTBALL)
    }

    private suspend fun read(path: String, sport: TeamSport): List<TeamChoice> =
        http.getAndRead("$base/$path", headers = headers, secrets = headers.values.filter { it.isNotBlank() }) { res ->
            parse(res.body.string(), sport)
        }

    companion object {
        private const val MAX_RESULTS = 12
        private val json = Json { ignoreUnknownKeys = true }

        fun viaProxy(http: OkHttpClient, url: String, appToken: String) =
            TeamDirectory(http, url.trimEnd('/'), if (appToken.isBlank()) emptyMap() else mapOf(ApiFootballFeed.APP_HEADER to appToken))

        /**
         * Football answers nest the team (`{team:{id,name,country,logo,national}}`); the other sports' are flat
         * with `country` an object. National teams say so in the detail line.
         */
        internal fun parse(body: String, sport: TeamSport): List<TeamChoice> {
            val list = runCatching { json.parseToJsonElement(body).jsonObject["response"]?.jsonArray }.getOrNull() ?: return emptyList()
            return list.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val t = (o["team"] as? JsonObject) ?: o
                val id = t["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                val name = t["name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val country = when (val c = t["country"]) {
                    is JsonObject -> c["name"]?.jsonPrimitive?.contentOrNull
                    null -> null
                    else -> c.jsonPrimitive.contentOrNull
                }?.replace('-', ' ')?.takeIf { it.isNotBlank() && !it.equals("World", true) }
                val national = t["national"]?.jsonPrimitive?.booleanOrNull == true
                val logo = ApiFootballFeed.team(id, name, t["logo"]?.jsonPrimitive?.contentOrNull, sport.prefix).crestUrl
                TeamChoice(sport.prefix + id, name, if (national) listOfNotNull(country, "national").joinToString(" · ") else country, logo, sport.kind)
            }.distinctBy { it.id }
        }

        /** A season as the provider names it: the year it started (August to May leagues) or the calendar year. */
        fun season(region: Region, nowMs: Long): String {
            val d = Instant.ofEpochMilli(nowMs).atZone(ZoneOffset.UTC).toLocalDate()
            return (if (region.calendarSeason || d.monthValue >= 7) d.year else d.year - 1).toString()
        }

        // API-Football league ids, checked against real fixtures (Dec 2026) except 144 Belgium, 233 Egypt and 71 Brazil
        // (no games those days; their neighbours 145 Challenger Pro League and 73 Copa do Brasil fit).
        val REGIONS = listOf(
            Region("SA", "Saudi Arabia", 307), Region("AE", "United Arab Emirates", 301), Region("QA", "Qatar", 305),
            Region("EG", "Egypt", 233), Region("MA", "Morocco", 200),
            Region("GB", "England", 39), Region("ES", "Spain", 140), Region("DE", "Germany", 78), Region("IT", "Italy", 135),
            Region("FR", "France", 61), Region("NL", "Netherlands", 88), Region("PT", "Portugal", 94), Region("TR", "Turkey", 203),
            Region("BE", "Belgium", 144),
            Region("US", "USA", 253, calendarSeason = true), Region("BR", "Brazil", 71, calendarSeason = true), Region("AR", "Argentina", 128, calendarSeason = true),
        )

        /** A followed team as saved (id, name, detail): sport from its id, crest at the provider's usual address. */
        fun saved(id: String, name: String, detail: String?): TeamChoice {
            val sport = TeamSport.ALL.firstOrNull { id.startsWith(it.prefix) }
            val n = id.substringAfterLast(':').toIntOrNull()
            val crest = if (sport != null && n != null) "https://media.api-sports.io/${sport.path ?: "football"}/teams/$n.png" else null
            return TeamChoice(id, name, detail, crest, sport?.kind ?: SportKind.FOOTBALL)
        }

        fun region(code: String?): Region? = code?.uppercase()?.let { c -> REGIONS.firstOrNull { it.code == c } }

        /**
         * "Popular in your region": teams in today's big games first (the feed already lists the big leagues
         * first), then teams playing today in the viewer's country, then the clubs of its top league.
         */
        fun popular(today: List<Game>, region: Region?, leagueTeams: List<TeamChoice>, sports: Set<SportKind> = setOf(SportKind.FOOTBALL), bigGames: Int = 3, limit: Int = 12): List<TeamChoice> {
            fun choices(g: Game) = listOf(g.home, g.away).map { TeamChoice(it.id, it.name, g.competition.ifBlank { null }, it.crestUrl, g.sport) }
            val games = today.filter { it.sport in sports }
            val big = games.take(bigGames).flatMap(::choices)
            val home = region?.let { r ->
                games.filter { g -> g.competitionId == ApiFootballFeed.ID_PREFIX + r.league || g.competition.startsWith(r.country + " ·", ignoreCase = true) }.flatMap(::choices)
            }.orEmpty()
            return (big + home + leagueTeams).distinctBy { it.id }.take(limit)
        }
    }
}

/** The team as games draw it: initials, a stable tone and the crest. */
fun TeamChoice.asTeam(): Team {
    val n = id.substringAfterLast(':').toIntOrNull() ?: id.hashCode()
    return ApiFootballFeed.team(n, name, crestUrl, id.substringBeforeLast(':', "") + ":").copy(id = id)
}
