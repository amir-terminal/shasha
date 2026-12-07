package app.shasha.tv.data

import app.shasha.core.service.CatchupRules
import app.shasha.tv.data.db.ProgrammeEntity
import app.shasha.tv.data.db.ReminderEntity
import app.shasha.tv.data.db.ReplayProgressEntity
import app.shasha.tv.data.db.SavedProgrammeEntity
import app.shasha.tv.data.db.ShashaDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** A programme's identity across screens: the merged channel and its start time. */
data class ProgrammeKey(val channelKey: String, val startMs: Long)

/** Reminders (TV guide Blue), replay progress and programmes saved to My list, per profile. */
@Singleton
class ReplayRepository @Inject constructor(private val db: ShashaDatabase) {

    fun reminders(profileId: Long?): Flow<Set<ProgrammeKey>> =
        profileId?.let { id -> db.replay().reminders(id).map { list -> list.mapTo(HashSet()) { ProgrammeKey(it.channelKey, it.startMs) } } }
            ?: flowOf(emptySet())

    /** Turns the reminder on or off; returns true when it is now on. */
    suspend fun toggleReminder(profileId: Long, channel: LiveChannel, p: ProgrammeEntity, on: Boolean): Boolean =
        remind(profileId, channel, p.title, p.startMs, p.stopMs, on)

    suspend fun remind(profileId: Long, channel: LiveChannel, title: String, startMs: Long, stopMs: Long, on: Boolean): Boolean {
        if (on) db.replay().putReminder(ReminderEntity(profileId, channel.key, startMs, stopMs, title, channel.name))
        else db.replay().removeReminder(profileId, channel.key, startMs)
        return on
    }

    suspend fun due(profileId: Long, nowMs: Long, aheadMs: Long): List<ReminderEntity> {
        db.replay().pruneReminders(nowMs)
        return db.replay().due(profileId, nowMs, nowMs + aheadMs)
    }

    suspend fun markNotified(r: ReminderEntity) = db.replay().markNotified(r.profileId, r.channelKey, r.startMs)

    /** Share watched (0..1) per programme start, for one channel between two times. */
    fun progress(profileId: Long?, channelKey: String, fromMs: Long, toMs: Long): Flow<Map<Long, Float>> =
        profileId?.let { id ->
            db.replay().progress(id, channelKey, fromMs, toMs).map { list ->
                list.associate { it.startMs to (it.positionMs.toFloat() / it.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f) }
            }
        } ?: flowOf(emptyMap())

    /** Saves how far a replay got; a quick look (under [CatchupRules.MIN_PROGRESS]) isn't kept unless it was further before. */
    suspend fun saveProgress(profileId: Long, channelKey: String, startMs: Long, positionMs: Long, durationMs: Long) {
        if (durationMs <= 0) return
        val old = db.replay().progressOf(profileId, channelKey, startMs)
        if (old == null && positionMs.toFloat() / durationMs < CatchupRules.MIN_PROGRESS) return
        db.replay().putProgress(ReplayProgressEntity(profileId, channelKey, startMs, positionMs.coerceIn(0, durationMs), durationMs, System.currentTimeMillis()))
    }

    suspend fun pruneProgress(beforeMs: Long) = db.replay().pruneProgress(beforeMs)

    fun saved(profileId: Long?): Flow<Set<ProgrammeKey>> =
        profileId?.let { id -> db.replay().saved(id).map { list -> list.mapTo(HashSet()) { ProgrammeKey(it.channelKey, it.startMs) } } }
            ?: flowOf(emptySet())

    suspend fun setSaved(profileId: Long, channel: LiveChannel, p: ProgrammeEntity, on: Boolean) {
        if (on) db.replay().save(SavedProgrammeEntity(profileId, channel.key, p.startMs, p.stopMs, p.title, channel.name, System.currentTimeMillis()))
        else db.replay().unsave(profileId, channel.key, p.startMs)
    }
}
