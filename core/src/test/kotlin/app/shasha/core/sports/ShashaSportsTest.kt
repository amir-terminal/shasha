package app.shasha.core.sports

import app.shasha.core.FakeHttp
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.time.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private fun <T : Any> assertNotNull(v: T?): T {
    org.junit.jupiter.api.Assertions.assertNotNull(v)
    return v!!
}

/** The fixtures are the proxy's own answers to trimmed real ESPN data (server/sports-proxy/test/fixtures). */
class ShashaSportsTest {
    private val ny = ZoneId.of("America/New_York")
    private val now = java.time.Instant.parse("2026-12-08T17:00:00Z").toEpochMilli()

    private fun http() = FakeHttp(listOf(
        FakeHttp.route("v2/day?", "sports/v2_day.json"),
        FakeHttp.route("v2/game?", "sports/v2_game.json"),
        FakeHttp.route("v2/table?", "sports/v2_table.json"),
        FakeHttp.route("v2/scorers?", "sports/v2_scorers.json"),
        FakeHttp.route("v2/rounds?", "sports/v2_rounds.json"),
        FakeHttp.route("v2/team?", "sports/v2_team.json"),
        FakeHttp.route("v2/teams?", "sports/v2_teams.json"),
        FakeHttp.route("v2/names?", "sports/v2_names.json"),
    ))

    private fun feed(h: FakeHttp, t: () -> Long = { now }) =
        ShashaSports(h.client, "https://proxy.test", mapOf(ShashaSports.APP_HEADER to "tok"), { ny }, t)

    @Test
    fun `a day's games with teams, colours, crests, scores, events and hints`() = runBlocking {
        val h = http()
        val games = feed(h).day(LocalDate.of(2026, 12, 8), ny, SportKind.entries.toSet())
        assertTrue(games.any { it.sport == SportKind.FOOTBALL } && games.any { it.sport == SportKind.BASKETBALL })
        val g = games.first { it.id == "soccer/uefa.champions:401915290" }
        assertEquals("Champions League", g.competition)
        assertEquals("soccer/uefa.champions", g.competitionId)
        assertEquals(GameStatus.FINISHED, g.status)
        assertEquals("FT", g.clock)
        assertEquals(3, g.homeScore)
        assertEquals(2, g.awayScore)
        assertEquals("soccer:510", g.home.id)
        assertEquals("VFK", g.home.short)
        assertTrue(g.home.crestUrl!!.startsWith("https://"))
        assertEquals(5, g.events.count { it.kind == EventKind.GOAL })
        assertTrue("bein sports" in g.broadcasterHints, "the competition's broadcasters")
        assertTrue("paramount" in g.broadcasterHints, "and the ones ESPN lists")
        assertTrue(g.away.names.contains("Feyenoord"), "other names kept for the guide")
        assertEquals("tok", h.requestHeaders.first()[ShashaSports.APP_HEADER])
        assertTrue(h.requested.first().contains("tz=America%2FNew_York"))
    }

    @Test
    fun `a quiet day is asked once, then kept`() = runBlocking {
        val h = http()
        var t = now
        val f = feed(h) { t }
        f.day(LocalDate.of(2026, 12, 8), ny, setOf(SportKind.FOOTBALL))
        f.games(now - 60_000, now + 60_000)
        assertEquals(1, h.requested.count { "v2/day?" in it })
        t += 11 * 60_000
        f.day(LocalDate.of(2026, 12, 8), ny, setOf(SportKind.FOOTBALL))
        assertEquals(2, h.requested.count { "v2/day?" in it })
    }

    @Test
    fun `when the proxy can't be reached the last day stays`() = runBlocking {
        var t = now
        var up = true
        val h = FakeHttp(listOf(Pair({ url: String -> up && "v2/day?" in url }, 200 to app.shasha.core.Fixtures.text("sports/v2_day.json"))))
        val f = ShashaSports(h.client, "https://proxy.test", emptyMap(), { ny }, { t })
        val first = f.day(LocalDate.of(2026, 12, 8), ny, SportKind.entries.toSet())
        up = false
        t += 60 * 60_000
        assertEquals(first, f.day(LocalDate.of(2026, 12, 8), ny, SportKind.entries.toSet()))
        assertEquals(2, h.requested.count { "v2/day?" in it }, "asked again, then fell back")
    }

    @Test
    fun `one game has stats and line-ups`() = runBlocking {
        val g = assertNotNull(feed(http()).game("soccer/uefa.champions:401915290"))
        val possession = g.stats.first { it.kind == StatKind.POSSESSION }
        assertTrue(possession.home + possession.away in 99..101)
        assertEquals(2, g.lineups.size)
        assertEquals("4-3-3", g.lineups[0].formation)
        assertEquals("G", g.lineups[0].starters[0].position)
        assertTrue(g.events.any { it.kind == EventKind.SUBSTITUTION })
    }

    @Test
    fun `table, scorers, rounds and a team's games`() = runBlocking {
        val f = feed(http())
        val rows = assertNotNull(f.table("soccer/eng.1", 2026).valueOrNull())
        assertEquals(1, rows[0].rank)
        assertEquals("Arsenal", rows[0].team.name)
        assertEquals(TableZone.CHAMPIONS, rows[0].zone)
        assertEquals(rows[0].played, rows[0].won + rows[0].drawn + rows[0].lost)
        val scorers = assertNotNull(f.scorers("soccer/eng.1", 2026).valueOrNull())
        assertEquals("Erling Haaland", scorers[0].name)
        val rounds = assertNotNull(f.rounds("soccer/eng.1", 2026).valueOrNull())
        assertTrue(rounds.all { FollowCatalog.roundDates(it) != null })
        assertNotNull(f.currentRound("soccer/eng.1", 2026).valueOrNull())
        val team = assertNotNull(f.teamGames("soccer:359", 2026).valueOrNull())
        assertTrue(team.all { it.home.id == "soccer:359" || it.away.id == "soccer:359" })
    }

    @Test
    fun `team search and the conversion of old follows`() = runBlocking {
        val found = feed(http()).searchTeams("hilal")
        assertEquals("soccer:929", found[0].id)
        assertEquals("Saudi Pro League", found[0].detail)
        assertEquals(SportKind.FOOTBALL, found[0].sport)
        assertEquals("soccer:929", TeamDirectory.match("Al-Hilal", found)?.id)
        assertEquals("soccer:929", TeamDirectory.match("Al Hilal", found)?.id)
        assertEquals("soccer:929", TeamDirectory.match("Al-Hilal Saudi FC", found)?.id, "API-Sports' longer name")
        assertEquals("soccer:18832", TeamDirectory.match("Al Hilal Omdurman", found)?.id)
        assertNull(TeamDirectory.match("Riverside", found), "nothing alike: ask again")
        val twins = listOf(TeamChoice("soccer:1", "Union FC", null, null, SportKind.FOOTBALL), TeamChoice("soccer:2", "Union SC", null, null, SportKind.FOOTBALL))
        assertNull(TeamDirectory.match("Union", twins), "a tie: ask again")
        assertNull(TeamDirectory.match("", found))
    }

    @Test
    fun `postponed and cancelled games are left out, colours stay readable`() {
        val base = GameJson(
            id = "soccer/eng.1:1", sport = "football", league = LeagueJson("soccer/eng.1", "Premier League"), status = "postponed", start = now,
            home = TeamJson("soccer:1", "Northgate", color = "#000000"), away = TeamJson("soccer:2", "Southfield", color = "#000000"),
        )
        assertNull(ShashaSports.toGame(base))
        assertNull(ShashaSports.toGame(base.copy(status = "cancelled")))
        val g = assertNotNull(ShashaSports.toGame(base.copy(status = "scheduled")))
        assertTrue(g.home.color != 0xFF000000, "black is replaced by a tone")
        assertTrue(g.home.color != g.away.color, "the two sides differ")
        assertNull(ShashaSports.toGame(base.copy(sport = "cricket")))
    }

    @Test
    fun `team names in other languages, and an Arabic guide finds the game with them`() = runBlocking {
        val names = feed(http()).otherNames(listOf("Al Hilal", "Al Nassr", "Nowhere Town"))
        assertEquals(listOf("نادي الهلال", "الهلال", "אל-הילאל", "Al-Hilal SFC"), names["Al Hilal"])
        assertEquals(emptyList<String>(), names["Nowhere Town"])
        val hilal = Team("soccer:929", "Al Hilal", "HIL", 0)
        val nassr = Team("soccer:817", "Al Nassr", "NSR", 0)
        val k = 1_800_000_000_000L
        val g = Game("x", SportKind.FOOTBALL, "SPL", hilal, nassr, GameStatus.SCHEDULED, k)
        val guide = listOf(ChannelForGame("ssc", "SSC 1", null, listOf(GuideSlot("الهلال × النصر - دوري روشن", k - 10 * 60_000, k + 110 * 60_000))))
        assertTrue(GameChannelRanker.rank(g, guide).isEmpty(), "English names alone don't find it")
        val g2 = g.copy(home = hilal.copy(names = names.getValue("Al Hilal")), away = nassr.copy(names = names.getValue("Al Nassr")))
        assertEquals(listOf("ssc" to ChannelConfidence.IN_GUIDE), GameChannelRanker.rank(g2, guide).map { it.key to it.confidence })
    }

    @Test
    fun `F1 sessions and golf tournaments come as field events, ranked, with one id per driver or golfer`() = runBlocking {
        val h = FakeHttp(listOf(FakeHttp.route("v2/day?", "sports/v2_day_fields.json")))
        val utc = ZoneId.of("UTC")
        val feed = ShashaSports(h.client, "https://proxy.test", emptyMap(), { utc }, { now })
        val day = java.time.Instant.parse("2026-12-06T00:00:00Z").toEpochMilli()
        val fields = feed.fields(day, day + 24 * 3_600_000L)
        val race = fields.single { it.session == FieldSession.RACE }
        assertEquals(SportKind.MOTORSPORT, race.sport)
        assertEquals("racing/f1", race.competitionId)
        assertEquals(GameStatus.FINISHED, race.status)
        assertEquals("Max Verstappen", race.entries.first().name)
        assertEquals("1", race.place(race.entries.first()))
        assertEquals(listOf(race.entries.first()), race.followed(setOf(race.entries.first().id)))
        assertEquals(SportKind.MOTORSPORT, FollowCatalog.sportOfId(race.entries.first().id))
        // The LPGA final round was in November: not on this day.
        assertTrue(fields.none { it.sport == SportKind.GOLF })
        assertTrue(feed.games(day, day + 24 * 3_600_000L).isEmpty(), "fields are not games")
    }

    @Test
    fun `a golf tournament spans its days and shows ties`() = runBlocking {
        val h = FakeHttp(listOf(FakeHttp.route("v2/day?", "sports/v2_day_fields.json")))
        val utc = ZoneId.of("UTC")
        val feed = ShashaSports(h.client, "https://proxy.test", emptyMap(), { utc }, { now })
        val sat = java.time.Instant.parse("2026-11-21T00:00:00Z").toEpochMilli()
        val golf = feed.fields(sat, sat + 24 * 3_600_000L).single()
        assertEquals(SportKind.GOLF, golf.sport)
        assertEquals(4, golf.round)
        assertEquals("-24", golf.entries.first().score)
        assertEquals("T4", golf.place(golf.entries[3]))
        assertEquals(SportKind.GOLF, FollowCatalog.sportOfId(golf.entries.first().id))
    }

    @Test
    fun `a boxer's profile with his photo and next fight`() = runBlocking {
        val h = FakeHttp(listOf(FakeHttp.route("v2/athlete?", "sports/v2_athlete_boxer.json")))
        val a = assertNotNull(feed(h).athlete("boxing/pro:devin-haney-q64009596"))
        assertEquals("Devin Haney", a.name)
        assertTrue(a.photoUrl!!.startsWith("https://commons.wikimedia.org/"))
        assertEquals("33-0-0", a.record)
        assertEquals(true, a.fight?.next)
        assertEquals("Liam Paro", a.fight?.opponent)
    }

    @Test
    fun `a fighter's profile with the photo, clubs have none`() = runBlocking {
        val h = FakeHttp(listOf(FakeHttp.route("v2/athlete?", "sports/v2_athlete.json")))
        val feed = feed(h)
        val a = assertNotNull(feed.athlete("mma/ufc:2504169"))
        assertEquals("Charles Oliveira", a.name)
        assertTrue(a.photoUrl!!.startsWith("https://"))
        assertEquals("37-11-0", a.record)
        assertEquals(22, a.subWins)
        assertEquals("W", a.fight?.result)
        assertEquals("mma/ufc:4738092", a.fight?.opponentId)
        assertEquals(listOf("UFC Welterweight Title"), a.belts)
        assertEquals(null, feed.athlete("soccer:86"))
        assertEquals(1, h.requested.size, "a club isn't asked")
    }
}

