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
}
