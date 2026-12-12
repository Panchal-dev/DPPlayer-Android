package org.dpplayer.android.core.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        HistoryEntity::class,
        FilePlaybackStateEntity::class,
        BookmarkEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        AudioFxEntity::class,
        TrashItemEntity::class,
        PrivateItemEntity::class,
        NetworkConnectionEntity::class,
        RecentStreamEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class DPDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao
    abstract fun fileStateDao(): FileStateDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun audioFxDao(): AudioFxDao
    abstract fun trashDao(): TrashDao
    abstract fun privateVaultDao(): PrivateVaultDao
    abstract fun networkDao(): NetworkDao

    companion object {
        private const val DB_NAME = "dp_player_v3.db"

        fun create(context: Context): DPDatabase = Room.databaseBuilder(
            context.applicationContext,
            DPDatabase::class.java,
            DB_NAME,
        )
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }
}
