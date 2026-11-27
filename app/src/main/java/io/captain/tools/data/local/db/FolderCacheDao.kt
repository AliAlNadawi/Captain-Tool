package io.captain.tools.data.local.db

import androidx.room.*

@Dao
interface FolderCacheDao {
    @Query("SELECT * FROM folder_cache WHERE path = :path LIMIT 1")
    suspend fun getFolderCache(path: String): FolderCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolderCache(cache: FolderCacheEntity)

    @Query("DELETE FROM folder_cache WHERE path = :path")
    suspend fun deleteFolderCache(path: String)

    @Query("DELETE FROM folder_cache WHERE cachedAt < :expiryTime")
    suspend fun clearOldCache(expiryTime: Long)
}
