package io.captain.tools.data.local.db

import androidx.room.*

@Dao
interface VideoInteractionDao {
    @Query("SELECT * FROM video_interactions WHERE videoPath = :path")
    suspend fun getInteraction(path: String): VideoInteractionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(interaction: VideoInteractionEntity)

    @Query("SELECT * FROM video_interactions")
    suspend fun getAllInteractions(): List<VideoInteractionEntity>
    
    @Query("UPDATE video_interactions SET likeCount = likeCount + 1, lastInteractionTime = :time WHERE videoPath = :path")
    suspend fun incrementLike(path: String, time: Long = System.currentTimeMillis())

    @Query("UPDATE video_interactions SET watchCount = watchCount + 1, lastInteractionTime = :time WHERE videoPath = :path")
    suspend fun incrementWatch(path: String, time: Long = System.currentTimeMillis())

    @Query("UPDATE video_interactions SET loopCount = loopCount + 1, lastInteractionTime = :time WHERE videoPath = :path")
    suspend fun incrementLoop(path: String, time: Long = System.currentTimeMillis())

    @Query("UPDATE video_interactions SET skipCount = skipCount + 1, lastInteractionTime = :time WHERE videoPath = :path")
    suspend fun incrementSkip(path: String, time: Long = System.currentTimeMillis())
}
