package app.shasha.core.service

/**
 * Movies and episodes: when something counts as watched, where Resume starts, when Up next shows and
 * which episode comes next (SCREENS 03-01, 03-04, 06-02).
 */
object WatchRules {
    /** Watched from 90 % on: credits rarely need to be sat through for it to count. */
    const val WATCHED_SHARE = 0.90
    /** Less than a minute in starts from the beginning again. */
    const val MIN_RESUME_MS = 60_000L
    /** Resume a few seconds early so the last line is heard again. */
    const val RESUME_REWIND_MS = 5_000L
    /** Up next shows in the last 30 s… */
    const val UP_NEXT_TAIL_MS = 30_000L
    /** …or at 97 % for long files, whichever comes first (credits on a film run longer than 30 s). */
    const val UP_NEXT_SHARE = 0.97
    const val LONG_FILE_MS = 20 * 60_000L
    /** Up next counts down this long before the next episode starts. */
    const val UP_NEXT_COUNTDOWN_MS = 10_000L

    fun share(positionMs: Long, durationMs: Long): Float =
        if (durationMs <= 0) 0f else (positionMs.toDouble() / durationMs).toFloat().coerceIn(0f, 1f)

    fun isWatched(positionMs: Long, durationMs: Long): Boolean = durationMs > 0 && positionMs >= durationMs * WATCHED_SHARE

    /** Where play starts for a saved position: 0 when finished, barely started or unknown. */
    fun resumeAt(positionMs: Long, durationMs: Long): Long = when {
        positionMs < MIN_RESUME_MS -> 0L
        durationMs > 0 && isWatched(positionMs, durationMs) -> 0L
        else -> (positionMs - RESUME_REWIND_MS).coerceAtLeast(0L)
    }

    fun remainingMs(positionMs: Long, durationMs: Long): Long = (durationMs - positionMs).coerceAtLeast(0L)

    /** Position at which Up next appears; null for clips too short to have one. */
    fun upNextAt(durationMs: Long): Long? {
        if (durationMs < 4 * UP_NEXT_TAIL_MS) return null
        val tail = durationMs - UP_NEXT_TAIL_MS
        return if (durationMs >= LONG_FILE_MS) minOf(tail, (durationMs * UP_NEXT_SHARE).toLong()) else tail
    }

    data class Episode(val season: Int, val episode: Int)

    /**
     * The episode after [current] in [episodes] (any order): the next one in the season, else the first of
     * the next season. Specials (season 0) are skipped unless the viewer is watching them.
     */
    fun <T> nextEpisode(episodes: List<T>, current: Episode, key: (T) -> Episode): T? {
        val order = compareBy<Episode>({ it.season }, { it.episode })
        return episodes
            .filter { key(it).season != 0 || current.season == 0 }
            .sortedWith { a, b -> order.compare(key(a), key(b)) }
            .firstOrNull { order.compare(key(it), current) > 0 }
    }

    /** A saved position (one per movie, one per episode). */
    data class Progress(
        val titleKey: String,
        val episode: Episode?,
        val positionMs: Long,
        val durationMs: Long,
        val updatedAtMs: Long,
        /** Set for the next episode queued when the previous one finished. */
        val queued: Boolean = false,
    )

    /**
     * Continue watching: per title its latest entry, kept when it is unfinished (at least a minute in) or a
     * queued next episode; most recent first.
     */
    fun continueWatching(entries: List<Progress>, limit: Int = 20): List<Progress> =
        entries.groupBy { it.titleKey }
            .mapNotNull { (_, list) -> list.maxByOrNull { it.updatedAtMs } }
            .filter { p -> !isWatched(p.positionMs, p.durationMs) && (p.positionMs >= MIN_RESUME_MS || p.queued) }
            .sortedByDescending { it.updatedAtMs }
            .take(limit)
}
