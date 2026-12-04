package app.shasha.core.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ChannelHabitsTest {
    private val d = 20_000L

    private fun watchedOn(vararg days: Long, ms: Long = 0) = days.fold(ChannelHabit()) { h, day -> ChannelHabits.mark(h, day) }.copy(watchedMs = ms)

    @Test
    fun `one day is not a habit, two days within a month are`() {
        assertFalse(ChannelHabits.keeps(watchedOn(d), d))
        assertFalse(ChannelHabits.keeps(watchedOn(d, d), d), "twice the same day counts once")
        assertTrue(ChannelHabits.keeps(watchedOn(d - 10, d), d))
    }

    @Test
    fun `days older than the window drop out`() {
        val h = watchedOn(d - 40, d)
        assertEquals(1, ChannelHabits.daysIn(h, d))
        assertFalse(ChannelHabits.keeps(h, d))
        assertEquals(2, ChannelHabits.daysIn(watchedOn(d - 29, d), d))
    }

    @Test
    fun `three weeks without a visit and it leaves the row`() {
        val h = watchedOn(d - 3, d)
        assertTrue(ChannelHabits.keeps(h, d + 21))
        assertFalse(ChannelHabits.keeps(h, d + 22))
    }

    @Test
    fun `a long gap starts over and the clock going back still marks the day`() {
        assertEquals(ChannelHabit(d + 100, 1), ChannelHabits.mark(watchedOn(d - 1, d), d + 100))
        val back = ChannelHabits.mark(watchedOn(d), d - 2)
        assertEquals(d, back.lastDay)
        assertEquals(2, ChannelHabits.daysIn(back, d))
    }

    @Test
    fun `row keeps habits only, most days then most time first`() {
        val row = ChannelHabits.row(
            listOf(
                "zapped" to watchedOn(d),
                "weekly" to watchedOn(d - 14, d - 7, d, ms = 1_000),
                "daily" to watchedOn(d - 3, d - 2, d - 1, d, ms = 500),
                "evenings" to watchedOn(d - 9, d - 2, d - 1, ms = 9_000),
                "gone" to watchedOn(d - 60, d - 50),
            ),
            d,
        )
        assertEquals(listOf("daily", "evenings", "weekly"), row)
    }
}
