package app.shasha.core.service

/**
 * Layout and remote navigation of the TV guide grid (04-02). Pure so it is tested without a screen.
 *
 * Time runs in 30-minute slots. A row is the channel's programmes inside the loaded window, with gaps
 * filled by "no information" blocks so every moment of a row can be focused.
 */
object GuideGrid {
    const val SLOT_MS = 30 * 60_000L
    const val DAY_MS = 86_400_000L

    /** A programme (or a gap when [item] is null) placed in a row. */
    data class Block<T>(val startMs: Long, val stopMs: Long, val item: T?) {
        fun contains(t: Long) = t in startMs until stopMs
    }

    fun floorSlot(t: Long): Long = Math.floorDiv(t, SLOT_MS) * SLOT_MS

    /**
     * A channel's programmes as Shasha shows them everywhere (guide, Live TV, player), so all screens agree
     * on what is on: sorted by start; an overlap ends the earlier programme where the next one starts; a
     * programme without a real stop lasts until the next one (or one slot); of several with the same start
     * the first is kept. [spans] are (start, stop, item).
     */
    fun <T> schedule(spans: List<Triple<Long, Long, T>>): List<Block<T>> {
        val sorted = spans.sortedBy { it.first }
        val out = ArrayList<Block<T>>(sorted.size)
        var i = 0
        while (i < sorted.size) {
            val s = sorted[i]
            var j = i + 1
            while (j < sorted.size && sorted[j].first == s.first) j++
            val nextStart = sorted.getOrNull(j)?.first
            var stop = if (s.second > s.first) s.second else nextStart ?: (s.first + SLOT_MS)
            if (nextStart != null && stop > nextStart) stop = nextStart
            out += Block(s.first, stop, s.third)
            i = j
        }
        return out
    }

    /** What is on at [t] by [schedule], or null. */
    fun <T> onAt(spans: List<Triple<Long, Long, T>>, t: Long): Block<T>? = schedule(spans).firstOrNull { it.contains(t) }

    /**
     * The blocks of one row between [fromMs] and [toMs]: the [schedule] of [spans], with gaps as
     * `item = null` blocks cut at every [gapChunkMs] boundary (so a channel without a guide still moves
     * an hour at a time).
     */
    fun <T> row(spans: List<Triple<Long, Long, T>>, fromMs: Long, toMs: Long, gapChunkMs: Long = 2 * SLOT_MS): List<Block<T>> {
        val out = ArrayList<Block<T>>()
        fun gap(from: Long, to: Long) {
            var a = from
            while (a < to) {
                val b = minOf(to, Math.floorDiv(a, gapChunkMs) * gapChunkMs + gapChunkMs)
                out += Block(a, b, null)
                a = b
            }
        }
        var cursor = fromMs
        for (b in schedule(spans)) {
            val start = maxOf(b.startMs, cursor)
            if (b.stopMs <= fromMs || start >= toMs || b.stopMs <= start) continue
            if (start > cursor) gap(cursor, start)
            val end = minOf(b.stopMs, toMs)
            out += Block(start, end, b.item)
            cursor = end
            if (cursor >= toMs) break
        }
        if (cursor < toMs) gap(cursor, toMs)
        return out
    }

    /** The block of [row] at time [t], or the nearest one. */
    fun <T> at(row: List<Block<T>>, t: Long): Int {
        if (row.isEmpty()) return -1
        val i = row.indexOfFirst { it.contains(t) }
        if (i >= 0) return i
        return if (t < row.first().startMs) 0 else row.lastIndex
    }

    /**
     * Where focus is: a row and an anchor time inside the focused block. ▲▼ keep the anchor so focus
     * moves to the programme airing at the same time; ◀▶ move to the neighbouring block.
     */
    data class Focus(val row: Int, val anchorMs: Long, val viewStartMs: Long)

    /**
     * ◀ (dir −1) or ▶ (+1) from the block that holds [focus]'s anchor. [visibleMs] is the width of the
     * grid in time. Returns null at the edge of what can be shown ([minMs] … [maxMs]).
     */
    fun <T> horizontal(row: List<Block<T>>, focus: Focus, dir: Int, visibleMs: Long, minMs: Long, maxMs: Long): Focus? {
        val i = at(row, focus.anchorMs)
        if (i < 0) return null
        val cur = row[i]
        val target = row.getOrNull(i + dir)
        // Past the loaded blocks: step one slot so the screen can load more.
        val (start, stop) = target?.let { it.startMs to it.stopMs }
            ?: if (dir > 0) cur.stopMs to cur.stopMs + SLOT_MS else (cur.startMs - SLOT_MS) to cur.startMs
        if (dir > 0 && start >= maxMs) return null
        if (dir < 0 && stop <= minMs) return null
        val view = scrollTo(focus.viewStartMs, start.coerceAtLeast(minMs), stop.coerceAtMost(maxMs), visibleMs, minMs, maxMs)
        val anchor = maxOf(start, view, minMs)
        return focus.copy(anchorMs = anchor, viewStartMs = view)
    }

    /** ▲ (−1) / ▼ (+1): same anchor time on the next row; null at the first / last row. */
    fun vertical(focus: Focus, dir: Int, rows: Int): Focus? {
        val r = focus.row + dir
        return if (r in 0 until rows) focus.copy(row = r) else null
    }

    /** Jump to now (yellow key): anchor now, view starting one slot before the current one. */
    fun now(focus: Focus, nowMs: Long, minMs: Long): Focus {
        val view = maxOf(floorSlot(nowMs) - SLOT_MS, floorSlot(minMs))
        return focus.copy(anchorMs = nowMs, viewStartMs = view)
    }

    /** CH ±: ±24 hours, kept inside [minMs] … [maxMs]. */
    fun day(focus: Focus, dir: Int, minMs: Long, maxMs: Long): Focus? {
        val anchor = focus.anchorMs + dir * DAY_MS
        if (anchor < minMs || anchor >= maxMs) {
            // Clamp once to the edge; null when already there.
            val clamped = anchor.coerceIn(minMs, maxMs - 1)
            if (Math.abs(clamped - focus.anchorMs) < SLOT_MS) return null
            return focus.copy(anchorMs = clamped, viewStartMs = floorSlot(clamped).coerceAtLeast(floorSlot(minMs)))
        }
        val view = (focus.viewStartMs + dir * DAY_MS).coerceAtLeast(floorSlot(minMs))
        return focus.copy(anchorMs = anchor, viewStartMs = view)
    }

    /**
     * The view start (a slot boundary) that shows a block [start]…[stop]: unchanged when the block's
     * start is visible; otherwise the block start is brought in, one slot from the edge it comes from.
     * A block longer than the view shows its start.
     */
    fun scrollTo(viewStartMs: Long, start: Long, stop: Long, visibleMs: Long, minMs: Long, maxMs: Long): Long {
        val viewEnd = viewStartMs + visibleMs
        val lowest = floorSlot(minMs)
        val highest = maxOf(lowest, floorSlot(maxMs - visibleMs) + SLOT_MS)
        val v = when {
            start < viewStartMs -> {
                // Coming from the right: keep the block's end near the right edge when it fits.
                val fit = if (stop - start <= visibleMs - SLOT_MS) floorSlot(stop + SLOT_MS - 1) + SLOT_MS - visibleMs else start
                floorSlot(maxOf(floorSlot(start), fit))
            }
            start >= viewEnd - SLOT_MS / 2 -> floorSlot(start) - SLOT_MS
            else -> viewStartMs
        }
        return v.coerceIn(lowest, highest)
    }

    /** Slot boundaries from [fromMs] (rounded down) up to [toMs], for the header. */
    fun slots(fromMs: Long, toMs: Long): List<Long> {
        val out = ArrayList<Long>()
        var t = floorSlot(fromMs)
        while (t < toMs) { out += t; t += SLOT_MS }
        return out
    }
}
