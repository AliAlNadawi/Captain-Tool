package io.captain.tools.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import io.captain.tools.core.system.TaskScheduler
import java.io.File
import java.io.FileOutputStream

/**
 * Professional-grade Icon Cache Manager.
 * Optimized for APK modding workflows where many external icons are loaded.
 */
object IconCacheManager {
    private const val CACHE_DIR = "apk_icons"
    private val memoryCache = LruCache<String, Bitmap>(50)

    fun getIcon(context: Context, path: String): Bitmap? {
        val key = getCacheKey(path)
        
        // 1. Memory Cache (Instant)
        memoryCache.get(key)?.let { return it }

        // 2. Disk Cache (Fast)
        val cacheFile = getCacheFile(context, key)
        if (cacheFile.exists()) {
            try {
                val bitmap = BitmapFactory.decodeFile(cacheFile.absolutePath)
                if (bitmap != null) {
                    memoryCache.put(key, bitmap)
                    return bitmap
                }
            } catch (e: Exception) {
                ZLog.e("IconCacheManager: Failed to load from disk: ${e.message}")
            }
        }
        return null
    }

    fun saveIcon(context: Context, path: String, bitmap: Bitmap) {
        val key = getCacheKey(path)
        memoryCache.put(key, bitmap)

        // Save to disk in background
        TaskScheduler.submit(object : TaskScheduler.Task("Save APK Icon Cache", TaskScheduler.Priority.LOW) {
            override fun onExecute() {
                try {
                    val cacheFile = getCacheFile(context, key)
                    FileOutputStream(cacheFile).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                } catch (e: Exception) {
                    ZLog.e("IconCacheManager: Failed to save to disk: ${e.message}")
                }
            }
        })
    }

    private fun getCacheKey(path: String): String {
        val file = File(path)
        val lastMod = if (file.exists()) file.lastModified() else 0L
        return "${path.hashCode()}_$lastMod"
    }

    private fun getCacheFile(context: Context, key: String): File {
        val dir = File(context.cacheDir, CACHE_DIR)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$key.png")
    }
    
    fun clearCache(context: Context) {
        memoryCache.evictAll()
        val dir = File(context.cacheDir, CACHE_DIR)
        if (dir.exists()) dir.deleteRecursively()
    }
}
