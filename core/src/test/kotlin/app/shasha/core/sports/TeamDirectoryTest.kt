package app.shasha.core.sports

import app.shasha.core.FakeHttp
import app.shasha.core.client.SourceException
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** `teams_search_hilal.json` is a trimmed real answer from the proxy (2026-12-07). */
class TeamDirectoryTest {
    private val dec2026 = 1_796_601_600_000L // 2026-12-07 00:00 UTC

    private fun dir(h: FakeHttp) = TeamDirectory(h.client, "https://proxy.test", mapOf(ApiFootballFeed.APP_HEADER to "tok"), now = { dec2026 })

    @Test
    fun `football search gives game ids, country and crest, names starting with the query first`() = runBlocking {
        val h = FakeHttp(listOf(FakeHttp.route("teams?search=", "sports/teams_search_hilal.json")))
        val teams = dir(h).search("Al Hilal")
        assertEquals("https://proxy.test/teams?search=Al%20Hilal", h.requested.single())
        assertEquals("tok", h.requestHeaders.single()[ApiFootballFeed.APP_HEADER])
        val saudi = teams.first { it.id == "af:2932" }
        assertEquals("Al-Hilal Saudi FC", saudi.name)
        assertEquals("Saudi Arabia", saudi.detail)
        assertEquals("https://media.api-sports.io/football/teams/2932.png", saudi.crestUrl)
        assertEquals(SportKind.FOOTBALL, saudi.sport)
        assertEquals(listOf("Al Hilal Kadougli", "Al Hilal Omdurman"), teams.take(2).map { it.name })
        assertEquals(5, teams.size)
    }

    @Test
    fun `other sports are flat, under their own path, with their own id prefix`() = runBlocking {
        val body = """{"response":[{"id":145,"name":"Los Angeles Lakers","logo":"https://media.example.test/b/145.png","national":false,"country":{"id":5,"name":"USA"}},{"id":9,"name":"USA","national":true,"country":{"name":"USA"}}]}"""
        val h = FakeHttp(listOf(FakeHttp.raw("basketball/teams?search=", body)))
        val teams = dir(h).search("lakers", TeamDirectory.TeamSport.of(ApiSportsGamesFeed.Sport.BASKETBALL))
        assertTrue(h.requested.single().startsWith("https://proxy.test/basketball/teams?search=lakers"))
        assertEquals(listOf("as-basketball:145", "as-basketball:9"), teams.map { it.id })
        assertEquals("USA", teams[0].detail)
        assertEquals("USA · national", teams[1].detail)
        assertNull(teams[1].crestUrl)
    }

    @Test
    fun `short queries ask nothing, a busy proxy is an error the screen can show`() = runBlocking {
        val h = FakeHttp(listOf(FakeHttp.raw("teams", """{"errors":{"proxy":"busy, try again in a minute"},"response":[]}""", code = 429)))
        assertTrue(dir(h).search("al ").isEmpty())
        assertTrue(h.requested.isEmpty())
        val e = assertThrows<SourceException.Http> { runBlocking { dir(h).search("hilal") } }
        assertEquals(429, e.code)
    }

    @Test
    fun `league list asks the season that is on, calendar seasons by year`() = runBlocking {
        val h = FakeHttp(listOf(FakeHttp.route("teams?league=", "sports/teams_search_hilal.json")))
        val saudi = TeamDirectory.region("sa")!!
        dir(h).league(saudi)
        assertEquals("https://proxy.test/teams?league=307&season=2026", h.requested.single())
        assertEquals("2025", TeamDirectory.season(saudi, 1_780_000_000_000L)) // May 2026: the 2025–26 season
        assertEquals("2026", TeamDirectory.season(TeamDirectory.region("US")!!, 1_780_000_000_000L))
        assertNull(TeamDirectory.region("XX"))
    }

    @Test
    fun `a saved team gets its sport and crest back from its id`() {
        val t = TeamDirectory.saved("as-basketball:145", "Los Angeles Lakers", "USA")
        assertEquals(SportKind.BASKETBALL, t.sport)
        assertEquals("https://media.api-sports.io/basketball/teams/145.png", t.crestUrl)
        assertEquals("https://media.api-sports.io/football/teams/2932.png", TeamDirectory.saved("af:2932", "Al-Hilal Saudi FC", null).crestUrl)
        assertNull(TeamDirectory.saved("riverside", "Riverside FC", null).crestUrl)
    }

    private fun game(id: String, sport: SportKind, competition: String, home: String, away: String, competitionId: String? = null) = Game(
        id = id, sport = sport, competition = competition,
        home = Team("$id-h", home, home.take(3), 0), away = Team("$id-a", away, away.take(3), 0),
        status = GameStatus.SCHEDULED, kickoffMs = 0, competitionId = competitionId,
    )

    @Test
    fun `popular - big games first, then the country's games, then its league, no repeats`() {
        val today = listOf(
            game("g1", SportKind.FOOTBALL, "England · Premier League", "Big A", "Big B"),
            game("g2", SportKind.BASKETBALL, "USA · NBA", "Hoops A", "Hoops B"),
            game("g3", SportKind.FOOTBALL, "Spain · La Liga", "Big C", "Big D"),
            game("g4", SportKind.FOOTBALL, "Germany · Bundesliga", "Big E", "Big F"),
            game("g5", SportKind.FOOTBALL, "Saudi Arabia · Pro League", "Home A", "Home B", competitionId = "af:307"),
        )
        val league = listOf(TeamChoice("g5-h", "Home A", "Saudi Arabia", null, SportKind.FOOTBALL), TeamChoice("af:1", "Club One", "Saudi Arabia", null, SportKind.FOOTBALL))
        val popular = TeamDirectory.popular(today, TeamDirectory.region("SA"), league, bigGames = 2)
        assertEquals(listOf("Big A", "Big B", "Big C", "Big D", "Home A", "Home B", "Club One"), popular.map { it.name })
        assertEquals("England · Premier League", popular.first().detail)
        // Basketball counts once picked.
        assertTrue(TeamDirectory.popular(today, null, emptyList(), setOf(SportKind.FOOTBALL, SportKind.BASKETBALL), bigGames = 2).any { it.name == "Hoops A" })
        val many = (1..10).map { game("m$it", SportKind.FOOTBALL, "X · Y", "A$it", "B$it") }
        assertEquals(12, TeamDirectory.popular(many, null, emptyList(), bigGames = 10).size)
    }
}
