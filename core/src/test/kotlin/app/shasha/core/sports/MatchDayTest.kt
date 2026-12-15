package app.shasha.core.sports

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The board's evening: Riverside–Northgate on screen at 67′, Valley Rovers scoring in Eastport's game. */
class MatchDayTest {
    private val min = 60_000L
    private val now = 1_796_500_000_000L

    private fun team(id: String) = Team(id, id, id.uppercase(), 0xFFFFFFFF)
    /** A live game whose clock (from kick-off) reads [minute] now. */
    private fun live(id: String, home: String, away: String, minute: Int, hs: Int, `as`: Int, events: List<GameEvent> = emptyList(), league: String = "pl") =
        Game(id, SportKind.FOOTBALL, league, team(home), team(away), GameStatus.LIVE, now - (if (minute > 45) minute + 15 else minute) * min,
            minute = minute, homeScore = hs, awayScore = `as`, events = events, competitionId = league)

    private val on = MatchDaySettings(autoSwitch = true)
    private val riverside = live("riv", "riverside", "northgate", 67, 2, 1)
    private val eastport = live("east", "eastport", "valley", 67, 1, 0)
    private val goal = GameEvent(67, "valley", "Rovers Nine")

    @Test
    fun `new goals and red cards are moments, old ones aren't`() {
        val after = eastport.copy(awayScore = 1, events = listOf(goal, GameEvent(66, "eastport", "X", EventKind.YELLOW_CARD), GameEvent(67, "eastport", "Y", EventKind.RED_CARD)))
        val m = MatchDayRules.moments(eastport, after)
        assertEquals(listOf(SwitchTrigger.GOAL, SwitchTrigger.RED_CARD), m.map { it.trigger })
        assertEquals("valley", m[0].teamId)
        assertTrue(MatchDayRules.moments(after, after).isEmpty())
        assertTrue(MatchDayRules.moments(null, after).isEmpty()) // first sight
        val pen = after.copy(events = after.events + GameEvent(68, "eastport", "Z", penalty = true))
        assertEquals(listOf(SwitchTrigger.PENALTY), MatchDayRules.moments(after, pen).map { it.trigger })
        // Two goals by one player in the same minute are two.
        assertEquals(2, MatchDayRules.moments(eastport, eastport.copy(events = listOf(goal, goal))).size)
    }

    @Test
    fun `kick-off and the final minutes of a close game`() {
        val before = eastport.copy(status = GameStatus.SCHEDULED, minute = null, events = emptyList())
        assertEquals(listOf(SwitchTrigger.KICK_OFF), MatchDayRules.moments(before, eastport.copy(minute = 1)).map { it.trigger })
        val late = live("east", "eastport", "valley", 84, 1, 1)
        assertEquals(listOf(SwitchTrigger.CLOSE_FINISH), MatchDayRules.moments(late, late.copy(minute = 85)).map { it.trigger })
        assertTrue(MatchDayRules.moments(late.copy(minute = 85), late.copy(minute = 86)).isEmpty()) // once
        assertFalse(MatchDayRules.closeFinish(late.copy(minute = 88, homeScore = 3)))
    }

    @Test
    fun `a fresh goal in a followed game switches`() {
        val m = MatchMoment("east", SwitchTrigger.GOAL, 67, "valley")
        val games = mapOf("riv" to riverside, "east" to eastport)
        assertEquals(MomentOutcome.SWITCH, MatchDayRules.decide(listOf(m), games, listOf("riv", "east"), "riv", on, now, null).single().second)
    }

    @Test
    fun `reasons not to switch`() {
        val m = MatchMoment("east", SwitchTrigger.GOAL, 67)
        val games = mapOf("riv" to riverside, "east" to eastport)
        fun outcome(watching: String? = "riv", s: MatchDaySettings = on, last: Long? = null, g: Map<String, Game> = games, mm: MatchMoment = m) =
            MatchDayRules.decide(listOf(mm), g, listOf("riv", "east"), watching, s, now, last).single().second
        assertEquals(MomentOutcome.WATCHING, outcome(watching = "east"))
        assertEquals(MomentOutcome.ALERT, outcome(s = MatchDaySettings(autoSwitch = false)))
        assertEquals(MomentOutcome.ALERT, outcome(mm = m.copy(trigger = SwitchTrigger.KICK_OFF)))
        assertEquals(MomentOutcome.NOT_WATCHING, outcome(watching = null))
        assertEquals(MomentOutcome.STAY_CLOSE_FINISH, outcome(g = games + ("riv" to live("riv", "riverside", "northgate", 87, 2, 1))))
        assertEquals(MomentOutcome.TOO_SOON, outcome(last = now - 60_000))
        assertEquals(MomentOutcome.SWITCH, outcome(last = now - 100_000))
        // The free plan's scores are 15 minutes behind: a goal at 52′ seen at 67′ can't be watched any more.
        assertEquals(MomentOutcome.TOO_LATE, outcome(mm = m.copy(minute = 52)))
    }

    @Test
    fun `one switch per update, the higher-priority game wins`() {
        val other = live("third", "lake", "oldtown", 67, 0, 0)
        val games = mapOf("riv" to riverside, "east" to eastport, "third" to other)
        val out = MatchDayRules.decide(listOf(MatchMoment("third", SwitchTrigger.GOAL, 67), MatchMoment("east", SwitchTrigger.GOAL, 67)), games, listOf("riv", "east", "third"), "riv", on, now, null)
        assertEquals(listOf("east" to MomentOutcome.SWITCH, "third" to MomentOutcome.TOO_SOON), out.map { it.first.gameId to it.second })
    }

    @Test
    fun `the clock from kick-off stops through half-time`() {
        assertEquals(30, MatchDayRules.estimatedMinute(riverside.copy(kickoffMs = now - 30 * min), now))
        assertEquals(45, MatchDayRules.estimatedMinute(riverside.copy(kickoffMs = now - 55 * min), now))
        assertEquals(67, MatchDayRules.estimatedMinute(riverside, now))
    }

    @Test
    fun `priority is your order, then importance, then kick-off, finished games out`() {
        val f = Follows(teams = setOf("riverside"), competitions = mapOf("pl" to FollowMode.ALL))
        val later = eastport.copy(id = "later", status = GameStatus.SCHEDULED, kickoffMs = now + 60 * min)
        val done = eastport.copy(id = "done", status = GameStatus.FINISHED)
        val notFollowed = eastport.copy(id = "nf", competitionId = "zz")
        val all = listOf(later, eastport, riverside, done, notFollowed)
        assertEquals(listOf("riv", "east", "later"), MatchDayRules.priority(all, f, emptyList(), now).map { it.id })
        assertEquals(listOf("later", "riv", "east"), MatchDayRules.priority(all, f, listOf("later"), now).map { it.id })
    }
}
