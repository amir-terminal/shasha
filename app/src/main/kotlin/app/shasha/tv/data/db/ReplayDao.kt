package app.shasha.tv.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Reminders, replay progress and saved programmes, per profile (milestone 6). */
@Dao
interface ReplayDao {
    @Upsert suspend fun putReminder(row: ReminderEntity)

    @Query("DELETE FROM reminders WHERE profileId = :profileId AND channelKey = :key AND startMs = :startMs")
    suspend fun removeReminder(profileId: Long, key: String, startMs: Long)

    @Query("SELECT * FROM reminders WHERE profileId = :profileId")
    fun reminders(profileId: Long): Flow<List<ReminderEntity>>

    /** Reminders due by [untilMs] that haven't been shown and haven't ended. */
    @Query("SELECT * FROM reminders WHERE profileId = :profileId AND notified = 0 AND startMs <= :untilMs AND stopMs > :nowMs ORDER BY startMs")
    suspend fun due(profileId: Long, nowMs: Long, untilMs: Long): List<ReminderEntity>

    @Query("UPDATE reminders SET notified = 1 WHERE profileId = :profileId AND channelKey = :key AND startMs = :startMs")
    suspend fun markNotified(profileId: Long, key: String, startMs: Long)

    @Query("DELETE FROM reminders WHERE stopMs <= :nowMs")
    suspend fun pruneReminders(nowMs: Long)

    @Upsert suspend fun putProgress(row: ReplayProgressEntity)

    @Query("SELECT * FROM replay_progress WHERE profileId = :profileId AND channelKey = :key AND startMs BETWEEN :fromMs AND :toMs")
    fun progress(profileId: Long, key: String, fromMs: Long, toMs: Long): Flow<List<ReplayProgressEntity>>

    @Query("SELECT * FROM replay_progress WHERE profileId = :profileId AND channelKey = :key AND startMs = :startMs")
    suspend fun progressOf(profileId: Long, key: String, startMs: Long): ReplayProgressEntity?

    @Query("DELETE FROM replay_progress WHERE startMs < :beforeMs")
    suspend fun pruneProgress(beforeMs: Long)

    @Upsert suspend fun save(row: SavedProgrammeEntity)

    @Query("DELETE FROM saved_programmes WHERE profileId = :profileId AND channelKey = :key AND startMs = :startMs")
    suspend fun unsave(profileId: Long, key: String, startMs: Long)

    @Query("SELECT * FROM saved_programmes WHERE profileId = :profileId ORDER BY addedAtMs DESC")
    fun saved(profileId: Long): Flow<List<SavedProgrammeEntity>>

    @Query("DELETE FROM reminders WHERE profileId = :profileId")
    suspend fun clearReminders(profileId: Long)

    @Query("DELETE FROM replay_progress WHERE profileId = :profileId")
    suspend fun clearProgress(profileId: Long)

    @Query("DELETE FROM saved_programmes WHERE profileId = :profileId")
    suspend fun clearSaved(profileId: Long)
}
