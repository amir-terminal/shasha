package app.shasha.tv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/*
 * Milestone 7: movies and series. Progress follows the title or episode, never the stream, so Resume
 * works on whichever source plays next (03-04).
 */

/** Where a movie or episode got to, per profile. */
@Entity(
    tableName = "watch_progress",
    primaryKeys = ["profileId", "itemKey"],
    indices = [Index("profileId", "updatedAtMs"), Index("profileId", "titleKey")],
)
data class WatchProgressEntity(
    val profileId: Long,
    /** [titleKey] for a movie, `titleKey#season#episode` for an episode. */
    val itemKey: String,
    /** core TitleKeys.mergeKey of the movie or series. */
    val titleKey: String,
    /** core VodType name. */
    val type: String,
    val title: String,
    val season: Int?,
    val episode: Int?,
    val episodeTitle: String?,
    val poster: String?,
    val backdrop: String?,
    /** core SourceKind name of the stream last played ("XTREAM · MOVIE" badge). */
    val sourceKind: String?,
    /** JSON TitleRef: how to open the title again. */
    val ref: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long,
    /** The next episode, queued when the previous one finished. */
    @ColumnInfo(defaultValue = "0") val queued: Boolean = false,
)

/** Audio and subtitle choices remembered per series (or movie), per profile (05-03). */
@Entity(tableName = "playback_prefs", primaryKeys = ["profileId", "titleKey"])
data class PlaybackPrefsEntity(
    val profileId: Long,
    val titleKey: String,
    val audioLang: String?,
    val subLang: String?,
    val subOff: Boolean,
    /** Manual sync, positive = later. */
    val subOffsetMs: Long,
)

/** "+ My list" (titles). Channels and programmes have their own tables. */
@Entity(tableName = "watchlist", primaryKeys = ["profileId", "titleKey"], indices = [Index("profileId", "addedAtMs")])
data class WatchlistEntity(
    val profileId: Long,
    val titleKey: String,
    val type: String,
    val title: String,
    val poster: String?,
    val ref: String,
    val addedAtMs: Long,
)

/**
 * The first [app.shasha.core.service.CatalogPaging.CACHE_LIMIT] titles of each Stremio catalog, in the
 * addon's order: Discover opens instantly and offline. Later pages are loaded live.
 */
@Entity(
    tableName = "stremio_catalog",
    primaryKeys = ["sourceId", "type", "catalogId", "metaId"],
    indices = [Index("sourceId", "type", "catalogId", "position")],
)
data class CatalogItemEntity(
    val sourceId: String,
    val type: String,
    val catalogId: String,
    val metaId: String,
    val position: Int,
    val name: String,
    val poster: String?,
    val background: String?,
    val description: String?,
    val releaseInfo: String?,
    val imdbRating: String?,
    /** '|' separated. */
    val genres: String,
    val fetchedAtMs: Long,
)
