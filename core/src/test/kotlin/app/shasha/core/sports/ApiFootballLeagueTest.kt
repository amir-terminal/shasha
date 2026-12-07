package app.shasha.core.sports

import app.shasha.core.FakeHttp
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** The League page's questions through the proxy: La Liga 2025/26 in the board's sample. */
class ApiFootballLeagueTest {
    private var now = 1_796_400_000_000L
    private fun league(h: FakeHttp) = ApiFootballLeague(h.client, "https://proxy.test", emptyMap(), RequestBudget(MemoryBudgetStore(), now = { now }), now = { now })

    @Test
    fun `the table reads ranks, record, form and where each place leads`() = runBlocking {
        val h = FakeHttp(listOf(FakeHttp.route("standings?league=140&season=2025", "sports/af_standings.json")))
        val rows = league(h).table("af:140", 2025).valueOrNull()!!
        assertEquals(listOf(1, 2, 5, 10, 18), rows.map { it.rank })
        val rma = rows[0]
        assertEquals("af:541", rma.team.id)
        assertEquals(listOf(16, 13, 2, 1, 24, 41), listOf(rma.played, rma.won, rma.drawn, rma.lost, rma.goalDiff, rma.points))
        assertEquals("WWDWW", rma.form)
        assertEquals(listOf(TableZone.CHAMPIONS, TableZone.CHAMPIONS, TableZone.EUROPA, null, TableZone.RELEGATION), rows.map { it.zone })
        assertEquals("", rows[4].form)
        // One league table: no group name. Crests only over https.
        assertNull(rma.group)
        assertNull(rows[3].team.crestUrl)
    }

    @Test
    fun `answers are kept, so a second look asks nothing`() = runBlocking {
        val h = FakeHttp(listOf(FakeHttp.route("standings", "sports/af_standings.json"), FakeHttp.route("topscorers", "sports/af_scorers.json")))
        val l = league(h)
        l.table("af:140", 2025); l.table("af:140", 2025)
        l.scorers("af:140", 2025); l.scorers("af:140", 2025)
        assertEquals(2, h.requested.size)
        now += 31 * 60_000L
        l.table("af:140", 2025)
        assertEquals(3, h.requested.size)
    }

    @Test
    fun `rounds, this round, a round's games and scorers`() = runBlocking {
        val h = FakeHttp(listOf(
            FakeHttp.raw("current=true", """{"errors":[],"response":["Regular Season - 17"]}"""),
            FakeHttp.route("fixtures/rounds", "sports/af_rounds.json"),
            FakeHttp.route("round=Regular%20Season%20-%2017", "sports/af_day.json"),
            FakeHttp.route("topscorers", "sports/af_scorers.json"),
        ))
        val l = league(h)
        assertEquals("Regular Season - 17", l.currentRound("af:140", 2025).valueOrNull())
        assertEquals(3, l.rounds("af:140", 2025).valueOrNull()!!.size)
        val games = l.roundGames("af:140", 2025, "Regular Season - 17").valueOrNull()!!
        assertTrue(games.isNotEmpty())
        assertEquals(games.sortedBy { it.kickoffMs }, games)
        // A scorer with no name is left out.
        assertEquals(listOf("M. Reyes" to 9, "A. Ferrer" to 8), l.scorers("af:140", 2025).valueOrNull()!!.map { it.name to it.goals })
    }

    @Test
    fun `a season the plan doesn't have says so, and isn't asked again today`() = runBlocking {
        val refusal = """{"errors":{"proxy":"provider unavailable","detail":"Free plans do not have access to this season, try from 2022 to 2024."},"response":[]}"""
        val h = FakeHttp(listOf(FakeHttp.raw("standings", refusal, 502)))
        val l = league(h)
        assertEquals(LeagueAnswer.NotInPlan(2022, 2024), l.table("af:140", 2025))
        now += 60 * 60_000L
        assertEquals(LeagueAnswer.NotInPlan(2022, 2024), l.table("af:140", 2025))
        assertEquals(1, h.requested.size)
        // Anything else that fails is just unavailable, and asked again next time.
        val busy = FakeHttp(listOf(FakeHttp.raw("standings", """{"errors":{"proxy":"busy, try again in a minute"},"response":[]}""", 429)))
        val b = league(busy)
        assertEquals(LeagueAnswer.Unavailable, b.table("af:140", 2025))
        b.table("af:140", 2025)
        assertEquals(2, busy.requested.size)
    }

    @Test
    fun `seasons by start year, calendar-year leagues by year`() {
        assertEquals(2025, Seasons.current("af:140", LocalDate.of(2026, 3, 1)))
        assertEquals(2026, Seasons.current("af:140", LocalDate.of(2026, 8, 1)))
        assertEquals(2026, Seasons.current("af:253", LocalDate.of(2026, 3, 1)))
        assertEquals(2024, Seasons.current("af:140", LocalDate.of(2026, 3, 1), known = 2024))
        assertEquals("2025/26", Seasons.label("af:140", 2025))
        assertEquals("2099/00", Seasons.label("af:140", 2099))
        assertEquals("2026", Seasons.label("af:253", 2026))
    }

    @Test
    fun `sample league has a full table, a live matchday and distinct teams per game`() = runBlocking {
        val f = FakeLeagueFeed(now = { 1_800_000_000_000L })
        val table = f.table("af:140", 2026).value
        assertEquals(20, table.size)
        assertEquals((1..20).toList(), table.map { it.rank })
        assertEquals(20, table.map { it.team.id }.toSet().size)
        val round = f.currentRound("af:140", 2026).value!!
        val games = (f.roundGames("af:140", 2026, round) as LeagueAnswer.Ok).value
        assertEquals(true, games.any { it.status == GameStatus.LIVE })
        assertEquals(true, games.all { it.home.id != it.away.id })
    }
}
