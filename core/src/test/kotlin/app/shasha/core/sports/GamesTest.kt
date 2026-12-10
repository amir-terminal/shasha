package app.shasha.core.sports

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals

class GamesTest {
    private val now = 1_000_000L
    private val min = 60_000L
    private val day = GamesDay(
        "The Games", 9, "Qatar", 31, MedalCount(1, 1, 2),
        listOf(
            GamesEvent("Athletics", "Men's high jump final", now + 100 * min, yours = true, final = true),
            GamesEvent("Handball", "Quarter-final", now + 180 * min, yours = true),
            GamesEvent("Swimming", "100 m free final", now + 255 * min, final = true),
            GamesEvent("Football", "Men's semi-final", now - 60 * min, live = true),
            GamesEvent("Shooting", "Skeet qualification", now - 300 * min, finished = true, yours = true),
            GamesEvent("Rowing", "Heats", now + 30 * min),
            GamesEvent("Judo", "Bronze bout", now + 400 * min, final = true),
        ),
    )

    @Test
    fun `the country's next events, soonest first, finished and live left out`() {
        assertEquals(listOf("Men's high jump final", "Quarter-final"), GamesPlan.yoursNext(day, now).map { it.detail })
    }

    @Test
    fun `the schedule lists yours and finals by time and closes with what is live`() {
        assertEquals(listOf("Men's high jump final", "Quarter-final", "100 m free final", "Men's semi-final"), GamesPlan.schedule(day, now).map { it.detail })
    }

    @Test
    fun `with nothing live the schedule is all ahead`() {
        val quiet = day.copy(events = day.events.filter { !it.live })
        assertEquals(4, GamesPlan.schedule(quiet, now).size)
        assertEquals("Bronze bout", GamesPlan.schedule(quiet, now).last().detail)
    }

    @Test
    fun `live count and the final to watch prefer the country`() {
        assertEquals(1, GamesPlan.liveCount(day))
        assertEquals("Men's high jump final", GamesPlan.nextFinal(day, now)?.detail)
        assertEquals(4, day.medals.total)
    }
}
