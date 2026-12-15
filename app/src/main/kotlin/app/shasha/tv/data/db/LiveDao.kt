package app.shasha.tv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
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
    /** Replay days of the merged channel (the `archiveDays` column). */
    val catchupDays: Int,
    val epgId: String?,
)

/** A channel found by Search: the list row plus its search key for ranking. */
data class FoundChannelRow(
    @androidx.room.Embedded val row: LiveChannelRow,
    val searchKey: String,
)

/** One source's copy of a channel, in source order: its sealed streams feed the fallback. */
data class ChannelMemberRow(val sourceId: String, val name: String, val streams: String)

data class IndexRow(
    val rowId: Long,
    val sourceId: String,
    val mergeKey: String,
    val number: Int?,
    val name: String,
    val tvgId: String?,
    val tvgName: String?,
    val groupName: String?,
    val catchupMode: String?,
    val catchupDays: Int,
    val hasCatchupSource: Boolean,
)

/** One source's catch-up settings for a channel, in source order. */
data class ArchiveMemberRow(val sourceId: String, val streams: String, val catchupMode: String?, val catchupDays: Int, val catchupSource: String?)

data class GuideChannelRow(val channelId: String, val names: String)

/** A guide entry that may name a game (GameChannels' whole-guide search). */
data class GameProgrammeRow(val channelId: String, val title: String, val description: String?, val startMs: Long, val stopMs: Long)

data class NowRow(val channelId: String, val title: String, val startMs: Long, val stopMs: Long)

data class NextStart(val channelId: String, val startMs: Long)

/** A guide show found by Search, with its search key for ranking. */
data class FoundProgramme(val channelId: String, val title: String, val startMs: Long, val stopMs: Long, val searchKey: String)

/*
 * Every list query hides what the cleanup choices hide (`HIDDEN`), the same rule as ChannelDao.countHidden.
 * Sort: 0 = number, 1 = name, 2 = source order.
 */
private const val COLS = "rowId, sourceId, mergeKey, name, groupName, tvgId, logo, displayNumber, archiveDays AS catchupDays, epgId"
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

    /** The profile's favourites; "number" order is the order set in My list (Hold OK › Move). */
    @Query(
        """SELECT $COLS FROM channels WHERE staged = 0 AND isPrimary = 1 AND NOT $HIDDEN
           AND mergeKey IN (SELECT channelKey FROM favourites WHERE profileId = :profileId)
           ORDER BY CASE WHEN :sort = 1 THEN name END COLLATE NOCASE, CASE WHEN :sort = 2 THEN ordinal END,
           (SELECT position FROM favourites f WHERE f.profileId = :profileId AND f.channelKey = mergeKey), displayNumber""",
    )
    suspend fun favourites(profileId: Long, sort: Int, adult: Boolean, loops: Boolean, other: Boolean, keep: List<String>): List<LiveChannelRow>

    /** Channels whose name or group contains [word] (a broadcaster such as "thmanyah"), in number order. */
    @Query(
        """SELECT $COLS FROM channels WHERE staged = 0 AND isPrimary = 1 AND NOT $HIDDEN
           AND (name LIKE '%' || :word || '%' OR groupName LIKE '%' || :word || '%') ORDER BY displayNumber LIMIT :limit""",
    )
    suspend fun named(word: String, limit: Int, adult: Boolean, loops: Boolean, other: Boolean, keep: List<String>): List<LiveChannelRow>

    /** Search (03-05): channels with a name word starting like [pattern] (core SearchIndex.likePattern). */
    @Query(
        """SELECT $COLS, searchKey FROM channels WHERE staged = 0 AND isPrimary = 1 AND NOT $HIDDEN
           AND (' ' || searchKey) LIKE :pattern ESCAPE '\' ORDER BY displayNumber LIMIT :limit""",
    )
    suspend fun search(pattern: String, limit: Int, adult: Boolean, loops: Boolean, other: Boolean, keep: List<String>): List<FoundChannelRow>

    /** Search: guide shows between [fromMs] and [toMs] (on now and later) whose title matches [pattern]. */
    @Query(
        """SELECT channelId, title, startMs, stopMs, searchKey FROM programmes WHERE staged = 0 AND stopMs > :fromMs AND startMs < :toMs
           AND (' ' || searchKey) LIKE :pattern ESCAPE '\' ORDER BY startMs LIMIT :limit""",
    )
    suspend fun searchProgrammes(pattern: String, fromMs: Long, toMs: Long, limit: Int): List<FoundProgramme>

    /** Channels matched to these guide ids (Search's "On TV now & later"). */
    @Query("SELECT $COLS FROM channels WHERE staged = 0 AND isPrimary = 1 AND epgId IN (:epgIds) AND NOT $HIDDEN ORDER BY displayNumber")
    suspend fun byEpgIds(epgIds: List<String>, adult: Boolean, loops: Boolean, other: Boolean, keep: List<String>): List<LiveChannelRow>

    /** Every channel name, for the community logo index. */
    @Query("SELECT DISTINCT name FROM channels WHERE staged = 0")
    suspend fun allNames(): List<String>

    @Query("SELECT COUNT(DISTINCT name) FROM channels WHERE staged = 0")
    suspend fun nameCount(): Int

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

    /** Channels that keep past shows (04-03), in list order. */
    @Query("SELECT $COLS FROM channels WHERE staged = 0 AND isPrimary = 1 AND archiveDays > 0 AND NOT $HIDDEN ORDER BY displayNumber")
    suspend fun withArchive(adult: Boolean, loops: Boolean, other: Boolean, keep: List<String>): List<LiveChannelRow>

    @Query(
        """SELECT c.sourceId, c.streams, c.catchupMode, c.catchupDays, c.catchupSource FROM channels c JOIN sources s ON s.id = c.sourceId
           WHERE c.staged = 0 AND c.mergeKey = :key AND s.enabled = 1 AND c.catchupDays > 0 ORDER BY s.position, s.addedAtMs, c.position""",
    )
    suspend fun archiveMembers(key: String): List<ArchiveMemberRow>

    // ---- Index (ChannelIndexer)

    @Query(
        """SELECT c.rowId, c.sourceId, c.mergeKey, c.number, c.name, c.tvgId, c.tvgName, c.groupName, c.catchupMode, c.catchupDays,
           c.catchupSource IS NOT NULL AS hasCatchupSource FROM channels c JOIN sources s ON s.id = c.sourceId
           WHERE c.staged = 0 ORDER BY s.position, s.addedAtMs, c.position""",
    )
    fun indexRows(): List<IndexRow>

    @Query(
        """UPDATE channels SET mergeKey = :key, isPrimary = :primary, displayNumber = :number, ordinal = :ordinal,
           epgId = :epgId, archiveDays = :archiveDays WHERE rowId = :rowId""",
    )
    fun setIndex(rowId: Long, key: String, primary: Boolean, number: Int, ordinal: Int, epgId: String?, archiveDays: Int)

    /** Sources that bring live channels ("All sources · 3 playlists"). */
    @Query("SELECT COUNT(DISTINCT sourceId) FROM channels WHERE staged = 0")
    suspend fun sourceCount(): Int

    @Query("SELECT EXISTS(SELECT 1 FROM channels WHERE staged = 0 AND displayNumber = 0)")
    suspend fun needsIndex(): Boolean

    // ---- Guide (by the matched guide id, `epgId`)

    @Query("SELECT channelId, title, startMs, stopMs FROM programmes WHERE staged = 0 AND channelId IN (:ids) AND startMs <= :nowMs AND stopMs > :nowMs ORDER BY startMs, rowId")
    suspend fun nowPlaying(ids: List<String>, nowMs: Long): List<NowRow>

    /** The first start after [nowMs] per guide channel: it ends an overlapping show (GuideGrid.schedule). */
    @Query("SELECT channelId, MIN(startMs) AS startMs FROM programmes WHERE staged = 0 AND channelId IN (:ids) AND startMs > :nowMs GROUP BY channelId")
    suspend fun nextStarts(ids: List<String>, nowMs: Long): List<NextStart>

    /** The latest start at or before [nowMs] per guide channel: it ends any show that began earlier. */
    @Query("SELECT channelId, MAX(startMs) AS startMs FROM programmes WHERE staged = 0 AND channelId IN (:ids) AND startMs <= :nowMs GROUP BY channelId")
    suspend fun lastStarts(ids: List<String>, nowMs: Long): List<NextStart>

    @Query("SELECT * FROM programmes WHERE staged = 0 AND channelId = :id AND startMs >= :fromMs ORDER BY startMs, rowId LIMIT :limit")
    suspend fun startingFrom(id: String, fromMs: Long, limit: Int): List<ProgrammeEntity>

    @Query("SELECT * FROM programmes WHERE staged = 0 AND channelId = :id AND stopMs > :nowMs ORDER BY startMs, rowId LIMIT :limit")
    suspend fun upcoming(id: String, nowMs: Long, limit: Int = 3): List<ProgrammeEntity>

    /** The guide grid and Catch-up: programmes of these guide channels overlapping [fromMs] … [toMs]. */
    @Query(
        """SELECT * FROM programmes WHERE staged = 0 AND channelId IN (:ids) AND startMs < :toMs AND stopMs > :fromMs
           ORDER BY channelId, startMs, rowId""",
    )
    suspend fun programmes(ids: List<String>, fromMs: Long, toMs: Long): List<ProgrammeEntity>

    @Query("SELECT * FROM programmes WHERE staged = 0 AND channelId = :id AND startMs = :startMs ORDER BY rowId LIMIT 1")
    suspend fun programmeAt(id: String, startMs: Long): ProgrammeEntity?

    /**
     * Guide entries in a time window whose title key or description contains one of the given words, over every guide
     * channel: built by `LiveRepository.programmesNaming` (the number of words varies, so the query is raw).
     */
    @RawQuery
    suspend fun programmesNaming(query: androidx.sqlite.db.SupportSQLiteQuery): List<GameProgrammeRow>

    /** Guide channels for matching (ChannelIndexer). */
    @Query("SELECT DISTINCT channelId, names FROM guide_channels WHERE staged = 0")
    fun guideChannels(): List<GuideChannelRow>

    // ---- Favourites and history (per profile)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addFavourite(row: FavouriteEntity)

    @Query("DELETE FROM favourites WHERE profileId = :profileId AND channelKey = :key")
    suspend fun removeFavourite(profileId: Long, key: String)

    @Query("SELECT channelKey FROM favourites WHERE profileId = :profileId")
    fun favouriteKeys(profileId: Long): Flow<List<String>>

    @Upsert
    suspend fun watched(row: ChannelHistoryEntity)

    @Query("UPDATE channel_history SET watchedAtMs = :atMs, plays = plays + 1 WHERE profileId = :profileId AND channelKey = :key")
    suspend fun bumpWatched(profileId: Long, key: String, atMs: Long): Int

    /** Counts a tune-in: one more play and the newest time (no UPSERT syntax: minSdk 24's SQLite predates it). */
    @Transaction
    suspend fun tuned(profileId: Long, key: String, atMs: Long) {
        if (bumpWatched(profileId, key, atMs) == 0) watched(ChannelHistoryEntity(profileId, key, atMs, 1))
    }

    @Query("SELECT * FROM channel_history WHERE profileId = :profileId AND channelKey = :key")
    suspend fun history(profileId: Long, key: String): ChannelHistoryEntity?

    @Query("UPDATE channel_history SET watchedMs = :watchedMs, lastDay = :lastDay, dayBits = :dayBits WHERE profileId = :profileId AND channelKey = :key")
    suspend fun setHabit(profileId: Long, key: String, watchedMs: Long, lastDay: Long, dayBits: Long)

    /** Adds [ms] of real watching; [countDay] once the channel has played long enough today to count as a visit. */
    @Transaction
    suspend fun credit(profileId: Long, key: String, ms: Long, day: Long, countDay: Boolean) {
        val row = history(profileId, key) ?: return
        val h = app.shasha.core.service.ChannelHabit(row.lastDay, row.dayBits, row.watchedMs + ms)
        val next = if (countDay) app.shasha.core.service.ChannelHabits.mark(h, day) else h
        setHabit(profileId, key, next.watchedMs, next.lastDay, next.dayBits)
    }

    /** Channels with at least one counted day: the candidates for Most watched channels. */
    @Query("SELECT * FROM channel_history WHERE profileId = :profileId AND dayBits != 0")
    suspend fun habits(profileId: Long): List<ChannelHistoryEntity>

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
