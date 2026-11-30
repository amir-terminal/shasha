package app.shasha.tv.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        SourceEntity::class, ChannelEntity::class, VodEntity::class, GuideChannelEntity::class,
        ProgrammeEntity::class, AddonEntity::class, ProfileEntity::class, FollowedTeamEntity::class,
    ],
    version = 1,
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
