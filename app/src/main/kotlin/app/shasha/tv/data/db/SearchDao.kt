package app.shasha.tv.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Search › Recent (03-05): the profile's last searches, newest first. */
@Dao
interface SearchDao {
    @Query("SELECT text FROM recent_searches WHERE profileId = :profileId ORDER BY searchedAtMs DESC LIMIT :limit")
    fun recent(profileId: Long, limit: Int): Flow<List<String>>

    @Upsert
    suspend fun put(row: RecentSearchEntity)

    @Query("DELETE FROM recent_searches WHERE profileId = :profileId AND text NOT IN (SELECT text FROM recent_searches WHERE profileId = :profileId ORDER BY searchedAtMs DESC LIMIT :keep)")
    suspend fun trim(profileId: Long, keep: Int)

    @Transaction
    suspend fun remember(profileId: Long, text: String, atMs: Long, keep: Int) {
        put(RecentSearchEntity(profileId, text, atMs))
        trim(profileId, keep)
    }

    @Query("DELETE FROM recent_searches WHERE profileId = :profileId")
    suspend fun clear(profileId: Long)
}
