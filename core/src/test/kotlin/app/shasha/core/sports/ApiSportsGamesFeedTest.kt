package app.shasha.core.sports

import app.shasha.core.FakeHttp
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.ZoneOffset

/** Fixtures are trimmed real answers from the proxy (2026-12-04). */
class ApiSportsGamesFeedTest {
    private val min = 60_000L
    private val day = 24 * 60 * min
    private var now = 1_796_389_200_000L + 20 * min // 2026-12-04 13:20 UTC

    private fun feed(h: FakeHttp, sport: ApiSportsGamesFeed.Sport = ApiSportsGamesFeed.Sport.BASKETBALL) =
        ApiSportsGamesFeed.viaProxy(h.client, "https://proxy.test/", "tok", sport, RequestBudget(MemoryBudgetStore(), limit = 2000, now = { now }), zone = { ZoneOffset.UTC }, now = { now })

    private fun basketball() = FakeHttp(listOf(FakeHttp.route("basketball/games?date=2026-12-04", "sports/as_basketball_day.json")))

    @Test
    fun `big leagues first, other leagues only while live, called-off games dropped`() = runBlocking {
        val h = basketball()
        val games = feed(h).games(now - day, now + day)
        assertEquals(listOf("as-basketball:519854", "as-basketball:519855", "as-basketball:535210", "as-basketball:518978"), games.map { it.id })
        val nba = games.first()
        assertEquals(SportKind.BASKETBALL, nba.sport)
        assertEquals("USA · NBA", nba.competition)
        assertEquals(GameStatus.FINISHED, nba.status)
        assertEquals("FT", nba.clock)
        assertEquals("Miami Heat", nba.home.name)
        assertEquals(125, nba.homeScore)
        assertTrue(nba.home.crestUrl!!.startsWith("https://media.api-sports.io/basketball/teams/"))
        assertTrue("nba" in nba.broadcasterHints)
        val live = games.first { it.id == "as-basketball:535210" }
        assertEquals(GameStatus.LIVE, live.status)
        assertEquals("Q4", live.clock)
        assertEquals("HT", games.last().clock)
        assertTrue(h.requested.all { it.startsWith("https://proxy.test/basketball/games?date=2026-12-04&timezone=") })
        assertTrue(h.requestHeaders.all { it[ApiFootballFeed.APP_HEADER] == "tok" && it[ApiFootballFeed.KEY_HEADER] == null })
    }

    @Test
    fun `scores given as plain numbers (handball)`() = runBlocking {
        val h = FakeHttp(listOf(FakeHttp.route("handball/games", "sports/as_handball_day.json")))
        val g = feed(h, ApiSportsGamesFeed.Sport.HANDBALL).games(now - day, now + day).first { it.status == GameStatus.LIVE }
        assertEquals(6, g.homeScore)
        assertEquals(9, g.awayScore)
        assertEquals("1H", g.clock)
        assertEquals(SportKind.HANDBALL, g.sport)
    }

    @Test
    fun `the day list is kept five minutes`() = runBlocking {
        val h = basketball()
        val f = feed(h)
        f.games(now - day, now + day); f.games(now - day, now + day)
        assertEquals(1, h.requested.size)
        now += 4 * min
        f.games(now - day, now + day)
        assertEquals(1, h.requested.size)
        now += 2 * min
        f.games(now - day, now + day)
        assertEquals(2, h.requested.size)
    }

    @Test
    fun `an old answer pauses scores`() = runBlocking {
        val h = basketball().apply { responseHeaders = { mapOf(ApiFootballFeed.STALE_HEADER to "1") } }
        val f = feed(h)
        assertNull(f.resumeAtMs)
        f.games(now - day, now + day)
        assertTrue(f.resumeAtMs != null)
    }

    @Test
    fun `combined feed lists every sport, finds a game in any, and pauses with any`() = runBlocking {
        val h = FakeHttp(listOf(
            FakeHttp.route("basketball/games", "sports/as_basketball_day.json"),
            FakeHttp.route("handball/games", "sports/as_handball_day.json"),
        ))
        val all = CombinedSportsFeed(listOf(feed(h), feed(h, ApiSportsGamesFeed.Sport.HANDBALL)))
        val games = all.games(now - day, now + day)
        assertTrue(games.any { it.sport == SportKind.BASKETBALL } && games.any { it.sport == SportKind.HANDBALL })
        assertEquals(6, all.game(games.first { it.sport == SportKind.HANDBALL && it.status == GameStatus.LIVE }.id)?.homeScore)
        assertNull(all.resumeAtMs)
    }

    @Test
    fun `a sport out of requests pauses only that sport`() = runBlocking {
        val h = FakeHttp(listOf(
            FakeHttp.route("basketball/games", "sports/as_basketball_day.json"),
            FakeHttp.raw("handball/games", """{"errors":{"proxy":"daily limit reached"},"response":[]}""", code = 503),
        ))
        val all = CombinedSportsFeed(listOf(feed(h), feed(h, ApiSportsGamesFeed.Sport.HANDBALL)))
        all.games(now - day, now + day)
        assertTrue(all.resumeAtFor(SportKind.HANDBALL) != null)
        assertNull(all.resumeAtFor(SportKind.BASKETBALL))
    }

    @Test
    fun `ice hockey, NHL first, periods as the clock, awarded games dropped`() = runBlocking {
        now = 1_796_502_600_000L // 2026-12-05 20:30 UTC
        val h = FakeHttp(listOf(FakeHttp.route("hockey/games?date=2026-12-05", "sports/as_hockey_day.json")))
        val games = feed(h, ApiSportsGamesFeed.Sport.ICE_HOCKEY).games(now - day, now + day)
        assertEquals(listOf("as-hockey:903", "as-hockey:902", "as-hockey:901"), games.map { it.id }) // ECHL only while live
        val ot = games.first()
        assertEquals(SportKind.ICE_HOCKEY, ot.sport)
        assertEquals("USA · NHL", ot.competition)
        assertEquals(GameStatus.FINISHED, ot.status) // won in overtime
        assertEquals(3, ot.homeScore)
        val live = games.last()
        assertEquals("P2", live.clock)
        assertEquals(1, live.homeScore)
        assertEquals("https://media.example.test/h/11.png", live.home.crestUrl)
        assertTrue(games[1].broadcasterHints.containsAll(listOf("nhl", "hockey")))
    }

    @Test
    fun `rugby games go to their own API and get rugby channels`() = runBlocking {
        val h = FakeHttp(listOf(FakeHttp.raw("rugby/games", """{"response":[{"id":7,"timestamp":1796396400,"status":{"short":"2H"},"country":{"name":"France"},"league":{"id":16,"name":"Top 14"},"teams":{"home":{"id":1,"name":"Sample XV"},"away":{"id":2,"name":"Other XV"}},"scores":{"home":17,"away":12}}]}""")))
        val g = feed(h, ApiSportsGamesFeed.Sport.RUGBY).games(now - day, now + day).single()
        assertTrue(h.requested.single().startsWith("https://proxy.test/rugby/games?"))
        assertEquals("as-rugby:7", g.id)
        assertEquals(SportKind.RUGBY, g.sport)
        assertEquals("France · Top 14", g.competition)
        assertEquals("2H", g.clock)
        assertEquals(17, g.homeScore)
        assertTrue("canal" in g.broadcasterHints && "rugby" in g.broadcasterHints)
    }
}
