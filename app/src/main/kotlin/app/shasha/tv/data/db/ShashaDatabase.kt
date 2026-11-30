package app.shasha.tv.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        SourceEntity::class, ChannelEntity::class, VodEntity::class, GuideChannelEntity::class,
        ProgrammeEntity::class, AddonEntity::class, ProfileEntity::class, FollowedTeamEntity::class,
        FavouriteEntity::class, ChannelHistoryEntity::class, StreamStatsEntity::class,
        ReminderEntity::class, ReplayProgressEntity::class, SavedProgrammeEntity::class,
    ],
    version = 4,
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
