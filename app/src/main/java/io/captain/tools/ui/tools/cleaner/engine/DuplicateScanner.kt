package io.captain.tools.ui.tools.cleaner.engine

import android.os.Environment
import io.captain.tools.ui.tools.cleaner.model.JunkItem
import io.captain.tools.ui.tools.cleaner.model.JunkType
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

object DuplicateScanner {

    private val MEDIA_DIRS = listOf(
        Environment.DIRECTORY_DCIM,
        Environment.DIRECTORY_PICTURES,
        Environment.DIRECTORY_DOWNLOADS,
        Environment.DIRECTORY_MOVIES,
        Environment.DIRECTORY_MUSIC,
        "WhatsApp/Media/WhatsApp Images",
        "WhatsApp/Media/WhatsApp Video",
        "Telegram"
    )

    fun scan(isCancelled: () -> Boolean, onDuplicateFound: (JunkItem) -> Unit) {
        val root = Environment.getExternalStorageDirectory()
        val fileMap = mutableMapOf<Long, MutableList<File>>()

        // Step 1: Collect files across entire storage, excluding sensitive Android/data
        collectFilesGlobal(root, fileMap, isCancelled)

        // Step 2: Hash files with same size
        for ((size, files) in fileMap) {
            if (isCancelled()) return
            if (size < 1024 * 1) continue // Skip files smaller than 1KB (even small .py files matter)
            if (files.size > 1) {
                val hashMap = mutableMapOf<String, File>()
                for (file in files) {
                    if (isCancelled()) return
                    val hash = calculateMD5(file)
                    if (hash != null) {
                        if (hashMap.containsKey(hash)) {
                            // Found a duplicate!
                            onDuplicateFound(JunkItem(file, JunkType.DUPLICATE))
                        } else {
                            hashMap[hash] = file
                        }
                    }
                }
            }
        }
    }

    private fun collectFilesGlobal(dir: File, fileMap: MutableMap<Long, MutableList<File>>, isCancelled: () -> Boolean) {
        if (isCancelled()) return
        
        // Safety: Skip system/data directories of other apps to avoid crashes or permissions issues
        if (dir.absolutePath.contains("/Android/data") || dir.absolutePath.contains("/Android/obb")) return

        val files = dir.listFiles() ?: return
        for (file in files) {
            if (isCancelled()) return
            if (file.isDirectory) {
                collectFilesGlobal(file, fileMap, isCancelled)
            } else if (file.isFile) {
                val size = file.length()
                if (size > 0) {
                    fileMap.getOrPut(size) { mutableListOf() }.add(file)
                }
            }
        }
    }

    private fun calculateMD5(file: File): String? {
        return try {
            val digest = MessageDigest.getInstance("MD5")
            val stream = FileInputStream(file)
            val buffer = ByteArray(8192)
            
            // Professional Optimization: 
            // 1. For very large files, hash the first 64KB, then middle 64KB, then last 64KB
            // 2. This is extremely fast and very reliable for detecting duplicates
            val size = file.length()
            if (size > 1024 * 1024) { // > 1MB
                // Hash first 64KB
                var read = stream.read(buffer, 0, 8192)
                var totalRead = read
                while (read > 0 && totalRead < 64 * 1024) {
                    digest.update(buffer, 0, read)
                    read = stream.read(buffer, 0, 8192)
                    totalRead += read
                }
                
                // Jump to middle
                stream.channel.position(size / 2)
                read = stream.read(buffer, 0, 8192)
                totalRead = 0
                while (read > 0 && totalRead < 64 * 1024) {
                    digest.update(buffer, 0, read)
                    read = stream.read(buffer, 0, 8192)
                    totalRead += read
                }
                
                // Jump to end
                stream.channel.position(size - 64 * 1024)
                read = stream.read(buffer, 0, 8192)
                while (read > 0) {
                    digest.update(buffer, 0, read)
                    read = stream.read(buffer, 0, 8192)
                }
            } else {
                // For small files, do full hash
                var read: Int
                while (stream.read(buffer).also { read = it } > 0) {
                    digest.update(buffer, 0, read)
                }
            }

            stream.close()
            val hashBytes = digest.digest()
            val sb = StringBuilder()
            for (b in hashBytes) {
                sb.append(String.format("%02x", b))
            }
            sb.toString()
        } catch (e: Exception) {
            null
        }
    }
}
