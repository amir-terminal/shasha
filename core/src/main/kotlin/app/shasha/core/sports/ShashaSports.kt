package app.shasha.core.sports

import app.shasha.core.client.getAndRead
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/**
 * Scores, fixtures, tables and teams from the Shasha sports proxy, which reads ESPN's public site API and answers
 * in its own small format (v2, described in `server/sports-proxy/src/espn.js`). The app knows nothing of ESPN:
 * when ESPN changes, the proxy is fixed and redeployed.
 *
 * Ids: games "soccer/eng.1:401879212", competitions "soccer/eng.1", teams "soccer:359" (football clubs, any
 * competition) or "basketball/nba:13".
 *
 * Answers are kept in memory: a day with a game on or about to start for [ttl].liveMs, otherwise [ttl].dayMs; one
 * game while on for liveMs, finished for good; tables, rounds and scorers for slowMs. The proxy caches too, so this
 * only saves the TV's own requests.
 */
class ShashaSports(
    private val http: OkHttpClient,
    private val base: String,
    private val headers: Map<String, String>,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val now: () -> Long = System::currentTimeMillis,
    private val ttl: Ttl = Ttl(),
) : SportsFeed, LeagueFeed {
    data class Ttl(val dayMs: Long = 10 * 60_000L, val liveMs: Long = 30_000L, val slowMs: Long = 30 * 60_000L)

    private class Timed<T>(val value: T, val atMs: Long, val ttlMs: Long)

    private class Day(val games: List<Game>, val fields: List<FieldEvent>)

    private val days = ConcurrentHashMap<String, Timed<Day>>()
    private val details = ConcurrentHashMap<String, Timed<Game>>()
    private val slow = ConcurrentHashMap<String, Timed<Any>>()

    // ---- SportsFeed

    /** The local days from [fromMs] to [toMs] (at most four), and live games that started before. */
    override suspend fun games(fromMs: Long, toMs: Long): List<Game> = coroutineScope {
        val z = zone()
        val first = Instant.ofEpochMilli(fromMs).atZone(z).toLocalDate()
        val last = Instant.ofEpochMilli((toMs - 1).coerceAtLeast(fromMs)).atZone(z).toLocalDate()
        val dates = generateSequence(first) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }.take(MAX_DAYS).toList()
        dates.map { d -> async { runCatching { dayList(d, z).games }.getOrDefault(emptyList()) } }
            .flatMap { it.await() }
            .filter { it.kickoffMs in fromMs until toMs || it.status == GameStatus.LIVE }
            .distinctBy { it.id }
            .sortedWith(compareBy<Game> { it.kickoffMs }.thenBy { priority(it) })
    }

    /** The same days as [games]: sessions and tournaments that overlap the span. */
    override suspend fun fields(fromMs: Long, toMs: Long): List<FieldEvent> = coroutineScope {
        val z = zone()
        val first = Instant.ofEpochMilli(fromMs).atZone(z).toLocalDate()
        val last = Instant.ofEpochMilli((toMs - 1).coerceAtLeast(fromMs)).atZone(z).toLocalDate()
        val dates = generateSequence(first) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }.take(MAX_DAYS).toList()
        dates.map { d -> async { runCatching { dayList(d, z).fields }.getOrDefault(emptyList()) } }
            .flatMap { it.await() }
            .filter { it.startMs < toMs && it.untilMs > fromMs }
            .distinctBy { it.id }
            .sortedBy { it.startMs }
    }

    override suspend fun day(date: LocalDate, zone: ZoneId, kinds: Set<SportKind>): List<Game> =
        dayList(date, zone).games.filter { it.sport in kinds }

    /** Kept for the slow time (a day on the proxy): a profile hardly changes. */
    override suspend fun athlete(id: String): Athlete? {
        if (!FollowCatalog.isPerson(id)) return null
        val got = slowly("athlete|$id") { read<AthleteAnswer>("v2/athlete?id=${enc(id)}").athlete ?: error("no athlete") }
        return (got as? LeagueAnswer.Ok)?.value?.let { a ->
            Athlete(a.id, a.name, a.nickname, a.photo, a.country, a.flag, a.age, a.height, a.weight, a.reach, a.stance, a.division, a.gym, a.record, a.ko, a.sub,
                a.fight?.let { f -> AthleteFight(f.next, f.card, f.start, f.opponent, f.opponentId, f.opponentPhoto, f.result, f.method, f.round, f.title) }, a.belts)
        }
    }

    override suspend fun game(id: String): Game? {
        val t = now()
        details[id]?.takeIf { t - it.atMs < it.ttlMs }?.let { return it.value }
        val got = runCatching { read<GameAnswer>("v2/game?id=${enc(id)}").game }.getOrNull()?.let(::toGame)
            ?: return details[id]?.value
        details[id] = Timed(got, t, when (got.status) { GameStatus.FINISHED -> Long.MAX_VALUE / 2; GameStatus.LIVE -> ttl.liveMs; else -> ttl.dayMs })
        return got
    }

    /**
     * Which channels air the local day's games, from the broadcasters' guides (the UTC days it spans). Fails soft:
     * without them the channels are ranked as before.
     */
    private suspend fun airings(date: LocalDate, z: ZoneId): Map<String, List<Airing>> = coroutineScope {
        val (from, to) = dayBounds(date, z)
        val utc = listOf(from, to - 1).map { Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate() }.distinct()
        utc.map { d -> async { runCatching { read<TvAnswer>("v2/tv?date=$d").airings }.getOrDefault(emptyMap()) } }
            .flatMap { it.await().entries }
            .groupBy({ it.key }, { it.value })
            .mapValues { (_, lists) -> lists.flatten().distinctBy { it.name }.map { Airing(it.name, it.id, it.lang) } }
    }

    private suspend fun dayList(date: LocalDate, z: ZoneId): Day {
        val key = "$date|${z.id}"
        val t = now()
        days[key]?.takeIf { t - it.atMs < it.ttlMs }?.let { return it.value }
        val day = try {
            val a = read<DayAnswer>("v2/day?date=$date&tz=${enc(z.id)}")
            val air = airings(date, z)
            Day(a.games.mapNotNull(::toGame).map { g -> air[g.id]?.let { g.copy(airings = it) } ?: g }, a.fields.mapNotNull(::toField))
        } catch (e: Exception) {
            // Offline or the proxy is down: the last list is better than none.
            days[key]?.let { return it.value }
            throw e
        }
        val list = day.games
        val busy = list.any { it.status == GameStatus.LIVE || (it.status == GameStatus.SCHEDULED && Math.abs(it.kickoffMs - t) < 3 * HOUR) } ||
            day.fields.any { it.status == GameStatus.LIVE || (it.status == GameStatus.SCHEDULED && Math.abs(it.startMs - t) < 3 * HOUR) }
        days[key] = Timed(day, t, if (busy) ttl.liveMs else ttl.dayMs)
        if (days.size > MAX_CACHED_DAYS) days.keys.minByOrNull { days[it]?.atMs ?: 0 }?.let(days::remove)
        return day
    }

    // ---- LeagueFeed (ESPN has the current season only: [season] is not asked)

    override suspend fun table(leagueId: String, season: Int): LeagueAnswer<List<TableRow>> =
        slowly("table|$leagueId") { read<TableAnswer>("v2/table?league=${enc(leagueId)}").rows.mapNotNull(::toRow) }

    override suspend fun rounds(leagueId: String, season: Int): LeagueAnswer<List<String>> =
        when (val a = roundsOf(leagueId)) {
            is LeagueAnswer.Ok -> LeagueAnswer.Ok(a.value.rounds.map { it.id })
            else -> LeagueAnswer.Unavailable
        }

    override suspend fun currentRound(leagueId: String, season: Int): LeagueAnswer<String?> =
        when (val a = roundsOf(leagueId)) {
            is LeagueAnswer.Ok -> LeagueAnswer.Ok(a.value.current)
            else -> LeagueAnswer.Unavailable
        }

    private suspend fun roundsOf(leagueId: String) = slowly("rounds|$leagueId") { read<RoundsAnswer>("v2/rounds?league=${enc(leagueId)}") }

    override suspend fun roundGames(leagueId: String, season: Int, round: String): LeagueAnswer<List<Game>> {
        val key = "round|$leagueId|$round"
        val t = now()
        @Suppress("UNCHECKED_CAST")
        (slow[key] as Timed<List<Game>>?)?.takeIf { t - it.atMs < it.ttlMs }?.let { return LeagueAnswer.Ok(it.value) }
        val games = runCatching { read<DayAnswer>("v2/round?league=${enc(leagueId)}&id=${enc(round)}").games.mapNotNull(::toGame) }.getOrNull()
            ?: return LeagueAnswer.Unavailable
        slow[key] = Timed(games, t, if (games.any { it.status == GameStatus.LIVE }) ttl.liveMs else ttl.slowMs)
        return LeagueAnswer.Ok(games)
    }

    override suspend fun scorers(leagueId: String, season: Int): LeagueAnswer<List<Scorer>> =
        slowly("scorers|$leagueId") {
            read<ScorersAnswer>("v2/scorers?league=${enc(leagueId)}").scorers.mapNotNull { s -> s.team?.let { Scorer(s.name, toTeam(it), s.goals) } }
        }

    /** A team's recent results and next games in every competition (ESPN keeps about a season). */
    override suspend fun teamGames(teamId: String, season: Int): LeagueAnswer<List<Game>> {
        val key = "team|$teamId"
        val t = now()
        @Suppress("UNCHECKED_CAST")
        (slow[key] as Timed<List<Game>>?)?.takeIf { t - it.atMs < it.ttlMs }?.let { return LeagueAnswer.Ok(it.value) }
        val games = runCatching { read<DayAnswer>("v2/team?id=${enc(teamId)}").games.mapNotNull(::toGame) }.getOrNull()
            ?: return LeagueAnswer.Unavailable
        val busy = games.any { it.status == GameStatus.LIVE || Math.abs(it.kickoffMs - t) < 3 * HOUR }
        slow[key] = Timed(games, t, if (busy) ttl.liveMs else ttl.slowMs)
        return LeagueAnswer.Ok(games)
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> slowly(key: String, ask: suspend () -> T): LeagueAnswer<T> {
        val t = now()
        (slow[key] as Timed<T>?)?.takeIf { t - it.atMs < it.ttlMs }?.let { return LeagueAnswer.Ok(it.value) }
        val v = runCatching { ask() }.getOrNull() ?: return (slow[key] as Timed<T>?)?.let { LeagueAnswer.Ok(it.value) } ?: LeagueAnswer.Unavailable
        slow[key] = Timed(v, t, ttl.slowMs)
        return LeagueAnswer.Ok(v)
    }

    // ---- Teams (the team picker)

    /**
     * Teams named like [query] (3+ letters) in ESPN's order of relevance, the exact name first, then names with a
     * word starting with it; [kind] keeps one sport.
     */
    suspend fun searchTeams(query: String, kind: SportKind? = null): List<TeamChoice> {
        val q = query.trim()
        if (q.length < 3) return emptyList()
        return read<TeamsAnswer>("v2/teams?q=${enc(q)}").teams
            .map { t -> TeamChoice(t.id, t.name, t.leagueName, t.crest, FollowCatalog.sportOfId(t.id) ?: SportKind.FOOTBALL, t.names) }
            .filter { kind == null || it.sport == kind }
            .sortedBy { t ->
                when {
                    t.name.equals(q, ignoreCase = true) -> 0
                    t.name.split(' ', '-').any { it.startsWith(q, ignoreCase = true) } -> 1
                    else -> 2
                }
            }
            .take(MAX_RESULTS)
    }

    /** A competition's teams ("soccer/ksa.1"). */
    suspend fun leagueTeams(leagueId: String): List<TeamChoice> {
        val name = FollowCatalog.byId(leagueId)?.name
        return read<TeamsAnswer>("v2/teams?league=${enc(leagueId)}").teams
            .map { t -> TeamChoice(t.id, t.name, name, t.crest, FollowCatalog.sportOfId(t.id) ?: SportKind.FOOTBALL, t.names) }
    }

    /**
     * Each team's names in other languages (Wikidata, through the proxy), for guides not written in English: team
     * name → names. Asked [NAMES_PER_CALL] at a time; a team the proxy couldn't look up is missing from the answer
     * (ask again later), a team Wikidata doesn't know maps to an empty list.
     */
    suspend fun otherNames(teams: Collection<String>): Map<String, List<String>> {
        val out = HashMap<String, List<String>>()
        teams.map { it.trim() }.filter { it.length in 3..60 }.distinct().chunked(NAMES_PER_CALL).forEach { chunk ->
            val answer = read<NamesAnswer>("v2/names?" + chunk.joinToString("&") { "q=${enc(it)}" })
            out += answer.teams
        }
        return out
    }

    private suspend inline fun <reified T> read(path: String): T =
        http.getAndRead("$base/$path", headers = headers, secrets = headers.values.filter { it.isNotBlank() }) { res ->
            json.decodeFromString<T>(res.body.string())
        }

    companion object {
        const val APP_HEADER = "x-shasha-app"
        private const val HOUR = 60 * 60_000L
        private const val MAX_DAYS = 4
        /** The proxy's limit per `v2/names` request. */
        const val NAMES_PER_CALL = 10
        private const val MAX_CACHED_DAYS = 12
        private const val MAX_RESULTS = 12
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

        fun viaProxy(http: OkHttpClient, url: String, appToken: String, zone: () -> ZoneId = ZoneId::systemDefault, now: () -> Long = System::currentTimeMillis) =
            ShashaSports(http, url.trimEnd('/'), if (appToken.isBlank()) emptyMap() else mapOf(APP_HEADER to appToken), zone, now)

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

        /** Big competitions first among games at the same time: the follow list's order, then the rest. */
        private fun priority(g: Game): Int = FollowCatalog.ALL.indexOfFirst { it.id == g.competitionId }.let { if (it < 0) 999 else it }

        internal fun sportKind(s: String): SportKind? = when (s) {
            "football" -> SportKind.FOOTBALL
            "basketball" -> SportKind.BASKETBALL
            "ice_hockey" -> SportKind.ICE_HOCKEY
            "baseball" -> SportKind.BASEBALL
            "american_football" -> SportKind.AMERICAN_FOOTBALL
            "rugby" -> SportKind.RUGBY
            "fight" -> SportKind.FIGHT
            "tennis" -> SportKind.TENNIS
            "motorsport" -> SportKind.MOTORSPORT
            "golf" -> SportKind.GOLF
            else -> null
        }

        /** A v2 game as the app's [Game]; postponed and cancelled games are left out, as before. */
        internal fun toGame(g: GameJson): Game? {
            val sport = sportKind(g.sport) ?: return null
            val status = when (g.status) {
                "scheduled" -> GameStatus.SCHEDULED
                "live" -> GameStatus.LIVE
                "finished" -> GameStatus.FINISHED
                else -> return null
            }
            val home = toTeam(g.home)
            val away = Teams.distinct(home, toTeam(g.away))
            val events = g.events.mapNotNull { e ->
                val kind = when (e.kind) {
                    "goal", "penalty_goal", "own_goal" -> EventKind.GOAL
                    "yellow" -> EventKind.YELLOW_CARD
                    "red" -> EventKind.RED_CARD
                    "sub" -> EventKind.SUBSTITUTION
                    else -> null
                } ?: return@mapNotNull null
                GameEvent(e.minute + (e.extra ?: 0), e.team, e.player, kind, penalty = e.kind == "penalty_goal", ownGoal = e.kind == "own_goal")
            }
            val homeSpot = g.table?.home?.let { TableSpot(it.rank, it.points) }
            val awaySpot = g.table?.away?.let { TableSpot(it.rank, it.points) }
            return Game(
                id = g.id,
                sport = sport,
                competition = g.league.name ?: g.league.short ?: "",
                home = home,
                away = away,
                status = status,
                kickoffMs = g.start,
                minute = if (status == GameStatus.LIVE) g.minute else null,
                clock = when (status) {
                    GameStatus.LIVE -> g.clock
                    GameStatus.FINISHED -> "FT"
                    GameStatus.SCHEDULED -> null
                },
                homeScore = g.homeScore,
                awayScore = g.awayScore,
                events = events,
                venue = g.venue,
                broadcasterHints = (Broadcasters.forLeague(g.league.id) + g.broadcasts.map(Broadcasters::key)).filter { it.isNotBlank() }.distinct(),
                lengthMin = g.length ?: 90,
                stats = g.stats.orEmpty().mapNotNull { s ->
                    val kind = when (s.kind) {
                        "possession" -> StatKind.POSSESSION
                        "shots" -> StatKind.SHOTS
                        "on_target" -> StatKind.ON_TARGET
                        "corners" -> StatKind.CORNERS
                        "fouls" -> StatKind.FOULS
                        "yellow_cards" -> StatKind.YELLOW_CARDS
                        else -> null
                    }
                    kind?.let { GameStat(it, s.home, s.away) }
                },
                competitionId = g.league.id,
                lineups = g.lineups.orEmpty().map { l ->
                    Lineup(l.team, l.formation, l.starters.map { LineupPlayer(it.number, it.name, it.position) }, l.bench.map { LineupPlayer(it.number, it.name, it.position) })
                },
                tags = (g.tags.mapNotNull { t -> when (t) { "final" -> GameTag.FINAL; "knockout" -> GameTag.KNOCKOUT; else -> null } } +
                    listOfNotNull(GameTag.DERBY.takeIf { BigGames.rivalry(home.id, away.id) != null })).toSet(),
                rivalry = BigGames.rivalry(home.id, away.id),
                homeSpot = homeSpot,
                awaySpot = awaySpot,
                // "N pts apart" only near the top, where it matters.
                tableGap = BigGames.gap(homeSpot, awaySpot)?.takeIf { BigGames.topClash(homeSpot, awaySpot) },
                homeForm = g.form?.home,
                awayForm = g.form?.away,
                headToHead = g.h2h?.let { HeadToHead(it.home, it.draws, it.away) },
                round = g.round,
                tape = g.tape?.let { t -> Tape(t.home.toTape(), t.away.toTape()) },
            )
        }

        /** A v2 field (an F1 session, a golf tournament) as a [FieldEvent]; unknown sports and statuses are left out. */
        internal fun toField(f: FieldJson): FieldEvent? {
            val sport = sportKind(f.sport) ?: return null
            val status = when (f.status) {
                "scheduled" -> GameStatus.SCHEDULED
                "live" -> GameStatus.LIVE
                "finished" -> GameStatus.FINISHED
                else -> return null
            }
            val session = when (f.session) {
                "practice1" -> FieldSession.PRACTICE_1
                "practice2" -> FieldSession.PRACTICE_2
                "practice3" -> FieldSession.PRACTICE_3
                "sprint_qualifying" -> FieldSession.SPRINT_QUALIFYING
                "sprint" -> FieldSession.SPRINT
                "qualifying" -> FieldSession.QUALIFYING
                "race" -> FieldSession.RACE
                else -> null
            }
            return FieldEvent(
                id = f.id, sport = sport, competition = f.league.name ?: f.league.short ?: "", competitionId = f.league.id,
                name = f.name, session = session, round = f.round, status = status, startMs = f.start, endMs = f.end,
                lengthMin = f.length ?: 120, venue = f.venue,
                broadcasterHints = (Broadcasters.forLeague(f.league.id) + f.broadcasts.map(Broadcasters::key)).filter { it.isNotBlank() }.distinct(),
                entries = f.entries.map { e -> FieldEntry(e.id, e.name, e.short, e.crest, e.pos, e.tied == true, e.score) },
            )
        }

        private fun FighterJson.toTape() = FighterTape(record, height, reach, stance)

        internal fun toTeam(t: TeamJson): Team {
            val color = t.color?.removePrefix("#")?.toLongOrNull(16)?.let { 0xFF000000 or it }
            return Teams.make(t.id, t.name, t.short, color, t.crest, t.names)
        }

        internal fun toRow(r: RowJson): TableRow? {
            val zone = r.note?.lowercase()?.let { n ->
                when {
                    "champions" in n -> TableZone.CHAMPIONS
                    "conference" in n -> TableZone.CONFERENCE
                    "europa" in n -> TableZone.EUROPA
                    "relegation" in n -> TableZone.RELEGATION
                    "promotion" in n || "playoff" in n || "play-off" in n -> TableZone.PROMOTION
                    "round of 16" in n || "knockout" in n || "qualif" in n -> TableZone.OTHER
                    else -> null
                }
            }
            return TableRow(
                rank = r.rank ?: return null, team = toTeam(r.team), played = r.played ?: (r.won ?: 0) + (r.drawn ?: 0) + (r.lost ?: 0),
                won = r.won ?: 0, drawn = r.drawn ?: 0, lost = r.lost ?: 0,
                goalDiff = (r.goalsFor ?: 0) - (r.goalsAgainst ?: 0), points = r.points ?: (r.won ?: 0),
                form = r.form.orEmpty(), zone = zone, group = r.group,
            )
        }
    }
}

/** Initials, colours and crests for teams, whatever the provider gives. */
object Teams {
    private val TONES = listOf(
        0xFF2F6FD6, 0xFFC8423A, 0xFF2E9E5B, 0xFFD6A419, 0xFF6E56CF, 0xFFE07B39, 0xFF1F8A99, 0xFFB03A7A, 0xFF5E7A2E, 0xFF8A5A3C,
    )

    /**
     * A team: [short] the provider's abbreviation or the name's initials; [color] the team's own colour, or a stable
     * tone from its id when there is none or it is too dark or too light to draw a crest in.
     */
    fun make(id: String, name: String, short: String?, color: Long?, crest: String?, names: List<String> = emptyList()): Team {
        val initials = short?.trim()?.takeIf { it.length in 2..4 && it.any(Char::isLetter) }?.uppercase() ?: initials(name)
        val usable = color?.takeIf { usable(it) }
        return Team(
            id, name, initials, usable ?: TONES[Math.floorMod(id.hashCode(), TONES.size)],
            crest?.trim()?.takeIf { it.startsWith("https://") && it.length < 300 },
            names.filter { it.isNotBlank() && !it.equals(name, true) }.distinct(),
        )
    }

    fun initials(name: String): String {
        val words = name.split(' ', '-').filter { w -> w.any(Char::isLetter) }
        return when {
            words.size >= 3 -> words.take(3).joinToString("") { it.take(1) }
            words.size == 2 -> words[0].take(1) + words[1].take(2)
            else -> name.filter(Char::isLetter).take(3)
        }.uppercase()
    }

    /** Not near black or white: a crest tile in that colour would vanish on the dark screen or glare. */
    private fun usable(c: Long): Boolean {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        val light = (r * 299 + g * 587 + b * 114) / 1000
        return light in 40..225
    }

    /** Two crests in the same colour read as one team: the away side moves to another tone. */
    fun distinct(home: Team, away: Team): Team =
        if (away.color != home.color) away
        else away.copy(color = TONES[(Math.floorMod(away.id.hashCode(), TONES.size) + 1).let { i -> if (TONES[i % TONES.size] == home.color) i + 1 else i } % TONES.size])
}

// ---- Shasha sports format v2 (the proxy's answers)

@Serializable internal data class AiringJson(val name: String, val id: String? = null, val lang: String? = null)
@Serializable internal data class TvAnswer(val airings: Map<String, List<AiringJson>> = emptyMap())
@Serializable internal data class DayAnswer(val games: List<GameJson> = emptyList(), val fields: List<FieldJson> = emptyList())
@Serializable internal data class EntryJson(
    val id: String, val name: String, val short: String? = null, val crest: String? = null, val pos: Int? = null, val tied: Boolean? = null, val score: String? = null,
)
@Serializable internal data class FieldJson(
    val id: String, val sport: String, val league: LeagueJson, val name: String, val session: String? = null, val round: Int? = null,
    val status: String, val start: Long, val end: Long? = null, val length: Int? = null, val venue: String? = null,
    val broadcasts: List<String> = emptyList(), val entries: List<EntryJson> = emptyList(),
)
@Serializable internal data class GameAnswer(val game: GameJson? = null)
@Serializable internal data class TableAnswer(val rows: List<RowJson> = emptyList())
@Serializable internal data class ScorersAnswer(val scorers: List<ScorerJson> = emptyList())
@Serializable internal data class RoundsAnswer(val rounds: List<RoundJson> = emptyList(), val current: String? = null)
@Serializable internal data class NamesAnswer(val teams: Map<String, List<String>> = emptyMap())
@Serializable internal data class TeamsAnswer(val teams: List<TeamChoiceJson> = emptyList())

@Serializable internal data class LeagueJson(val id: String, val name: String? = null, val short: String? = null)
@Serializable internal data class TeamJson(
    val id: String, val name: String, val short: String? = null, val names: List<String> = emptyList(), val color: String? = null, val crest: String? = null,
)
@Serializable internal data class EventJson(
    val minute: Int, val extra: Int? = null, val team: String, val player: String = "", val kind: String, val assist: String? = null, val playerOut: String? = null,
)
@Serializable internal data class StatJson(val kind: String, val home: Int, val away: Int)
@Serializable internal data class PlayerJson(val number: Int? = null, val name: String, val position: String? = null)
@Serializable internal data class LineupJson(val team: String, val formation: String? = null, val starters: List<PlayerJson> = emptyList(), val bench: List<PlayerJson> = emptyList())
@Serializable internal data class GameJson(
    val id: String,
    val sport: String,
    val league: LeagueJson,
    val status: String,
    val start: Long,
    val clock: String? = null,
    val minute: Int? = null,
    val home: TeamJson,
    val away: TeamJson,
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    val venue: String? = null,
    val round: String? = null,
    val tags: List<String> = emptyList(),
    val broadcasts: List<String> = emptyList(),
    val length: Int? = null,
    val events: List<EventJson> = emptyList(),
    val stats: List<StatJson>? = null,
    val lineups: List<LineupJson>? = null,
    val tape: TapeJson? = null,
    val form: FormJson? = null,
    val table: TableJson? = null,
    val h2h: H2hJson? = null,
)
@Serializable internal data class FormJson(val home: String? = null, val away: String? = null)
@Serializable internal data class SpotJson(val rank: Int, val points: Int? = null)
@Serializable internal data class TableJson(val home: SpotJson? = null, val away: SpotJson? = null)
@Serializable internal data class H2hJson(val home: Int = 0, val draws: Int = 0, val away: Int = 0)
@Serializable internal data class AthleteJson(
    val id: String, val name: String, val nickname: String? = null, val photo: String? = null, val country: String? = null, val flag: String? = null,
    val age: Int? = null, val height: String? = null, val weight: String? = null, val reach: String? = null, val stance: String? = null,
    val division: String? = null, val gym: String? = null, val record: String? = null, val ko: Int? = null, val sub: Int? = null,
    val fight: FightJson? = null, val belts: List<String> = emptyList(),
)
@Serializable internal data class FightJson(
    val next: Boolean = false, val card: String? = null, val start: Long? = null, val opponent: String? = null, val opponentId: String? = null,
    val opponentPhoto: String? = null, val result: String? = null, val method: String? = null, val round: Int? = null, val title: String? = null,
)
@Serializable internal data class AthleteAnswer(val athlete: AthleteJson? = null)
@Serializable internal data class FighterJson(val record: String? = null, val height: String? = null, val reach: String? = null, val stance: String? = null)
@Serializable internal data class TapeJson(val home: FighterJson = FighterJson(), val away: FighterJson = FighterJson())
@Serializable internal data class RowJson(
    val rank: Int? = null, val team: TeamJson, val group: String? = null, val played: Int? = null, val won: Int? = null, val drawn: Int? = null,
    val lost: Int? = null, val goalsFor: Int? = null, val goalsAgainst: Int? = null, val points: Int? = null, val form: String? = null, val note: String? = null,
)
@Serializable internal data class ScorerJson(val name: String, val team: TeamJson? = null, val goals: Int)
@Serializable internal data class RoundJson(val id: String, val from: String, val to: String)
@Serializable internal data class TeamChoiceJson(
    val id: String, val name: String, val short: String? = null, val names: List<String> = emptyList(), val color: String? = null, val crest: String? = null,
    val league: String? = null, val leagueName: String? = null,
)
