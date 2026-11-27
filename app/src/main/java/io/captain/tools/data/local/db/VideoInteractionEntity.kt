package io.captain.tools.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "video_interactions")
data class VideoInteractionEntity(
    @PrimaryKey val videoPath: String,
    val watchCount: Int = 0,
    val loopCount: Int = 0,
    val likeCount: Int = 0,
    val skipCount: Int = 0,
    val lastInteractionTime: Long = System.currentTimeMillis(),
    val addedTimestamp: Long = System.currentTimeMillis()
)
