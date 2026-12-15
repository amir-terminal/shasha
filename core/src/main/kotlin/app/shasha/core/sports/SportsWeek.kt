package app.shasha.core.sports

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A followed game on the week board: one of your teams (gold edge) or a followed league's (purple). */
data class WeekEvent(val game: Game, val mine: Boolean, val big: Boolean, val clash: Boolean)

data class WeekDay(val date: LocalDate, val events: List<WeekEvent>)

/** Two or more of your teams' games starting together (kick-offs within [EventImportance.CLASH_MS] of the first). */
data class WeekClash(val games: List<Game>) {
    val date: Long get() = games.first().kickoffMs
}

data class WeekBoard(val days: List<WeekDay>, val clashes: List<WeekClash>) {
    val events: Int get() = days.sumOf { it.events.size }
}

/**
 * "Your week in sport" (6.2): today and the next six days, each with the games the profile follows by kick-off,
 * and the clashes between your teams' games (as Home's Clash slide decides them). Pure and unit-tested.
 */
object SportsWeek {
    const val DAYS = 7

    fun build(games: List<Game>, f: Follows, today: LocalDate, zone: ZoneId): WeekBoard {
        val followed = games.distinctBy { it.id }.filter { EventImportance.followed(it, f) }
        val clashes = clashes(followed, f)
        val clashing = clashes.flatMapTo(HashSet()) { c -> c.games.map { it.id } }
        val byDay = followed.groupBy { g ->
            // A game still live from last night belongs to today.
            if (g.status == GameStatus.LIVE) today else Instant.ofEpochMilli(g.kickoffMs).atZone(zone).toLocalDate()
        }
        val days = (0 until DAYS).map { i ->
            val d = today.plusDays(i.toLong())
            WeekDay(d, byDay[d].orEmpty().sortedBy { it.kickoffMs }.map { g ->
                WeekEvent(g, EventImportance.mine(g, f), EventImportance.isBig(g), g.id in clashing)
            })
        }
        val last = today.plusDays(DAYS.toLong())
        return WeekBoard(days, clashes.filter { c -> Instant.ofEpochMilli(c.date).atZone(zone).toLocalDate().let { it >= today && it < last } })
    }

    /** Your teams' games that aren't over, in runs whose kick-offs are within [EventImportance.CLASH_MS] of the run's first. */
    fun clashes(games: List<Game>, f: Follows): List<WeekClash> {
        val mine = games.filter { it.status != GameStatus.FINISHED && EventImportance.mine(it, f) }.sortedBy { it.kickoffMs }
        val out = ArrayList<WeekClash>()
        var run = ArrayList<Game>()
        for (g in mine) {
            if (run.isNotEmpty() && g.kickoffMs - run.first().kickoffMs > EventImportance.CLASH_MS) {
                if (run.size > 1) out += WeekClash(run)
                run = ArrayList()
            }
            run += g
        }
        if (run.size > 1) out += WeekClash(run)
        return out
    }
}
