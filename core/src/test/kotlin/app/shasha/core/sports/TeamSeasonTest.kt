package app.shasha.core.sports

import app.shasha.core.FakeHttp
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The Team page's sums: the board's Real Madrid, W W D W W and unbeaten. */
class TeamSeasonTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L
    private fun t(id: String) = Team(id, id.uppercase(), id.uppercase(), 0xFFFFFFFF)
    private fun g(id: String, home: String, away: String, daysFromNow: Double, hs: Int? = null, aw: Int? = null,
                  status: GameStatus = if (hs == null) GameStatus.SCHEDULED else GameStatus.FINISHED, league: String = "af:140", round: String? = "Regular Season - 1", venue: String? = null) =
        Game(id, SportKind.FOOTBALL, league, t(home), t(away), status, now + (daysFromNow * day).toLong(), homeScore = hs, awayScore = aw,
            competitionId = league, round = round, venue = venue)

    private val games = listOf(
        g("r1", "rma", "osa", -15.0, 3, 1, venue = "Bernabéu"),
        g("r2", "liv", "rma", -11.0, 1, 1, league = "af:2", round = "League Stage - 5"),
        g("r3", "gir", "rma", -7.0, 0, 2),
        g("r4", "rma", "vil", -4.0, 2, 1, venue = "Bernabéu"),
        g("r5", "psg", "rma", -2.0, 2, 2, league = "af:2", round = "League Stage - 6"),
        g("old", "rma", "sev", -30.0, 0, 1, venue = "Bernabéu"),
        g("n1", "rma", "bar", 0.01, venue = "Bernabéu"),
        g("n2", "rma", "juv", 3.0, league = "af:2", round = "League Stage - 7"),
        g("n3", "sev", "rma", 7.0),
        g("n4", "rma", "bet", 10.0, league = "af:143", round = "Round of 32"),
        g("n5", "rma", "val", 14.0),
        g("n6", "rma", "cel", 21.0),
        g("other", "bar", "atm", 1.0),
    )

    @Test
    fun `next, coming up and results newest first from the team's side`() {
        val s = TeamSeason.summarize("rma", games, now)
        assertEquals("n1", s.next?.id)
        assertEquals(listOf("n2", "n3", "n4", "n5"), s.comingUp.map { it.id })
        assertEquals(listOf("r5", "r4", "r3", "r2", "r1"), s.results.map { it.game.id })
        val atGirona = s.results[2]
        assertEquals(false, atGirona.home)
        assertEquals("gir", atGirona.opponent.id)
        assertEquals(2 to 0, atGirona.goalsFor to atGirona.goalsAgainst)
        assertEquals(Outcome.WIN, atGirona.outcome)
    }

    @Test
    fun `form oldest first, an unbeaten run, goals over every game played, the regular-season league and home ground`() {
        val s = TeamSeason.summarize("rma", games, now)
        assertEquals(listOf(Outcome.WIN, Outcome.DRAW, Outcome.WIN, Outcome.WIN, Outcome.DRAW), s.form)
        assertEquals(StreakKind.UNBEATEN to 5, s.streak to s.streakLength)
        assertEquals(Triple(10, 6, 6), Triple(s.goalsFor, s.goalsAgainst, s.played))
        assertEquals("af:140", s.mainLeague)
        assertEquals("Bernabéu", s.venue)
    }

    @Test
    fun `a live game is next, a late kick-off still counts, and streaks`() {
        val live = g("live", "rma", "bar", -0.05, 1, 0, status = GameStatus.LIVE)
        assertEquals("live", TeamSeason.summarize("rma", games + live, now).next?.id)
        val late = g("late", "rma", "x", -0.04)
        assertEquals("late", TeamSeason.summarize("rma", listOf(late), now).next?.id)
        assertNull(TeamSeason.summarize("rma", listOf(g("gone", "rma", "x", -1.0)), now).next)
        assertEquals(StreakKind.WINS to 3, TeamSeason.streak(listOf(Outcome.WIN, Outcome.WIN, Outcome.WIN, Outcome.LOSS)))
        assertEquals(StreakKind.LOSSES to 2, TeamSeason.streak(listOf(Outcome.LOSS, Outcome.LOSS, Outcome.WIN)))
        assertEquals(StreakKind.WINLESS to 4, TeamSeason.streak(listOf(Outcome.DRAW, Outcome.LOSS, Outcome.DRAW, Outcome.DRAW, Outcome.WIN)))
        assertEquals(StreakKind.NONE to 0, TeamSeason.streak(listOf(Outcome.WIN, Outcome.LOSS)))
    }

    @Test
    fun `a team season is one question and kept, and the free plan refusal says which seasons it has`() = runBlocking {
        var t = now
        val h = FakeHttp(listOf(FakeHttp.route("fixtures?team=541&season=2025", "sports/af_day.json")))
        val l = ApiFootballLeague(h.client, "https://proxy.test", emptyMap(), RequestBudget(MemoryBudgetStore(), now = { t }), now = { t })
        val got = l.teamGames("af:541", 2025).valueOrNull()!!
        l.teamGames("af:541", 2025)
        assertEquals(got.sortedBy { it.kickoffMs }, got)
        assertEquals(1, h.requested.size)
        val refused = FakeHttp(listOf(FakeHttp.raw("team=541", """{"errors":{"plan":"Free plans do not have access to this season, try from 2022 to 2024."},"response":[]}""")))
        val l2 = ApiFootballLeague(refused.client, "https://proxy.test", emptyMap(), RequestBudget(MemoryBudgetStore(), now = { t }), now = { t })
        assertEquals(LeagueAnswer.NotInPlan(2022, 2024), l2.teamGames("af:541", 2026))
        assertEquals(LeagueAnswer.Unavailable, l2.teamGames("as-basketball:12", 2026))
    }
}
