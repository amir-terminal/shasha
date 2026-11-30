package app.shasha.tv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** A live group with the number of channels it shows. [name] is "" for channels without a group. */
data class LiveGroupRow(val name: String, val count: Int)

/** What Live TV, the player and quick zap need about one channel (its primary row). */
data class LiveChannelRow(
    val rowId: Long,
    val sourceId: String,
    val mergeKey: String,
    val name: String,
    val groupName: String?,
    val tvgId: String?,
    val logo: String?,
    val displayNumber: Int,
    val catchupDays: Int,
)

/** One source's copy of a channel, in source order: its sealed streams feed the fallback. */
data class ChannelMemberRow(val sourceId: String, val name: String, val streams: String)

data class IndexRow(val rowId: Long, val mergeKey: String, val number: Int?, val name: String, val tvgId: String?, val groupName: String?)

data class NowRow(val channelId: String, val title: String, val startMs: Long, val stopMs: Long)

/*
 * Every list query hides what the cleanup choices hide (`HIDDEN`), the same rule as ChannelDao.countHidden.
 * Sort: 0 = number, 1 = name, 2 = source order.
 */
private const val COLS = "rowId, sourceId, mergeKey, name, groupName, tvgId, logo, displayNumber, catchupDays"
private const val HIDDEN = "((:adult AND adult) OR (:loops AND `loop`) OR (:other AND language IS NOT NULL AND language NOT IN (:keep)))"
private const val ORDER = "ORDER BY CASE WHEN :sort = 1 THEN name END COLLATE NOCASE, CASE WHEN :sort = 2 THEN ordinal END, displayNumber"

@Dao
interface LiveDao {
    @Query(
        """SELECT COALESCE(groupName, '') AS name, COUNT(*) AS count FROM channels
           WHERE staged = 0 AND isPrimary = 1 AND NOT $HIDDEN GROUP BY COALESCE(groupName, '') ORDER BY MIN(ordinal)""",
    )
    suspend fun groups(adult: Boolean, loops: Boolean, other: Boolean, keep: List<String>): List<LiveGroupRow>

    @Query("SELECT $COLS FROM channels WHERE staged = 0 AND isPrimary = 1 AND groupName = :group AND NOT $HIDDEN $ORDER")
    suspend fun inGroup(group: String, sort: Int, adult: Boolean, loops: Boolean, other: Boolean, keep: List<String>): List<LiveChannelRow>

    @Query("SELECT $COLS FROM channels WHERE staged = 0 AND isPrimary = 1 AND (groupName IS NULL OR groupName = '') AND NOT $HIDDEN $ORDER")
    suspend fun ungrouped(sort: Int, adult: Boolean, loops: Boolean, other: Boolean, keep: List<String>): List<LiveChannelRow>

    @Query(
        """SELECT $COLS FROM channels WHERE staged = 0 AND isPrimary = 1 AND NOT $HIDDEN
           AND mergeKey IN (SELECT channelKey FROM favourites WHERE profileId = :profileId) $ORDER""",
    )
    suspend fun favourites(profileId: Long, sort: Int, adult: Boolean, loops: Boolean, other: Boolean, keep: List<String>): List<LiveChannelRow>

    @Query("SELECT $COLS FROM channels WHERE staged = 0 AND isPrimary = 1 AND mergeKey = :key LIMIT 1")
    suspend fun byKey(key: String): LiveChannelRow?

    /** Quick zap: numbers starting with [prefix], shortest first. */
    @Query(
        """SELECT $COLS FROM channels WHERE staged = 0 AND isPrimary = 1 AND NOT $HIDDEN
           AND CAST(displayNumber AS TEXT) LIKE :prefix || '%'
           ORDER BY LENGTH(CAST(displayNumber AS TEXT)), displayNumber LIMIT :limit""",
    )
    suspend fun byNumberPrefix(prefix: String, limit: Int, adult: Boolean, loops: Boolean, other: Boolean, keep: List<String>): List<LiveChannelRow>

    @Query(
        """SELECT c.sourceId, c.name, c.streams FROM channels c JOIN sources s ON s.id = c.sourceId
           WHERE c.staged = 0 AND c.mergeKey = :key AND s.enabled = 1 ORDER BY s.position, s.addedAtMs, c.position""",
    )
    suspend fun members(key: String): List<ChannelMemberRow>

    // ---- Index (ChannelIndexer)

    @Query(
        """SELECT c.rowId, c.mergeKey, c.number, c.name, c.tvgId, c.groupName FROM channels c JOIN sources s ON s.id = c.sourceId
           WHERE c.staged = 0 ORDER BY s.position, s.addedAtMs, c.position""",
    )
    fun indexRows(): List<IndexRow>

    @Query("UPDATE channels SET mergeKey = :key, isPrimary = :primary, displayNumber = :number, ordinal = :ordinal WHERE rowId = :rowId")
    fun setIndex(rowId: Long, key: String, primary: Boolean, number: Int, ordinal: Int)

    /** Sources that bring live channels ("All sources · 3 playlists"). */
    @Query("SELECT COUNT(DISTINCT sourceId) FROM channels WHERE staged = 0")
    suspend fun sourceCount(): Int

    @Query("SELECT EXISTS(SELECT 1 FROM channels WHERE staged = 0 AND displayNumber = 0)")
    suspend fun needsIndex(): Boolean

    // ---- Guide (exact guide id match; matching by name arrives with the guide in milestone 6)

    @Query("SELECT channelId, title, startMs, stopMs FROM programmes WHERE staged = 0 AND channelId IN (:ids) AND startMs <= :nowMs AND stopMs > :nowMs")
    suspend fun nowPlaying(ids: List<String>, nowMs: Long): List<NowRow>

    @Query("SELECT * FROM programmes WHERE staged = 0 AND channelId = :id AND stopMs > :nowMs ORDER BY startMs LIMIT :limit")
    suspend fun upcoming(id: String, nowMs: Long, limit: Int = 3): List<ProgrammeEntity>

    // ---- Favourites and history (per profile)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addFavourite(row: FavouriteEntity)

    @Query("DELETE FROM favourites WHERE profileId = :profileId AND channelKey = :key")
    suspend fun removeFavourite(profileId: Long, key: String)

    @Query("SELECT channelKey FROM favourites WHERE profileId = :profileId")
    fun favouriteKeys(profileId: Long): Flow<List<String>>

    @Upsert
    suspend fun watched(row: ChannelHistoryEntity)

    @Query("SELECT channelKey FROM channel_history WHERE profileId = :profileId ORDER BY watchedAtMs DESC LIMIT :limit")
    suspend fun recent(profileId: Long, limit: Int): List<String>

    @Query("DELETE FROM favourites WHERE profileId = :profileId")
    suspend fun clearFavourites(profileId: Long)

    @Query("DELETE FROM channel_history WHERE profileId = :profileId")
    suspend fun clearHistory(profileId: Long)

    @Transaction
    suspend fun clearProfile(profileId: Long) { clearFavourites(profileId); clearHistory(profileId) }

    // ---- Stream stats

    @Query("SELECT * FROM stream_stats WHERE `key` IN (:keys)")
    suspend fun stats(keys: List<String>): List<StreamStatsEntity>

    @Query("SELECT * FROM stream_stats WHERE `key` = :key")
    suspend fun stat(key: String): StreamStatsEntity?

    @Upsert
    suspend fun putStat(row: StreamStatsEntity)
}
