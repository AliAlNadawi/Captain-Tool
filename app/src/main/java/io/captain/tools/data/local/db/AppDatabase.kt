package io.captain.tools.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [VideoInteractionEntity::class, UserStatsEntity::class, FolderCacheEntity::class], version = 13, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    
    abstract fun videoInteractionDao(): VideoInteractionDao
    abstract fun userStatsDao(): UserStatsDao
    abstract fun folderCacheDao(): FolderCacheDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "z_database"
                )
                .fallbackToDestructiveMigration() // Reset DB for version upgrade
                .build().also { instance = it }
            }
        }
    }
}
