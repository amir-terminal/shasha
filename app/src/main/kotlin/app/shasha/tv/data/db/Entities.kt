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
    /** Xtream `server_info.timezone`; catch-up links are written in this zone (VERIFY). */
    val serverTimezone: String? = null,
)

@Entity(
    tableName = "channels",
    indices = [
        Index("sourceId", "staged"), Index("groupName"), Index("tvgId"), Index("key"),
        Index("staged", "isPrimary", "groupName", "displayNumber"), Index("mergeKey"), Index("displayNumber"),
        Index("staged", "isPrimary", "archiveDays"),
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
    /** Guide channel id matched by `ChannelIndexer` (core ChannelMatcher), shared by merged rows. */
    val epgId: String? = null,
    /** Days of replay for the merged channel (largest supported archive of its rows); set by the indexer. */
    @ColumnInfo(defaultValue = "0") val archiveDays: Int = 0,
    /** core SearchIndex.key of [name] (Search, 03-05). */
    @ColumnInfo(defaultValue = "") val searchKey: String = "",
)

@Entity(
    tableName = "vod",
    indices = [
        Index("sourceId", "staged"), Index("type", "title"), Index("imdbId"), Index("groupName"), Index("mergeKey"),
        Index("staged", "isPrimary", "type", "addedAt"), Index("tmdbId"),
    ],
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
    /** When the provider added it (ms); null when unknown. */
    val addedAt: Long? = null,
    /** Best core Quality rank of its streams or title (4 = 4K). */
    @ColumnInfo(defaultValue = "0") val quality: Int = 0,
    /** core TitleKeys.mergeKey: rows with the same key are one title in the library. */
    @ColumnInfo(defaultValue = "") val mergeKey: String = "",
    /** The row that stands for its merge key in grids (one per type and key). */
    @ColumnInfo(defaultValue = "1") val isPrimary: Boolean = true,
    /** core SearchIndex.key of [title] (Search, 03-05). */
    @ColumnInfo(defaultValue = "") val searchKey: String = "",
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
    /** core SearchIndex.key of [title] (Search, 03-05). */
    @ColumnInfo(defaultValue = "") val searchKey: String = "",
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
    /** What this profile watches most, in order: [app.shasha.core.service.Interest] names, comma-separated. */
    val interests: String? = null,
    /** Home may suggest moving a chapter up when viewing disagrees with [interests]; it never reorders on its own. */
    @ColumnInfo(defaultValue = "1") val homeSuggest: Boolean = true,
    /** 10.5 Edit Home: row order and modes and the hero switches ([app.shasha.core.service.HomeLayout.encode]); null = Home's own. */
    val homeLayout: String? = null,
) {
    val start: StartScreen get() = runCatching { StartScreen.valueOf(startScreen) }.getOrDefault(StartScreen.HOME)
}

@Entity(tableName = "followed_teams", primaryKeys = ["profileId", "teamId"])
data class FollowedTeamEntity(
    val profileId: Long,
    val teamId: String,
    val name: String,
    val competition: String?,
    /** Goal alerts for this team (1.6 › Hold OK). */
    @ColumnInfo(defaultValue = "1") val alerts: Boolean = true,
    /** A pinned team always wins the hero (10.3 / 10.5); at most one per profile. */
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false,
    /** Team page alerts: GOALS, FULL_TIME or OFF ([alerts] is false only for OFF). */
    @ColumnInfo(defaultValue = "GOALS") val alertLevel: String = "GOALS",
)

/** A game the profile watched (a channel played from a game), for the Team page's "You watched". */
@Entity(tableName = "watched_games", primaryKeys = ["profileId", "gameId"], indices = [Index(value = ["profileId", "kickoffMs"])])
data class WatchedGameEntity(
    val profileId: Long,
    val gameId: String,
    val homeId: String,
    val awayId: String,
    val kickoffMs: Long,
    val watchedAtMs: Long,
)

/** A followed league or tournament (1.6): [competitionId] as in games (`af:39`), with its mode and alerts. */
@Entity(tableName = "followed_competitions", primaryKeys = ["profileId", "competitionId"])
data class FollowedCompetitionEntity(
    val profileId: Long,
    val competitionId: String,
    val name: String,
    /** A `FollowMode` name: ALL, BIG_ONLY or MY_TEAMS. */
    val mode: String,
    val alerts: Boolean = true,
    val addedAtMs: Long = 0,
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
    /** Order chosen in My list › Favourite channels (Hold OK › Move); new favourites go last. */
    @ColumnInfo(defaultValue = "0") val position: Int = 0,
)

/** A named list of favourite channels (My list: Football, News, Kids…), per profile. */
@Entity(tableName = "favourite_lists", indices = [Index("profileId")])
data class FavouriteListEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val name: String,
    val position: Int,
)

/** A channel in a [FavouriteListEntity], by merge key like favourites. */
@Entity(tableName = "favourite_list_items", primaryKeys = ["listId", "channelKey"])
data class FavouriteListItemEntity(
    val listId: Long,
    val channelKey: String,
    val position: Int,
)

/** Recent searches of a profile (Search › Recent), newest first. */
@Entity(tableName = "recent_searches", primaryKeys = ["profileId", "text"], indices = [Index("profileId", "searchedAtMs")])
data class RecentSearchEntity(
    val profileId: Long,
    val text: String,
    val searchedAtMs: Long,
)

/** Live channels a profile watched; the newest is the last channel, the one before it the previous. */
@Entity(tableName = "channel_history", primaryKeys = ["profileId", "channelKey"], indices = [Index("profileId", "watchedAtMs")])
data class ChannelHistoryEntity(
    val profileId: Long,
    val channelKey: String,
    val watchedAtMs: Long,
    /** How many times it was tuned to. */
    @ColumnInfo(defaultValue = "1") val plays: Int = 1,
    /** Time really watched (a minute is credited after each minute of play), for Most watched channels. */
    @ColumnInfo(defaultValue = "0") val watchedMs: Long = 0,
    /** [app.shasha.core.service.ChannelHabit]: the last counted day and the days before it, as bits. */
    @ColumnInfo(defaultValue = "0") val lastDay: Long = 0,
    @ColumnInfo(defaultValue = "0") val dayBits: Long = 0,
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

/** A programme a profile asked to be reminded of (Blue in the TV guide). Removed once it has ended. */
@Entity(tableName = "reminders", primaryKeys = ["profileId", "channelKey", "startMs"], indices = [Index("startMs")])
data class ReminderEntity(
    val profileId: Long,
    val channelKey: String,
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val channelName: String,
    @ColumnInfo(defaultValue = "0") val notified: Boolean = false,
)

/** How far a profile got in a replayed programme (Catch-up "Watched" / "n % watched"). */
@Entity(tableName = "replay_progress", primaryKeys = ["profileId", "channelKey", "startMs"])
data class ReplayProgressEntity(
    val profileId: Long,
    val channelKey: String,
    val startMs: Long,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long,
)

/** A past programme saved to My list from Catch-up (shown by My list in milestone 8). */
@Entity(tableName = "saved_programmes", primaryKeys = ["profileId", "channelKey", "startMs"])
data class SavedProgrammeEntity(
    val profileId: Long,
    val channelKey: String,
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val channelName: String,
    val addedAtMs: Long,
)
