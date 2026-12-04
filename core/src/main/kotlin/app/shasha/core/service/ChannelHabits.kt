package app.shasha.core.service

/**
 * How a profile watches one channel: the last day it was really watched (days since the epoch), which of
 * the 64 days up to then it was watched on (bit 0 = that day), and the total time.
 */
data class ChannelHabit(val lastDay: Long = 0, val dayBits: Long = 0, val watchedMs: Long = 0)

/**
 * Home's "Most watched channels": only channels the profile keeps coming back to. Zapping past a channel
 * doesn't count; a day counts once a channel has played for [COUNT_AFTER_MS] in one go. A channel joins
 * after [MIN_DAYS] days within [WINDOW_DAYS], and leaves after [FORGET_DAYS] without a visit.
 */
object ChannelHabits {
    const val COUNT_AFTER_MS = 2 * 60_000L
    const val MIN_DAYS = 2
    const val WINDOW_DAYS = 30
    const val FORGET_DAYS = 21
    /** Fewer channels than this and the row stays hidden: a row of one or two looks like a mistake. */
    const val MIN_ROW = 3

    /** Records a counted watch on [day]. */
    fun mark(h: ChannelHabit, day: Long): ChannelHabit {
        if (h.dayBits == 0L) return h.copy(lastDay = day, dayBits = 1)
        val shift = day - h.lastDay
        return when {
            shift == 0L -> h
            shift < 0 -> if (-shift < 64) h.copy(dayBits = h.dayBits or (1L shl (-shift).toInt())) else h // the clock went back
            shift >= 64 -> h.copy(lastDay = day, dayBits = 1)
            else -> h.copy(lastDay = day, dayBits = (h.dayBits shl shift.toInt()) or 1)
        }
    }

    /** On how many of the [window] days up to [today] the channel was watched. */
    fun daysIn(h: ChannelHabit, today: Long, window: Int = WINDOW_DAYS): Int {
        if (h.dayBits == 0L) return 0
        val offset = (today - h.lastDay).coerceAtLeast(0)
        if (offset >= window) return 0
        val keep = (window - offset).toInt().coerceAtMost(63)
        return java.lang.Long.bitCount(h.dayBits and ((1L shl keep) - 1))
    }

    fun keeps(h: ChannelHabit, today: Long): Boolean = today - h.lastDay <= FORGET_DAYS && daysIn(h, today) >= MIN_DAYS

    /** The channels that earned a place, most days first, then most time. */
    fun <K> row(habits: List<Pair<K, ChannelHabit>>, today: Long): List<K> =
        habits.filter { keeps(it.second, today) }
            .sortedWith(compareByDescending<Pair<K, ChannelHabit>> { daysIn(it.second, today) }.thenByDescending { it.second.watchedMs })
            .map { it.first }
}
