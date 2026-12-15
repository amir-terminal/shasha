package app.shasha.tv.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        SourceEntity::class, ChannelEntity::class, VodEntity::class, GuideChannelEntity::class,
        ProgrammeEntity::class, AddonEntity::class, ProfileEntity::class, FollowedTeamEntity::class,
        FavouriteEntity::class, ChannelHistoryEntity::class, StreamStatsEntity::class,
        ReminderEntity::class, ReplayProgressEntity::class, SavedProgrammeEntity::class,
        WatchProgressEntity::class, PlaybackPrefsEntity::class, WatchlistEntity::class, CatalogItemEntity::class,
        FavouriteListEntity::class, FavouriteListItemEntity::class, RecentSearchEntity::class, FollowedCompetitionEntity::class, WatchedGameEntity::class,
    ],
    version = 12,
    exportSchema = true,
)
abstract class ShashaDatabase : RoomDatabase() {
    abstract fun sources(): SourceDao
    abstract fun channels(): ChannelDao
    abstract fun vod(): VodDao
    abstract fun guide(): GuideDao
    abstract fun addons(): AddonDao
    abstract fun profiles(): ProfileDao
    abstract fun teams(): TeamDao
    abstract fun live(): LiveDao
    abstract fun replay(): ReplayDao
    abstract fun library(): VodLibraryDao
    abstract fun watch(): WatchDao
    abstract fun catalogs(): CatalogDao
    abstract fun search(): SearchDao
    abstract fun myList(): MyListDao
}

/** 1 → 2 (milestone 4): profile owner, language, channel group, age limit, last used. Keeps all data. */
val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE profiles ADD COLUMN owner INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE profiles ADD COLUMN language TEXT")
        db.execSQL("ALTER TABLE profiles ADD COLUMN channelGroup TEXT")
        db.execSQL("ALTER TABLE profiles ADD COLUMN ageLimit TEXT NOT NULL DEFAULT 'AGE_12'")
        db.execSQL("ALTER TABLE profiles ADD COLUMN lastUsedMs INTEGER")
        // Onboarding put the owner first.
        db.execSQL("UPDATE profiles SET owner = 1 WHERE id = (SELECT id FROM profiles ORDER BY position, id LIMIT 1)")
        db.execSQL("UPDATE profiles SET startScreen = 'CHANNEL_GROUP', channelGroup = 'Kids' WHERE startScreen = 'KIDS_CHANNELS'")
    }
}

/**
 * 2 → 3 (milestone 5): merged channel list (merge key, primary row, number, order), favourites, channel
 * history and stream stats. Keeps all data; `ChannelIndexer` fills the new channel columns on first use.
 */
val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE channels ADD COLUMN mergeKey TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE channels ADD COLUMN isPrimary INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE channels ADD COLUMN displayNumber INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE channels ADD COLUMN ordinal INTEGER NOT NULL DEFAULT 0")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_staged_isPrimary_groupName_displayNumber` ON `channels` (`staged`, `isPrimary`, `groupName`, `displayNumber`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_mergeKey` ON `channels` (`mergeKey`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_displayNumber` ON `channels` (`displayNumber`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_programmes_channelId_startMs` ON `programmes` (`channelId`, `startMs`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `favourites` (`profileId` INTEGER NOT NULL, `channelKey` TEXT NOT NULL, `addedAtMs` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `channelKey`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `channel_history` (`profileId` INTEGER NOT NULL, `channelKey` TEXT NOT NULL, `watchedAtMs` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `channelKey`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_channel_history_profileId_watchedAtMs` ON `channel_history` (`profileId`, `watchedAtMs`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `stream_stats` (`key` TEXT NOT NULL, `successes` INTEGER NOT NULL, `failures` INTEGER NOT NULL, `startupMsTotal` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`key`))")
    }
}

/**
 * 3 → 4 (milestone 6): guide match and archive per channel, Xtream server time zone, reminders, replay
 * progress and saved programmes. Keeps all data; numbers are cleared so `ChannelIndexer` runs again and
 * fills the new columns.
 */
val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sources ADD COLUMN serverTimezone TEXT")
        db.execSQL("ALTER TABLE channels ADD COLUMN epgId TEXT")
        db.execSQL("ALTER TABLE channels ADD COLUMN archiveDays INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE channels SET displayNumber = 0")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_staged_isPrimary_archiveDays` ON `channels` (`staged`, `isPrimary`, `archiveDays`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `reminders` (`profileId` INTEGER NOT NULL, `channelKey` TEXT NOT NULL, `startMs` INTEGER NOT NULL, `stopMs` INTEGER NOT NULL, `title` TEXT NOT NULL, `channelName` TEXT NOT NULL, `notified` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`profileId`, `channelKey`, `startMs`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_startMs` ON `reminders` (`startMs`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `replay_progress` (`profileId` INTEGER NOT NULL, `channelKey` TEXT NOT NULL, `startMs` INTEGER NOT NULL, `positionMs` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `channelKey`, `startMs`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `saved_programmes` (`profileId` INTEGER NOT NULL, `channelKey` TEXT NOT NULL, `startMs` INTEGER NOT NULL, `stopMs` INTEGER NOT NULL, `title` TEXT NOT NULL, `channelName` TEXT NOT NULL, `addedAtMs` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `channelKey`, `startMs`))")
    }
}

/**
 * 4 → 5 (milestone 7): library columns on `vod` (added date, quality, merge key, primary row), watch
 * progress, playback choices per series, My list titles and the Stremio catalog cache. Keeps all data;
 * `VodRepository` fills the merge keys of existing rows on first use. Added dates arrive with the next sync.
 */
val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE vod ADD COLUMN addedAt INTEGER")
        db.execSQL("ALTER TABLE vod ADD COLUMN quality INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE vod ADD COLUMN mergeKey TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE vod ADD COLUMN isPrimary INTEGER NOT NULL DEFAULT 1")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_vod_mergeKey` ON `vod` (`mergeKey`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_vod_staged_isPrimary_type_addedAt` ON `vod` (`staged`, `isPrimary`, `type`, `addedAt`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_vod_tmdbId` ON `vod` (`tmdbId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `watch_progress` (`profileId` INTEGER NOT NULL, `itemKey` TEXT NOT NULL, `titleKey` TEXT NOT NULL, `type` TEXT NOT NULL, `title` TEXT NOT NULL, `season` INTEGER, `episode` INTEGER, `episodeTitle` TEXT, `poster` TEXT, `backdrop` TEXT, `sourceKind` TEXT, `ref` TEXT NOT NULL, `positionMs` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, `queued` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`profileId`, `itemKey`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_watch_progress_profileId_updatedAtMs` ON `watch_progress` (`profileId`, `updatedAtMs`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_watch_progress_profileId_titleKey` ON `watch_progress` (`profileId`, `titleKey`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `playback_prefs` (`profileId` INTEGER NOT NULL, `titleKey` TEXT NOT NULL, `audioLang` TEXT, `subLang` TEXT, `subOff` INTEGER NOT NULL, `subOffsetMs` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `titleKey`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `watchlist` (`profileId` INTEGER NOT NULL, `titleKey` TEXT NOT NULL, `type` TEXT NOT NULL, `title` TEXT NOT NULL, `poster` TEXT, `ref` TEXT NOT NULL, `addedAtMs` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `titleKey`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_watchlist_profileId_addedAtMs` ON `watchlist` (`profileId`, `addedAtMs`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `stremio_catalog` (`sourceId` TEXT NOT NULL, `type` TEXT NOT NULL, `catalogId` TEXT NOT NULL, `metaId` TEXT NOT NULL, `position` INTEGER NOT NULL, `name` TEXT NOT NULL, `poster` TEXT, `background` TEXT, `description` TEXT, `releaseInfo` TEXT, `imdbRating` TEXT, `genres` TEXT NOT NULL, `fetchedAtMs` INTEGER NOT NULL, PRIMARY KEY(`sourceId`, `type`, `catalogId`, `metaId`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_stremio_catalog_sourceId_type_catalogId_position` ON `stremio_catalog` (`sourceId`, `type`, `catalogId`, `position`)")
    }
}

/**
 * 8 → 9 (milestone 8): search keys (filled with lower() until the next sync writes the folded key),
 * favourite order, favourite lists and recent searches.
 */
val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE channels ADD COLUMN searchKey TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE vod ADD COLUMN searchKey TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE programmes ADD COLUMN searchKey TEXT NOT NULL DEFAULT ''")
        db.execSQL("UPDATE channels SET searchKey = lower(name)")
        db.execSQL("UPDATE vod SET searchKey = lower(title)")
        db.execSQL("UPDATE programmes SET searchKey = lower(title)")
        db.execSQL("ALTER TABLE favourites ADD COLUMN position INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE favourites SET position = (SELECT COUNT(*) FROM favourites f WHERE f.profileId = favourites.profileId AND f.addedAtMs < favourites.addedAtMs)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `favourite_lists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` INTEGER NOT NULL, `name` TEXT NOT NULL, `position` INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_favourite_lists_profileId` ON `favourite_lists` (`profileId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `favourite_list_items` (`listId` INTEGER NOT NULL, `channelKey` TEXT NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`listId`, `channelKey`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `recent_searches` (`profileId` INTEGER NOT NULL, `text` TEXT NOT NULL, `searchedAtMs` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `text`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_recent_searches_profileId_searchedAtMs` ON `recent_searches` (`profileId`, `searchedAtMs`)")
    }
}

/** 9 → 10 (M9, 1.6): followed leagues and tournaments; alerts and pin per followed team. */
val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE followed_teams ADD COLUMN alerts INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE followed_teams ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
        db.execSQL("CREATE TABLE IF NOT EXISTS `followed_competitions` (`profileId` INTEGER NOT NULL, `competitionId` TEXT NOT NULL, `name` TEXT NOT NULL, `mode` TEXT NOT NULL, `alerts` INTEGER NOT NULL, `addedAtMs` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `competitionId`))")
    }
}

/** 10 → 11 (Team page): alert level per followed team, and the games each profile watched. */
val MIGRATION_10_11 = object : androidx.room.migration.Migration(10, 11) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE followed_teams ADD COLUMN alertLevel TEXT NOT NULL DEFAULT 'GOALS'")
        db.execSQL("UPDATE followed_teams SET alertLevel = 'OFF' WHERE alerts = 0")
        db.execSQL("CREATE TABLE IF NOT EXISTS `watched_games` (`profileId` INTEGER NOT NULL, `gameId` TEXT NOT NULL, `homeId` TEXT NOT NULL, `awayId` TEXT NOT NULL, `kickoffMs` INTEGER NOT NULL, `watchedAtMs` INTEGER NOT NULL, PRIMARY KEY(`profileId`, `gameId`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_watched_games_profileId_kickoffMs` ON `watched_games` (`profileId`, `kickoffMs`)")
    }
}

/** 11 → 12 (Edit Home): each profile's row order, row modes and hero switches. */
val MIGRATION_11_12 = object : androidx.room.migration.Migration(11, 12) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE profiles ADD COLUMN homeLayout TEXT")
    }
}

/** 6 → 7: how often each channel is watched, for Home's "Your channels". */
/** 7 → 8: real watching time and the days a channel was watched (Most watched channels). */
val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE channel_history ADD COLUMN watchedMs INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE channel_history ADD COLUMN lastDay INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE channel_history ADD COLUMN dayBits INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE channel_history ADD COLUMN plays INTEGER NOT NULL DEFAULT 1")
    }
}

/** 5 → 6: what each profile watches most (orders Home's chapters) and whether Home may suggest changes. */
val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE profiles ADD COLUMN interests TEXT")
        db.execSQL("ALTER TABLE profiles ADD COLUMN homeSuggest INTEGER NOT NULL DEFAULT 1")
    }
}
