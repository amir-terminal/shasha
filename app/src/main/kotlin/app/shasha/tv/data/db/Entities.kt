package app.shasha.tv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Room tables. No secret is stored here: links that embed credentials are sealed with
 * core's SecretTemplate and opened with the values from SecretStore at play time.
 *
 * Rows written by a sync are `staged` until that source's job commits; a failed sync drops the staged
 * rows and keeps the previous ones, so a broken server never empties the channel list.
 */

/** A source the user added. Links and logins live in SecretStore under [SecretKeys.source]. */
@Entity(tableName = "sources")
data class SourceEntity(
    @PrimaryKey val id: String,
    /** core SourceKind name. */
    val kind: String,
    val name: String,
    val position: Int,
    val enabled: Boolean = true,
    /** Host only, for display ("tv.example.com"); never a full link. */
    val displayHost: String? = null,
    val userAgent: String? = null,
    val shiftMinutes: Int = 0,
    val addedAtMs: Long,
    val lastSyncMs: Long? = null,
    val lastOk: Boolean? = null,
    /** Redacted. */
    val lastError: String? = null,
    val liveCount: Int = 0,
    val movieCount: Int = 0,
    val seriesCount: Int = 0,
    val guideChannelCount: Int = 0,
    val addonName: String? = null,
    val accountStatus: String? = null,
    val accountExpiresMs: Long? = null,
    val maxConnections: Int? = null,
    val activeConnections: Int? = null,
    val isTrial: Boolean = false,
)

@Entity(
    tableName = "channels",
    indices = [
        Index("sourceId", "staged"), Index("groupName"), Index("tvgId"), Index("key"),
        Index("staged", "isPrimary", "groupName", "displayNumber"), Index("mergeKey"), Index("displayNumber"),
    ],
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val sourceId: String,
    val staged: Boolean,
    /** Stable across syncs (favourites, history, channel edits). */
    val key: String,
    val position: Int,
    val name: String,
    val groupName: String?,
    val tvgId: String?,
    val tvgName: String?,
    val logo: String?,
    val number: Int?,
    val catchupMode: String?,
    val catchupDays: Int,
    val catchupSource: String?,
    val tvgShiftHours: Double?,
    /** JSON list of StoredStream, links sealed. */
    val streams: String,
    val adult: Boolean,
    val loop: Boolean,
    val language: String?,
    /** Same channel in other sources shares this key (core `LiveIndex.mergeKey`). */
    @ColumnInfo(defaultValue = "") val mergeKey: String = "",
    /** The row shown in lists for its [mergeKey] (first in source order); set by `ChannelIndexer`. */
    @ColumnInfo(defaultValue = "1") val isPrimary: Boolean = true,
    /** Channel number shown and typed in quick zap; shared by merged rows. 0 until indexed. */
    @ColumnInfo(defaultValue = "0") val displayNumber: Int = 0,
    /** Position in the merged list (groups are ordered by their first channel). */
    @ColumnInfo(defaultValue = "0") val ordinal: Int = 0,
)

@Entity(
    tableName = "vod",
    indices = [Index("sourceId", "staged"), Index("type", "title"), Index("imdbId"), Index("groupName")],
)
data class VodEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val sourceId: String,
    val staged: Boolean,
    val itemId: String,
    /** core VodType name. */
    val type: String,
    val title: String,
    val year: Int?,
    val poster: String?,
    val backdrop: String?,
    /** '|' separated. */
    val genres: String,
    val plot: String?,
    val rating: String?,
    val imdbId: String?,
    val tmdbId: String?,
    val groupName: String?,
    val streams: String,
    val adult: Boolean,
    val language: String?,
)

@Entity(tableName = "guide_channels", indices = [Index("guideId", "channelId"), Index("sourceId", "staged")])
data class GuideChannelEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val sourceId: String,
    val guideId: String,
    val staged: Boolean,
    val channelId: String,
    /** '|' separated display names. */
    val names: String,
    val icon: String?,
)

@Entity(
    tableName = "programmes",
    indices = [Index("guideId", "channelId", "startMs"), Index("sourceId", "staged"), Index("stopMs"), Index("channelId", "startMs")],
)
data class ProgrammeEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val sourceId: String,
    val guideId: String,
    val staged: Boolean,
    val channelId: String,
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val subTitle: String?,
    val description: String?,
    val categories: String,
    val season: Int?,
    val episode: Int?,
    val icon: String?,
    val hasArchive: Boolean?,
)

/** The manifest summary of an installed Stremio addon (source kind STREMIO_ADDON). */
@Entity(tableName = "addons")
data class AddonEntity(
    @PrimaryKey val sourceId: String,
    val addonId: String,
    val name: String,
    val version: String,
    val description: String?,
    val logo: String?,
    val types: String,
    val catalogCount: Int,
    val hasStreams: Boolean,
    val hasMeta: Boolean,
    val hasSubtitles: Boolean,
)

/** A person using the TV (01-05, 02-02, 02-03). The PIN hash is in SecretStore, never here. */
@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorIndex: Int,
    val kids: Boolean,
    /** [StartScreen] name. */
    val startScreen: String,
    val pinEnabled: Boolean,
    val position: Int,
    val createdAtMs: Long,
    /** The first profile; it can reset other profiles' PINs and can't be deleted. */
    @ColumnInfo(defaultValue = "0") val owner: Boolean = false,
    /** BCP-47 tag for menus and preferred audio; null = the app's current language. */
    val language: String? = null,
    /** Live TV group opened by [StartScreen.CHANNEL_GROUP]. */
    val channelGroup: String? = null,
    /** [app.shasha.core.service.AgeLimit] name; only used by kids profiles. */
    @ColumnInfo(defaultValue = "AGE_12") val ageLimit: String = "AGE_12",
    val lastUsedMs: Long? = null,
) {
    val start: StartScreen get() = runCatching { StartScreen.valueOf(startScreen) }.getOrDefault(StartScreen.HOME)
}

@Entity(tableName = "followed_teams", primaryKeys = ["profileId", "teamId"])
data class FollowedTeamEntity(
    val profileId: Long,
    val teamId: String,
    val name: String,
    val competition: String?,
)

/**
 * Where a profile opens (02-03). [KIDS_CHANNELS] is only the onboarding chip (01-05): it is saved as
 * [CHANNEL_GROUP] with the group "Kids".
 */
enum class StartScreen { HOME, LAST_CHANNEL, SPORTS, KIDS_CHANNELS, DISCOVER, CHANNEL_GROUP, TV_GUIDE }

/** A favourite live channel of one profile, by merge key so it survives syncs and source changes. */
@Entity(tableName = "favourites", primaryKeys = ["profileId", "channelKey"])
data class FavouriteEntity(
    val profileId: Long,
    val channelKey: String,
    val addedAtMs: Long,
)

/** Live channels a profile watched; the newest is the last channel, the one before it the previous. */
@Entity(tableName = "channel_history", primaryKeys = ["profileId", "channelKey"], indices = [Index("profileId", "watchedAtMs")])
data class ChannelHistoryEntity(
    val profileId: Long,
    val channelKey: String,
    val watchedAtMs: Long,
)

/**
 * How a stream played before, for StreamRanker. [key] is a SHA-256 of the stream's history key, because
 * that key contains the link and Xtream links contain the login.
 */
@Entity(tableName = "stream_stats")
data class StreamStatsEntity(
    @PrimaryKey val key: String,
    val successes: Int,
    val failures: Int,
    val startupMsTotal: Long,
    val updatedAtMs: Long,
)
