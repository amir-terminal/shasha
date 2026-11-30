package app.shasha.tv.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        SourceEntity::class, ChannelEntity::class, VodEntity::class, GuideChannelEntity::class,
        ProgrammeEntity::class, AddonEntity::class, ProfileEntity::class, FollowedTeamEntity::class,
    ],
    version = 2,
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
