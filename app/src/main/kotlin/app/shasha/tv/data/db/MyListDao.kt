package app.shasha.tv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** A named favourites list with how many channels it holds (My list › Favourite channels chips). */
data class FavouriteListRow(val id: Long, val name: String, val position: Int, val count: Int)

/** My list (03-06): ordered favourites, favourite lists, watchlist, history and their clean-up. */
@Dao
interface MyListDao {
    // ---- Favourites in the profile's order

    @Query("SELECT channelKey FROM favourites WHERE profileId = :profileId ORDER BY position, addedAtMs")
    fun favourites(profileId: Long): Flow<List<String>>

    @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM favourites WHERE profileId = :profileId")
    suspend fun nextFavouritePosition(profileId: Long): Int

    @Query("UPDATE favourites SET position = :position WHERE profileId = :profileId AND channelKey = :key")
    suspend fun setFavouritePosition(profileId: Long, key: String, position: Int)

    @Transaction
    suspend fun orderFavourites(profileId: Long, keys: List<String>) {
        keys.forEachIndexed { i, k -> setFavouritePosition(profileId, k, i) }
    }

    @Query("DELETE FROM favourite_list_items WHERE channelKey = :key AND listId IN (SELECT id FROM favourite_lists WHERE profileId = :profileId)")
    suspend fun removeFromAllLists(profileId: Long, key: String)

    // ---- Named lists

    @Query(
        """SELECT l.id, l.name, l.position, (SELECT COUNT(*) FROM favourite_list_items i WHERE i.listId = l.id) AS count
           FROM favourite_lists l WHERE l.profileId = :profileId ORDER BY l.position, l.id""",
    )
    fun lists(profileId: Long): Flow<List<FavouriteListRow>>

    @Insert suspend fun insertList(row: FavouriteListEntity): Long

    @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM favourite_lists WHERE profileId = :profileId")
    suspend fun nextListPosition(profileId: Long): Int

    @Query("DELETE FROM favourite_list_items WHERE listId = :listId")
    suspend fun clearListItems(listId: Long)

    @Query("DELETE FROM favourite_lists WHERE id = :listId")
    suspend fun deleteListRow(listId: Long)

    @Transaction
    suspend fun deleteList(listId: Long) { clearListItems(listId); deleteListRow(listId) }

    @Query("SELECT channelKey FROM favourite_list_items WHERE listId = :listId ORDER BY position")
    fun listItems(listId: Long): Flow<List<String>>

    @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM favourite_list_items WHERE listId = :listId")
    suspend fun nextItemPosition(listId: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addItem(row: FavouriteListItemEntity)

    @Query("DELETE FROM favourite_list_items WHERE listId = :listId AND channelKey = :key")
    suspend fun removeItem(listId: Long, key: String)

    @Query("UPDATE favourite_list_items SET position = :position WHERE listId = :listId AND channelKey = :key")
    suspend fun setItemPosition(listId: Long, key: String, position: Int)

    @Transaction
    suspend fun orderList(listId: Long, keys: List<String>) {
        keys.forEachIndexed { i, k -> setItemPosition(listId, k, i) }
    }

    @Query("SELECT listId FROM favourite_list_items WHERE channelKey = :key AND listId IN (SELECT id FROM favourite_lists WHERE profileId = :profileId)")
    fun listsOf(profileId: Long, key: String): Flow<List<Long>>

    @Query("DELETE FROM favourite_list_items WHERE listId IN (SELECT id FROM favourite_lists WHERE profileId = :profileId)")
    suspend fun clearAllListItems(profileId: Long)

    @Query("DELETE FROM favourite_lists WHERE profileId = :profileId")
    suspend fun clearAllLists(profileId: Long)

    @Transaction
    suspend fun clearProfile(profileId: Long) { clearAllListItems(profileId); clearAllLists(profileId) }

    // ---- Watchlist

    @Query("SELECT * FROM watchlist WHERE profileId = :profileId ORDER BY addedAtMs DESC")
    fun watchlist(profileId: Long): Flow<List<WatchlistEntity>>

    @Query("DELETE FROM watchlist WHERE profileId = :profileId")
    suspend fun clearWatchlist(profileId: Long)

    @Query("DELETE FROM saved_programmes WHERE profileId = :profileId")
    suspend fun clearSaved(profileId: Long)

    // ---- Continue watching: the unfinished and queued entries (finished ones stay as "watched")

    @Query(
        """DELETE FROM watch_progress WHERE profileId = :profileId AND titleKey = :titleKey
           AND (queued = 1 OR durationMs <= 0 OR positionMs < durationMs * 0.9)""",
    )
    suspend fun dropContinue(profileId: Long, titleKey: String)

    @Query("DELETE FROM watch_progress WHERE profileId = :profileId AND (queued = 1 OR durationMs <= 0 OR positionMs < durationMs * 0.9)")
    suspend fun dropAllContinue(profileId: Long)

    // ---- History

    @Query("SELECT * FROM channel_history WHERE profileId = :profileId ORDER BY watchedAtMs DESC LIMIT :limit")
    fun channelHistory(profileId: Long, limit: Int): Flow<List<ChannelHistoryEntity>>

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId AND (positionMs > 0 OR queued = 0) ORDER BY updatedAtMs DESC LIMIT :limit")
    fun watchHistory(profileId: Long, limit: Int): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM replay_progress WHERE profileId = :profileId ORDER BY updatedAtMs DESC LIMIT :limit")
    fun replayHistory(profileId: Long, limit: Int): Flow<List<ReplayProgressEntity>>

    @Query("DELETE FROM channel_history WHERE profileId = :profileId AND channelKey = :key")
    suspend fun forgetChannel(profileId: Long, key: String)

    @Query("DELETE FROM watch_progress WHERE profileId = :profileId AND itemKey = :itemKey")
    suspend fun forgetItem(profileId: Long, itemKey: String)

    @Query("DELETE FROM replay_progress WHERE profileId = :profileId AND channelKey = :key AND startMs = :startMs")
    suspend fun forgetReplay(profileId: Long, key: String, startMs: Long)

    @Query("DELETE FROM channel_history WHERE profileId = :profileId")
    suspend fun clearChannelHistory(profileId: Long)

    @Query("DELETE FROM watch_progress WHERE profileId = :profileId")
    suspend fun clearWatchHistory(profileId: Long)

    @Query("DELETE FROM replay_progress WHERE profileId = :profileId")
    suspend fun clearReplayHistory(profileId: Long)

    @Transaction
    suspend fun clearHistory(profileId: Long) { clearChannelHistory(profileId); clearWatchHistory(profileId); clearReplayHistory(profileId) }

    @Query("DELETE FROM reminders WHERE profileId = :profileId")
    suspend fun clearReminders(profileId: Long)
}
