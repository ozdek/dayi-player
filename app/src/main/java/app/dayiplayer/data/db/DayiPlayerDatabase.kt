package app.dayiplayer.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        PlaylistEntity::class, ChannelEntity::class, ChannelFts::class, FavoriteEntity::class,
        HistoryEntity::class, EpgSourceEntity::class, EpgChannelEntity::class, ProgrammeEntity::class,
        GroupPrefEntity::class, CustomGroupEntity::class, CustomGroupMemberEntity::class,
        MovieEntity::class, FilmGenreEntity::class, SeriesEntity::class, WatchProgressEntity::class, RecordingEntity::class,
        VodMarkEntity::class, VodCopyEntity::class, TitlePrefEntity::class, MetaCacheEntity::class, ProfileEntity::class, KidsGroupEntity::class,
        ChannelLinkEntity::class,
    ],
    version = 18,
    exportSchema = true,
)
abstract class DayiPlayerDatabase : RoomDatabase() {
    abstract fun playlists(): PlaylistDao
    abstract fun channels(): ChannelDao
    abstract fun favorites(): FavoriteDao
    abstract fun history(): HistoryDao
    abstract fun epg(): EpgDao
    abstract fun organise(): OrganiseDao
    abstract fun vod(): VodDao
    abstract fun recordings(): RecordingDao
    abstract fun profiles(): ProfileDao

    companion object {
        fun create(context: Context): DayiPlayerDatabase =
            Room.databaseBuilder(context, DayiPlayerDatabase::class.java, "dayiplayer.db")
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .openHelperFactory(DamageGuard(context.applicationContext))
                .addMigrations(*Migrations.ALL)
                // Only a downgrade (older app over newer data) may start fresh; upgrades always migrate.
                .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                .build()
    }
}
