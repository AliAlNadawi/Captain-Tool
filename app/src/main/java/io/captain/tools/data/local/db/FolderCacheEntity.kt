package io.captain.tools.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "folder_cache")
data class FolderCacheEntity(
    @PrimaryKey val path: String,
    val size: Long,
    val itemCount: Int,
    val lastModified: Long,
    val cachedAt: Long = System.currentTimeMillis()
)
