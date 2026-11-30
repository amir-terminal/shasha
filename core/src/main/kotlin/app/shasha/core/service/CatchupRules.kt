package app.shasha.core.service

/** What a programme row on the Catch-up screen (04-03) shows. */
enum class ReplayState { REPLAY, WATCHED, PARTLY_WATCHED, ON_NOW, LATER, NOT_AVAILABLE }

object CatchupRules {
    /** Watched from this share on. */
    const val WATCHED_AT = 0.9f
    /** Progress below this isn't remembered (a quick look). */
    const val MIN_PROGRESS = 0.02f

    /**
     * @param archiveDays how far back the channel keeps shows.
     * @param hasArchive the guide's own flag (Xtream `has_archive`); null = not stated.
     * @param progress 0..1 already watched, null = never played.
     */
    fun state(startMs: Long, stopMs: Long, nowMs: Long, archiveDays: Int, hasArchive: Boolean?, progress: Float?): ReplayState = when {
        startMs > nowMs -> ReplayState.LATER
        stopMs > nowMs -> ReplayState.ON_NOW
        !inArchive(startMs, nowMs, archiveDays) || hasArchive == false -> ReplayState.NOT_AVAILABLE
        progress != null && progress >= WATCHED_AT -> ReplayState.WATCHED
        progress != null && progress >= MIN_PROGRESS -> ReplayState.PARTLY_WATCHED
        else -> ReplayState.REPLAY
    }

    fun inArchive(startMs: Long, nowMs: Long, archiveDays: Int): Boolean =
        archiveDays > 0 && startMs >= nowMs - archiveDays * GuideGrid.DAY_MS && startMs < nowMs

    /** Whether a programme can be replayed from the start right now (past or on now, inside the archive). */
    fun canReplay(startMs: Long, nowMs: Long, archiveDays: Int, hasArchive: Boolean?): Boolean =
        hasArchive != false && inArchive(startMs, nowMs, archiveDays)

    /**
     * The day strip: [days] + 1 local days ending today, oldest first, as (day start, enabled).
     * A day is enabled when part of it is inside the archive. [dayStart] gives the local midnight
     * of a time (the screen knows the time zone).
     */
    fun dayStrip(nowMs: Long, archiveDays: Int, days: Int = 7, dayStart: (Long) -> Long): List<Pair<Long, Boolean>> {
        val today = dayStart(nowMs)
        val oldest = nowMs - archiveDays * GuideGrid.DAY_MS
        return (days downTo 0).map { back ->
            // Step back by whole days from noon so DST changes don't skip a day.
            val start = dayStart(today + GuideGrid.DAY_MS / 2 - back * GuideGrid.DAY_MS)
            val end = dayStart(start + GuideGrid.DAY_MS + GuideGrid.DAY_MS / 2)
            start to (archiveDays > 0 && end > oldest)
        }
    }
}
