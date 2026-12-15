package app.shasha.core.sports

/** A goal or card on the strip's kick-off-to-now line (10.7), at [at] (0 = kick-off, 1 = the clock now). */
data class LineMark(val event: GameEvent, val at: Float)

/**
 * What the in-player match views (10.7 strip, 05-05 Match centre) work out from a game. Pure.
 * The board's momentum graph needs data no feed here gives; the strip draws the game so far instead: a line
 * from kick-off to the current minute with the goals and cards on it and half-time marked.
 */
object MatchSheet {
    const val HALF = 45

    /** The minute the line ends at: the clock while live, the full length once over, 0 before kick-off. */
    fun endMinute(g: Game): Int = when (g.status) {
        GameStatus.SCHEDULED -> 0
        GameStatus.FINISHED -> maxOf(g.lengthMin, g.events.maxOfOrNull { it.minute } ?: 0)
        GameStatus.LIVE -> maxOf(g.minute ?: 0, g.events.maxOfOrNull { it.minute } ?: 0, 1)
    }

    /** Goals and cards placed along the line, oldest first. */
    fun marks(g: Game): List<LineMark> {
        val end = endMinute(g).takeIf { it > 0 } ?: return emptyList()
        return g.events.filter { it.kind == EventKind.GOAL || it.kind == EventKind.YELLOW_CARD || it.kind == EventKind.RED_CARD }
            .sortedBy { it.minute }
            .map { LineMark(it, (it.minute.toFloat() / end).coerceIn(0f, 1f)) }
    }

    /** Where half-time sits on the line, or null before it (the line then ends before the 45th). */
    fun halfAt(g: Game): Float? = endMinute(g).takeIf { it > HALF }?.let { HALF.toFloat() / it }

    /** Key moments, newest first, with kick-off last once the game has started (the board's list). */
    fun moments(g: Game): List<GameEvent> = g.events.sortedByDescending { it.minute }

    /**
     * Rows of [rows] to show for a game between [teamIds]: the two teams with a row either side, in table order,
     * at most [max]. Groups (cups) keep the group of the first team.
     */
    fun tableAround(rows: List<TableRow>, teamIds: Collection<String>, max: Int = 6): List<TableRow> {
        val group = rows.firstOrNull { it.team.id in teamIds }?.group
        val list = rows.filter { group == null || it.group == group }.sortedBy { it.rank }
        val idx = list.withIndex().filter { it.value.team.id in teamIds }.map { it.index }
        if (idx.isEmpty()) return list.take(max)
        val keep = sortedSetOf<Int>()
        idx.forEach { keep.add(it) }
        // Neighbours, closest first, until full.
        var d = 1
        while (keep.size < max && d < list.size) {
            for (i in idx) {
                if (keep.size >= max) break
                if (i - d >= 0) keep.add(i - d)
                if (keep.size >= max) break
                if (i + d < list.size) keep.add(i + d)
            }
            d++
        }
        return keep.map { list[it] }
    }

    /**
     * Whether a line-up name and an event's player are the same person: feeds often write "R. Vargas" in the
     * line-up and "Rubén Vargas" in events. The shorter name's surname is among the other's later names and the first letters agree, ignoring case and accents.
     */
    fun samePlayer(a: String, b: String): Boolean {
        val x = words(a)
        val y = words(b)
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y) return true
        val (short, long) = if (x.size <= y.size) x to y else y to x
        // A single name ("Chupe") is anywhere in the other.
        if (short.size == 1) return short[0] in long
        // The shorter one's surname is a later name of the longer one, and the first initials agree.
        return short.last() in long.drop(1) && short.first().first() == long.first().first()
    }

    private fun words(s: String): List<String> =
        java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
}
