package app.shasha.core.sports

/*
 * 10.4 The Games (a multi-sport festival such as the Olympics): the day's events for the country the viewer follows
 * and its place in the medal table. No provider has them yet (ESPN has no Olympics feed): [NoGamesFeed] is wired and
 * the debug demo uses sample data, so a source can be plugged in without touching the screen.
 */

data class MedalCount(val gold: Int, val silver: Int, val bronze: Int) {
    val total get() = gold + silver + bronze
}

/**
 * One event of the day. [startMs] null with [live] means it is on now; [yours] when the followed country takes
 * part; [final] when medals are decided; [detail] like "Men's high jump final" ([sport] "Athletics").
 */
data class GamesEvent(
    val sport: String,
    val detail: String,
    val startMs: Long,
    val live: Boolean = false,
    val finished: Boolean = false,
    val yours: Boolean = false,
    val final: Boolean = false,
    /** How a sentence names it ("men's high jump final", "handball quarter-final"); else "Sport · detail". */
    val phrase: String? = null,
)

/** The Games today: [day] of the festival, the followed [country], its [rank] and [medals], the day's [events]. */
data class GamesDay(
    val name: String,
    val day: Int,
    val country: String,
    val rank: Int?,
    val medals: MedalCount,
    val events: List<GamesEvent>,
)

interface GamesFeed {
    /** Today's Games for the viewer, or null when no Games are on (or no source knows them). */
    suspend fun today(nowMs: Long): GamesDay?
}

object NoGamesFeed : GamesFeed {
    override suspend fun today(nowMs: Long): GamesDay? = null
}

object GamesPlan {
    /** The followed country's events still to come, soonest first: the hero's "is in the … at 19:40, then …". */
    fun yoursNext(day: GamesDay, nowMs: Long, max: Int = 2): List<GamesEvent> =
        day.events.filter { it.yours && !it.finished && !it.live && it.startMs >= nowMs }.sortedBy { it.startMs }.take(max)

    /**
     * "Your sports today": the country's events and the finals still to come, by time, then what is live now
     * (as on the board: the live line closes the list), at most [max].
     */
    fun schedule(day: GamesDay, nowMs: Long, max: Int = 4): List<GamesEvent> {
        val ahead = day.events.filter { !it.finished && !it.live && it.startMs >= nowMs && (it.yours || it.final) }.sortedBy { it.startMs }
        val live = day.events.filter { it.live }.sortedByDescending { it.yours }
        val liveRoom = if (live.isEmpty()) 0 else 1
        return ahead.take(max - liveRoom) + live.take(max - ahead.take(max - liveRoom).size)
    }

    /** How many events are on now (the "Live now · 6" button). */
    fun liveCount(day: GamesDay) = day.events.count { it.live }

    /** The final to watch first: the country's next final, else the next final. */
    fun nextFinal(day: GamesDay, nowMs: Long): GamesEvent? =
        day.events.filter { it.final && !it.finished && (it.live || it.startMs >= nowMs) }.sortedWith(compareByDescending<GamesEvent> { it.yours }.thenBy { it.startMs }).firstOrNull()
}
