package app.shasha.tv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SourceDao {
    @Query("SELECT * FROM sources ORDER BY position, addedAtMs")
    fun observeAll(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources ORDER BY position, addedAtMs")
    suspend fun all(): List<SourceEntity>

    @Query("SELECT * FROM sources WHERE id = :id")
    suspend fun get(id: String): SourceEntity?

    @Query("SELECT * FROM sources WHERE id = :id")
    fun getBlocking(id: String): SourceEntity?

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM sources")
    suspend fun nextPosition(): Int

    @Upsert suspend fun upsert(source: SourceEntity)

    @Upsert fun upsertBlocking(source: SourceEntity)

    @Query("DELETE FROM sources WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT COUNT(*) FROM sources")
    fun observeCount(): Flow<Int>
}

/** Totals for the summary chips and Sources screen. */
data class ContentCounts(val channels: Int, val movies: Int, val series: Int)

@Dao
interface ChannelDao {
    @Insert fun insertAll(rows: List<ChannelEntity>)

    @Query("DELETE FROM channels WHERE sourceId = :sourceId AND staged = 1")
    fun dropStaged(sourceId: String)

    @Query("DELETE FROM channels WHERE sourceId = :sourceId AND staged = 0")
    fun dropCommitted(sourceId: String)

    @Query("UPDATE channels SET staged = 0 WHERE sourceId = :sourceId AND staged = 1")
    fun promote(sourceId: String)

    @Transaction
    fun swap(sourceId: String) { dropCommitted(sourceId); promote(sourceId) }

    @Query("DELETE FROM channels WHERE sourceId = :sourceId")
    suspend fun deleteSource(sourceId: String)

    @Query("SELECT COUNT(*) FROM channels WHERE sourceId = :sourceId AND staged = 0")
    fun count(sourceId: String): Int

    /** Live groups in playlist order (Edit profile › Channel group). */
    @Query("SELECT groupName FROM channels WHERE staged = 0 AND groupName IS NOT NULL AND groupName != '' GROUP BY groupName ORDER BY MIN(sourceId), MIN(position) LIMIT :limit")
    suspend fun groups(limit: Int = 40): List<String>

    @Query("SELECT COUNT(*) FROM channels WHERE staged = 0")
    fun observeTotal(): Flow<Int>

    /** Channels the cleanup choices hide (nothing is deleted). Pass `other = false` when no language is kept. */
    @Query(
        """SELECT COUNT(*) FROM channels WHERE staged = 0 AND ((:adult AND adult) OR (:loops AND `loop`)
           OR (:other AND language IS NOT NULL AND language NOT IN (:keep)))""",
    )
    suspend fun countHidden(adult: Boolean, loops: Boolean, other: Boolean, keep: List<String>): Int
}

@Dao
interface VodDao {
    @Insert fun insertAll(rows: List<VodEntity>)

    @Query("DELETE FROM vod WHERE sourceId = :sourceId AND staged = 1")
    fun dropStaged(sourceId: String)

    @Query("DELETE FROM vod WHERE sourceId = :sourceId AND staged = 0")
    fun dropCommitted(sourceId: String)

    @Query("UPDATE vod SET staged = 0 WHERE sourceId = :sourceId AND staged = 1")
    fun promote(sourceId: String)

    @Transaction
    fun swap(sourceId: String) { dropCommitted(sourceId); promote(sourceId) }

    @Query("DELETE FROM vod WHERE sourceId = :sourceId")
    suspend fun deleteSource(sourceId: String)

    @Query("SELECT COUNT(*) FROM vod WHERE sourceId = :sourceId AND staged = 0 AND type = :type")
    fun count(sourceId: String, type: String): Int

    @Query("SELECT COUNT(*) FROM vod WHERE staged = 0")
    fun observeTotal(): Flow<Int>
}

@Dao
interface GuideDao {
    @Insert fun insertChannels(rows: List<GuideChannelEntity>)

    @Insert fun insertProgrammes(rows: List<ProgrammeEntity>)

    @Query("DELETE FROM guide_channels WHERE sourceId = :sourceId AND staged = 1")
    fun dropStagedChannels(sourceId: String)

    @Query("DELETE FROM programmes WHERE sourceId = :sourceId AND staged = 1")
    fun dropStagedProgrammes(sourceId: String)

    @Query("DELETE FROM guide_channels WHERE sourceId = :sourceId AND staged = 0")
    fun dropCommittedChannels(sourceId: String)

    @Query("DELETE FROM programmes WHERE sourceId = :sourceId AND staged = 0")
    fun dropCommittedProgrammes(sourceId: String)

    @Query("UPDATE guide_channels SET staged = 0 WHERE sourceId = :sourceId AND staged = 1")
    fun promoteChannels(sourceId: String)

    @Query("UPDATE programmes SET staged = 0 WHERE sourceId = :sourceId AND staged = 1")
    fun promoteProgrammes(sourceId: String)

    @Transaction
    fun dropStaged(sourceId: String) { dropStagedChannels(sourceId); dropStagedProgrammes(sourceId) }

    @Transaction
    fun swap(sourceId: String) {
        dropCommittedChannels(sourceId); dropCommittedProgrammes(sourceId)
        promoteChannels(sourceId); promoteProgrammes(sourceId)
    }

    @Query("DELETE FROM guide_channels WHERE sourceId = :sourceId")
    suspend fun deleteSourceChannels(sourceId: String)

    @Query("DELETE FROM programmes WHERE sourceId = :sourceId")
    suspend fun deleteSourceProgrammes(sourceId: String)

    @Query("SELECT COUNT(*) FROM guide_channels WHERE sourceId = :sourceId AND staged = 0")
    fun channelCount(sourceId: String): Int

    /** Drops programmes that ended before the catch-up window. */
    @Query("DELETE FROM programmes WHERE stopMs < :beforeMs AND staged = 0")
    suspend fun prune(beforeMs: Long): Int
}

@Dao
interface AddonDao {
    @Upsert fun upsert(addon: AddonEntity)

    @Query("DELETE FROM addons WHERE sourceId = :sourceId")
    suspend fun delete(sourceId: String)

    @Query("SELECT COUNT(*) FROM addons")
    fun observeCount(): Flow<Int>
}

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles ORDER BY position, id")
    fun observeAll(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles ORDER BY position, id")
    suspend fun all(): List<ProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(profile: ProfileEntity): Long

    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun get(id: Long): ProfileEntity?

    @Query("SELECT * FROM profiles WHERE id = :id")
    fun observe(id: Long): Flow<ProfileEntity?>

    @Update suspend fun update(profile: ProfileEntity)

    @Query("UPDATE profiles SET homeLayout = :layout WHERE id = :id")
    suspend fun setHomeLayout(id: Long, layout: String?)

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE profiles SET lastUsedMs = :atMs WHERE id = :id")
    suspend fun touch(id: Long, atMs: Long)

    @Query("DELETE FROM profiles")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM profiles")
    fun observeCount(): Flow<Int>
}

@Dao
interface TeamDao {
    @Upsert suspend fun upsertAll(teams: List<FollowedTeamEntity>)

    @Query("DELETE FROM followed_teams WHERE profileId = :profileId")
    suspend fun clear(profileId: Long)

    @Query("SELECT COUNT(*) FROM followed_teams")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM followed_teams WHERE profileId = :profileId")
    fun observe(profileId: Long): Flow<List<FollowedTeamEntity>>

    @Query("SELECT * FROM followed_teams WHERE profileId = :profileId")
    suspend fun of(profileId: Long): List<FollowedTeamEntity>

    // ---- Leagues and tournaments (1.6)

    @Upsert suspend fun upsertCompetitions(rows: List<FollowedCompetitionEntity>)

    @Query("DELETE FROM followed_competitions WHERE profileId = :profileId")
    suspend fun clearCompetitions(profileId: Long)

    @Query("SELECT * FROM followed_competitions WHERE profileId = :profileId ORDER BY addedAtMs")
    fun observeCompetitions(profileId: Long): Flow<List<FollowedCompetitionEntity>>

    @Query("DELETE FROM followed_teams WHERE profileId = :profileId AND teamId = :teamId")
    suspend fun removeTeam(profileId: Long, teamId: String)

    /** Pins [teamId] and unpins the profile's other teams (one pin per profile). */
    @Query("UPDATE followed_teams SET pinned = (teamId = :teamId) WHERE profileId = :profileId")
    suspend fun pinOnly(profileId: Long, teamId: String)

    @Query("UPDATE followed_teams SET pinned = 0 WHERE profileId = :profileId")
    suspend fun unpinAll(profileId: Long)

    @Query("UPDATE followed_teams SET alertLevel = :level, alerts = (:level != 'OFF') WHERE profileId = :profileId AND teamId = :teamId")
    suspend fun setAlertLevel(profileId: Long, teamId: String, level: String)

    @androidx.room.Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun putWatched(game: WatchedGameEntity)

    /** Games of [teamId] the profile watched that kicked off from [fromMs] (this season). */
    @Query("SELECT COUNT(*) FROM watched_games WHERE profileId = :profileId AND (homeId = :teamId OR awayId = :teamId) AND kickoffMs >= :fromMs")
    fun observeWatchedCount(profileId: Long, teamId: String, fromMs: Long): Flow<Int>

    @Query("DELETE FROM followed_competitions WHERE profileId = :profileId AND competitionId = :competitionId")
    suspend fun removeCompetition(profileId: Long, competitionId: String)

    @Query("SELECT * FROM followed_competitions WHERE profileId = :profileId ORDER BY addedAtMs")
    suspend fun competitionsOf(profileId: Long): List<FollowedCompetitionEntity>

    /**
     * Teams and competitions together, replacing what the profile followed before. A team followed before keeps
     * its pin and its alert level (the pickers only say alerts on or off).
     */
    @androidx.room.Transaction
    suspend fun replaceFollows(profileId: Long, teams: List<FollowedTeamEntity>, competitions: List<FollowedCompetitionEntity>) {
        val old = of(profileId).associateBy { it.teamId }
        val kept = teams.map { t ->
            val o = old[t.teamId]
            val level = when { !t.alerts -> "OFF"; o != null && o.alertLevel != "OFF" -> o.alertLevel; t.alertLevel != "OFF" -> t.alertLevel; else -> "GOALS" }
            t.copy(pinned = t.pinned || o?.pinned == true, alertLevel = level)
        }
        clear(profileId); upsertAll(kept)
        clearCompetitions(profileId); upsertCompetitions(competitions)
    }
}
