package app.shasha.core.service

import app.shasha.core.model.Programme
import app.shasha.core.parser.TimeWindow

/**
 * Guide window and now/next lookups. Storage (Room) keeps programmes sorted by start per channel;
 * this holds the rules so they are tested once.
 */
object EpgIndex {
    private const val DAY_MS = 86_400_000L

    /** Keep `now − catch-up days` … `now + guide days` (DATA_SOURCES › XMLTV). */
    fun window(nowMs: Long, catchupDays: Int = 7, guideDays: Int = 7): TimeWindow =
        TimeWindow(nowMs - catchupDays * DAY_MS, nowMs + guideDays * DAY_MS)

    /** Programmes ending before this can be pruned. */
    fun pruneBefore(nowMs: Long, catchupDays: Int = 7): Long = nowMs - catchupDays * DAY_MS

    data class NowNext(val now: Programme?, val next: Programme?) {
        /** 0..1 progress of [now] at [atMs], null without a current programme. */
        fun progress(atMs: Long): Float? = now?.let {
            val len = (it.stopMs - it.startMs).takeIf { l -> l > 0 } ?: return null
            ((atMs - it.startMs).toFloat() / len).coerceIn(0f, 1f)
        }
    }

    /**
     * Now and next for one channel. [sorted] must be ordered by start. A programme without a real stop
     * (stop == start) lasts until the next one starts.
     */
    fun nowNext(sorted: List<Programme>, atMs: Long): NowNext {
        if (sorted.isEmpty()) return NowNext(null, null)
        // Last programme that started at or before atMs.
        var lo = 0
        var hi = sorted.size - 1
        var idx = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid].startMs <= atMs) { idx = mid; lo = mid + 1 } else hi = mid - 1
        }
        if (idx < 0) return NowNext(null, sorted.first())
        val candidate = sorted[idx]
        val following = sorted.getOrNull(idx + 1)
        val stop = if (candidate.stopMs > candidate.startMs) candidate.stopMs else following?.startMs ?: Long.MAX_VALUE
        val now = if (atMs < stop) candidate.let { if (it.stopMs > it.startMs) it else it.copy(stopMs = stop) } else null
        return NowNext(now, following)
    }
}
