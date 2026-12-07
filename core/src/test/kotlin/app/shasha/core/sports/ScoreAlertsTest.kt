package app.shasha.core.sports

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The 05-04 toast: Riverside FC 3 – 1 Northgate United, 71′. */
class ScoreAlertsTest {
    private fun team(id: String) = Team(id, id, id.uppercase(), 0xFFFFFFFF)
    private fun game(hs: Int, aw: Int, events: List<GameEvent> = emptyList(), status: GameStatus = GameStatus.LIVE, league: String = "pl", tags: Set<GameTag> = emptySet()) =
        Game("riv", SportKind.FOOTBALL, league, team("riverside"), team("northgate"), status, 0L,
            minute = 71, homeScore = hs, awayScore = aw, events = events, competitionId = league, tags = tags)

    private val g1 = GameEvent(12, "riverside", "One")
    private val g2 = GameEvent(40, "northgate", "Two")
    private val g3 = GameEvent(55, "riverside", "Three")
    private val g4 = GameEvent(71, "riverside", "Four", penalty = true)
    private val before = game(2, 1, listOf(g1, g2, g3))
    private val after = game(3, 1, listOf(g1, g2, g3, g4))
    private val goals = AlertFollows(teams = mapOf("riverside" to AlertLevel.GOALS))

    @Test
    fun `a new goal for a team with goal alerts`() {
        val a = ScoreAlerts.alerts(before, after, goals)
        assertEquals(1, a.size)
        with(a[0]) {
            assertEquals(ScoreAlertKind.GOAL, kind)
            assertEquals(3 to 1, homeScore to awayScore)
            assertEquals(71, minute)
            assertEquals("riverside", teamId)
            assertEquals("Four", player)
            assertTrue(penalty)
        }
        // The other side's goal alerts too: it is the followed team's game.
        val conceded = ScoreAlerts.alerts(after, game(3, 2, listOf(g1, g2, g3, g4, GameEvent(73, "northgate", "Five"))), goals)
        assertEquals("northgate", conceded.single().teamId)
    }

    @Test
    fun `nothing on first sight, nothing unchanged, nothing for a goal taken back`() {
        assertTrue(ScoreAlerts.alerts(null, after, goals).isEmpty())
        assertTrue(ScoreAlerts.alerts(after, after, goals).isEmpty())
        assertTrue(ScoreAlerts.alerts(after, before, goals).isEmpty())
    }

    @Test
    fun `a feed without events still alerts from the score`() {
        val a = ScoreAlerts.alerts(game(0, 0), game(1, 1), goals)
        assertEquals(listOf("riverside", "northgate"), a.map { it.teamId })
        assertNull(a[0].player)
        assertEquals(71, a[0].minute)
    }

    @Test
    fun `full time for goals and full-time levels, nothing when off`() {
        val ft = after.copy(status = GameStatus.FINISHED)
        assertEquals(listOf(ScoreAlertKind.FULL_TIME), ScoreAlerts.alerts(after, ft, goals).map { it.kind })
        val ftOnly = AlertFollows(teams = mapOf("northgate" to AlertLevel.FULL_TIME))
        assertTrue(ScoreAlerts.alerts(before, after, ftOnly).isEmpty())
        assertEquals(listOf(ScoreAlertKind.FULL_TIME), ScoreAlerts.alerts(after, ft, ftOnly).map { it.kind })
        val off = AlertFollows(teams = mapOf("riverside" to AlertLevel.OFF))
        assertTrue(ScoreAlerts.alerts(before, ft, off).isEmpty())
        // A late goal and the whistle in the same refresh: both.
        assertEquals(listOf(ScoreAlertKind.GOAL, ScoreAlertKind.FULL_TIME), ScoreAlerts.alerts(before, ft, goals).map { it.kind })
    }

    @Test
    fun `the higher of the two teams' levels wins`() {
        val f = AlertFollows(teams = mapOf("riverside" to AlertLevel.OFF, "northgate" to AlertLevel.GOALS))
        assertEquals(AlertLevel.GOALS, ScoreAlerts.level(after, f))
        val f2 = AlertFollows(teams = mapOf("riverside" to AlertLevel.FULL_TIME, "northgate" to AlertLevel.OFF))
        assertEquals(AlertLevel.FULL_TIME, ScoreAlerts.level(after, f2))
        assertEquals(AlertLevel.OFF, ScoreAlerts.level(after, AlertFollows()))
    }

    @Test
    fun `followed competitions with alerts give goal alerts by their mode`() {
        assertEquals(AlertLevel.GOALS, ScoreAlerts.level(after, AlertFollows(competitions = mapOf("pl" to FollowMode.ALL))))
        assertEquals(AlertLevel.OFF, ScoreAlerts.level(after, AlertFollows(competitions = mapOf("pl" to FollowMode.BIG_ONLY))))
        assertEquals(AlertLevel.GOALS, ScoreAlerts.level(after.copy(tags = setOf(GameTag.DERBY)), AlertFollows(competitions = mapOf("pl" to FollowMode.BIG_ONLY))))
        assertEquals(AlertLevel.OFF, ScoreAlerts.level(after, AlertFollows(competitions = mapOf("pl" to FollowMode.MY_TEAMS))))
        val both = AlertFollows(teams = mapOf("riverside" to AlertLevel.FULL_TIME), competitions = mapOf("pl" to FollowMode.MY_TEAMS))
        assertEquals(AlertLevel.FULL_TIME, ScoreAlerts.level(after, both))
    }

    @Test
    fun `takeover goals are the followed team's only`() {
        assertEquals(listOf("riverside"), ScoreAlerts.teamGoals(before, after, setOf("riverside")).map { it.teamId })
        assertTrue(ScoreAlerts.teamGoals(before, after, setOf("northgate")).isEmpty())
        assertTrue(ScoreAlerts.teamGoals(null, after, setOf("riverside")).isEmpty())
        // Full time is not a takeover.
        assertTrue(ScoreAlerts.teamGoals(after, after.copy(status = GameStatus.FINISHED), setOf("riverside")).isEmpty())
    }

    @Test
    fun `the replay starts before the goal and never in the last minute`() {
        val min = 60_000L
        val g = after.copy(kickoffMs = 0L)
        // 34th minute: 34 min after kick-off; second half adds the 15-minute break.
        assertEquals(34 * min - 30_000L, ScoreAlerts.replayWindow(g, 34, 90 * min).first)
        assertEquals(86 * min - 30_000L, ScoreAlerts.replayWindow(g, 71, 120 * min).first)
        assertEquals(3 * min, ScoreAlerts.replayWindow(g, 34, 90 * min).let { it.last - it.first })
        // The feed says 71′ but the clock is only at 80 minutes since kick-off: start a minute ago.
        assertEquals(79 * min, ScoreAlerts.replayWindow(g, 71, 80 * min).first)
    }
}
