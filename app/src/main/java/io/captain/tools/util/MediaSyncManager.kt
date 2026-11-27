package io.captain.tools.util

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import io.captain.tools.util.ZLog
import java.io.File
import java.io.RandomAccessFile
import java.security.SecureRandom

/**
 * Expert-level manager to synchronize app actions with the Android system MediaStore.
 * Ensures that deleted or hidden files do not leave "ghost" thumbnails in other apps.
 */
object MediaSyncManager {

    /**
     * Removes a file entry from the system MediaStore.
     */
    fun removeFromFileSystem(context: Context, path: String) {
        try {
            val contentResolver = context.contentResolver
            
            // Try to find and delete from Images
            contentResolver.delete(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                "${MediaStore.MediaColumns.DATA} = ?",
                arrayOf(path)
            )

            // Try to find and delete from Video
            contentResolver.delete(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                "${MediaStore.MediaColumns.DATA} = ?",
                arrayOf(path)
            )
            
            ZLog.d("Synced MediaStore deletion for: $path")
        } catch (e: Exception) {
            ZLog.e("Failed to sync MediaStore deletion", e)
        }
    }

    /**
     * Scans a file to make it visible in the MediaStore (useful after restoring from Vault).
     */
    fun scanFile(context: Context, path: String) {
        android.media.MediaScannerConnection.scanFile(
            context,
            arrayOf(path),
            null
        ) { _, uri ->
            ZLog.d("Scanned file into MediaStore: $path -> $uri")
        }
    }

    /**
     * Expert-level secure deletion (Shredding).
     * Overwrites file data with random bits to prevent recovery.
     */
    fun secureDelete(file: File): Boolean {
        return try {
            if (!file.exists() || file.isDirectory) return file.delete()

            val length = file.length()
            val random = SecureRandom()
            val buffer = ByteArray(64 * 1024) // 64KB buffer

            RandomAccessFile(file, "rws").use { raf ->
                var pos = 0L
                while (pos < length) {
                    random.nextBytes(buffer)
                    val toWrite = if (length - pos < buffer.size) (length - pos).toInt() else buffer.size
                    raf.write(buffer, 0, toWrite)
                    pos += toWrite
                }
            }
            file.delete()
        } catch (e: Exception) {
            ZLog.e("Shredding failed", e)
            file.delete() // Fallback to normal delete
        }
    }
}
