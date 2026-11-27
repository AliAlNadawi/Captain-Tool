package io.captain.tools.core.video

import android.content.Context
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * High-Performance Video Warm-up Manager.
 * Pre-fetches the latest video list and prepares the first player instance 
 * to ensure zero-lag transition to Reels mode.
 */
object VideoWarmupManager {
    private var cachedVideoPaths = listOf<String>()
    private var preloadedPlayer: ExoPlayer? = null
    
    /**
     * Warms up the video engine by fetching the list and preparing the first player.
     */
    suspend fun warmUp(context: Context) = withContext(Dispatchers.IO) {
        val paths = fetchLatestVideos(context)
        cachedVideoPaths = paths
        
        if (paths.isNotEmpty()) {
            withContext(Dispatchers.Main) {
                preparePlayer(context, paths[0])
            }
        }
    }

    private fun fetchLatestVideos(context: Context): List<String> {
        val paths = mutableListOf<String>()
        val projection = arrayOf(MediaStore.Video.Media.DATA)
        val sortOrder = "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
        
        try {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection, null, null, sortOrder
            )?.use { cursor ->
                val dataIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)
                while (cursor.moveToNext()) {
                    val path = cursor.getString(dataIdx)
                    if (path != null && File(path).exists()) {
                        paths.add(path)
                    }
                    if (paths.size >= 50) break // Limit cache size
                }
            }
        } catch (e: Exception) {
            io.captain.tools.util.ZLog.e("VideoWarmupManager: Failed getting video list", e)
        }
        return paths
    }

    private fun preparePlayer(context: Context, path: String) {
        if (preloadedPlayer == null) {
            preloadedPlayer = ExoPlayer.Builder(context.applicationContext).build().apply {
                playWhenReady = false
                setMediaItem(MediaItem.fromUri(path))
                prepare()
            }
        }
    }

    fun getCachedPaths(): List<String> = cachedVideoPaths

    /**
     * Returns the preloaded player and clears the reference.
     * The caller (Reels Activity) takes ownership of this player.
     */
    fun consumePreloadedPlayer(): ExoPlayer? {
        val p = preloadedPlayer
        preloadedPlayer = null
        return p
    }

    fun release() {
        preloadedPlayer?.release()
        preloadedPlayer = null
        cachedVideoPaths = emptyList()
    }
}
