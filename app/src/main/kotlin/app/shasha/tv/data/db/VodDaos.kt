package app.shasha.tv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

data class VodGroupCount(val name: String, val count: Int)

data class VodSourceCount(val sourceId: String, val count: Int)

/** A row's fields that decide its merge key, quality and year (filled after the v5 migration). */
data class VodKeyRow(val rowId: Long, val type: String, val title: String, val year: Int?, val imdbId: String?, val tmdbId: String?, val streams: String)

/** Movies & series queries (milestone 7). Grids page with LIMIT/OFFSET built by core LibraryQuery. */
@Dao
interface VodLibraryDao {
    @RawQuery(observedEntities = [VodEntity::class])
    suspend fun page(query: SupportSQLiteQuery): List<VodEntity>

    @RawQuery(observedEntities = [VodEntity::class])
    suspend fun count(query: SupportSQLiteQuery): Int

    @RawQuery(observedEntities = [VodEntity::class])
    suspend fun groupCounts(query: SupportSQLiteQuery): List<VodGroupCount>

    @Query("SELECT * FROM vod WHERE staged = 0 AND type = :type AND mergeKey = :key ORDER BY rowId")
    suspend fun byMergeKey(type: String, key: String): List<VodEntity>

    @Query(
        "SELECT * FROM vod WHERE staged = 0 AND type = :type AND (mergeKey = :key OR (:imdb IS NOT NULL AND imdbId = :imdb) " +
            "OR (:tmdb IS NOT NULL AND tmdbId = :tmdb)) ORDER BY rowId LIMIT 50",
    )
    suspend fun sameTitle(type: String, key: String, imdb: String?, tmdb: String?): List<VodEntity>

    @Query("SELECT * FROM vod WHERE staged = 0 AND sourceId = :sourceId AND type = :type AND itemId = :itemId LIMIT 1")
    suspend fun get(sourceId: String, type: String, itemId: String): VodEntity?

    @Query("SELECT genres FROM vod WHERE staged = 0 AND isPrimary = 1 AND type = :type AND genres != '' GROUP BY genres")
    suspend fun genreSets(type: String): List<String>

    @Query("SELECT sourceId, COUNT(*) AS count FROM vod WHERE staged = 0 AND isPrimary = 1 AND type = :type GROUP BY sourceId")
    suspend fun sources(type: String): List<VodSourceCount>

    /** Newest primary titles with art, for Home and Up next's "More like this". */
    @Query("SELECT * FROM vod WHERE staged = 0 AND isPrimary = 1 AND type = :type AND groupName = :group AND mergeKey != :exclude AND poster IS NOT NULL ORDER BY addedAt IS NULL, addedAt DESC LIMIT :limit")
    suspend fun inGroup(type: String, group: String, exclude: String, limit: Int): List<VodEntity>

    @Query("SELECT COUNT(*) FROM vod WHERE staged = 0 AND mergeKey = ''")
    suspend fun unkeyed(): Int

    @Query("SELECT rowId, type, title, year, imdbId, tmdbId, streams FROM vod WHERE staged = 0 AND mergeKey = '' LIMIT :limit")
    suspend fun unkeyedRows(limit: Int): List<VodKeyRow>

    @Query("UPDATE vod SET mergeKey = :key, quality = :quality, year = :year WHERE rowId = :rowId")
    suspend fun setKey(rowId: Long, key: String, quality: Int, year: Int?)

    /** One primary row per type and merge key: the oldest. */
    @Query(
        "UPDATE vod SET isPrimary = CASE WHEN rowId IN (SELECT MIN(rowId) FROM vod WHERE staged = 0 GROUP BY type, mergeKey) THEN 1 ELSE 0 END WHERE staged = 0",
    )
    fun recomputePrimary()

    @Query(
        "UPDATE vod SET isPrimary = CASE WHEN rowId IN (SELECT MIN(rowId) FROM vod WHERE staged = 0 GROUP BY type, mergeKey) THEN 1 ELSE 0 END WHERE staged = 0",
    )
    suspend fun recomputePrimaryNow()

    @Query("DELETE FROM vod WHERE sourceId = :sourceId AND type = :type AND itemId IN (:itemIds)")
    suspend fun deleteItems(sourceId: String, type: String, itemIds: List<String>)

    @Insert suspend fun insertItems(rows: List<VodEntity>)
}

@Dao
interface WatchDao {
    @Upsert suspend fun upsert(row: WatchProgressEntity)

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId AND itemKey = :itemKey")
    suspend fun get(profileId: Long, itemKey: String): WatchProgressEntity?

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId AND titleKey = :titleKey")
    fun observeTitle(profileId: Long, titleKey: String): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId ORDER BY updatedAtMs DESC LIMIT :limit")
    fun observeRecent(profileId: Long, limit: Int): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId AND titleKey IN (:titleKeys)")
    suspend fun forTitles(profileId: Long, titleKeys: List<String>): List<WatchProgressEntity>

    @Query("DELETE FROM watch_progress WHERE profileId = :profileId AND itemKey = :itemKey")
    suspend fun delete(profileId: Long, itemKey: String)

    @Query("SELECT * FROM playback_prefs WHERE profileId = :profileId AND titleKey = :titleKey")
    suspend fun prefs(profileId: Long, titleKey: String): PlaybackPrefsEntity?

    @Upsert suspend fun savePrefs(row: PlaybackPrefsEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addToList(row: WatchlistEntity)

    @Query("DELETE FROM watchlist WHERE profileId = :profileId AND titleKey = :titleKey")
    suspend fun removeFromList(profileId: Long, titleKey: String)

    @Query("SELECT titleKey FROM watchlist WHERE profileId = :profileId")
    fun observeListKeys(profileId: Long): Flow<List<String>>
}

@Dao
interface CatalogDao {
    @Query("SELECT * FROM stremio_catalog WHERE sourceId = :sourceId AND type = :type AND catalogId = :catalogId ORDER BY position")
    suspend fun items(sourceId: String, type: String, catalogId: String): List<CatalogItemEntity>

    @Query("DELETE FROM stremio_catalog WHERE sourceId = :sourceId AND type = :type AND catalogId = :catalogId")
    suspend fun clear(sourceId: String, type: String, catalogId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(rows: List<CatalogItemEntity>)

    @Query("DELETE FROM stremio_catalog WHERE sourceId = :sourceId")
    suspend fun deleteSource(sourceId: String)
}
