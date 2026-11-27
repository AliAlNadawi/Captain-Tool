package io.captain.tools.core.archive

import android.content.Context
import io.captain.tools.util.ZLog
import io.captain.tools.viewmodel.FilePaneViewModel.ArchiveEntryModel
import java.io.*
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * High-performance Persistent Cache Manager for Archive Structures.
 * Stores archive entry lists on disk to avoid re-scanning large files.
 */
object ArchiveCacheManager {
    private const val CACHE_VERSION = 1
    private const val CACHE_DIR_NAME = "archive_metadata_cache"

    /**
     * Gets cached entries for an archive if valid.
     */
    fun getCachedEntries(context: Context, archivePath: String): List<ArchiveEntryModel>? {
        val archiveFile = File(archivePath)
        if (!archiveFile.exists()) return null

        val cacheFile = getCacheFile(context, archivePath)
        if (!cacheFile.exists()) return null

        try {
            FileInputStream(cacheFile).use { fis ->
                BufferedInputStream(fis).use { bis ->
                    GZIPInputStream(bis).use { gzis ->
                        DataInputStream(gzis).use { dis ->
                            // 1. Verify Header
                            if (dis.readInt() != CACHE_VERSION) return null
                            
                            // 2. Verify Original File Signature (LastModified + Size)
                            if (dis.readLong() != archiveFile.lastModified()) return null
                            if (dis.readLong() != archiveFile.length()) return null
                            
                            // 3. Read Entries
                            val count = dis.readInt()
                            val entries = ArrayList<ArchiveEntryModel>(count)
                            for (i in 0 until count) {
                                entries.add(ArchiveEntryModel(
                                    fileName = dis.readUTF(),
                                    isDirectory = dis.readBoolean(),
                                    uncompressedSize = dis.readLong(),
                                    compressedSize = dis.readLong()
                                ))
                            }
                            ZLog.d("Successfully loaded $count entries from cache for: ${archiveFile.name}")
                            return entries
                        }
                    }
                }
            }
        } catch (e: Exception) {
            ZLog.e("Cache read failed: ${e.message}")
            cacheFile.delete()
        }
        return null
    }

    /**
     * Persists entries to disk for future use.
     */
    fun saveEntriesToCache(context: Context, archivePath: String, entries: List<ArchiveEntryModel>) {
        val archiveFile = File(archivePath)
        if (!archiveFile.exists()) return

        val cacheFile = getCacheFile(context, archivePath)
        cacheFile.parentFile?.mkdirs()

        try {
            FileOutputStream(cacheFile).use { fos ->
                BufferedOutputStream(fos).use { bos ->
                    GZIPOutputStream(bos).use { gzos ->
                        DataOutputStream(gzos).use { dos ->
                            // 1. Write Header
                            dos.writeInt(CACHE_VERSION)
                            
                            // 2. Write Original File Signature
                            dos.writeLong(archiveFile.lastModified())
                            dos.writeLong(archiveFile.length())
                            
                            // 3. Write Entries
                            dos.writeInt(entries.size)
                            for (entry in entries) {
                                dos.writeUTF(entry.fileName)
                                dos.writeBoolean(entry.isDirectory)
                                dos.writeLong(entry.uncompressedSize)
                                dos.writeLong(entry.compressedSize)
                            }
                            dos.flush()
                            ZLog.d("Saved ${entries.size} entries to cache for: ${archiveFile.name}")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            ZLog.e("Cache save failed: ${e.message}")
            cacheFile.delete()
        }
    }

    private fun getCacheFile(context: Context, archivePath: String): File {
        val hash = md5(archivePath)
        val cacheDir = File(context.cacheDir, CACHE_DIR_NAME)
        return File(cacheDir, "$hash.idx")
    }

    private fun md5(s: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(s.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
    
    fun clearAll(context: Context) {
        File(context.cacheDir, CACHE_DIR_NAME).deleteRecursively()
    }

    fun removeEntry(context: Context, archivePath: String) {
        val file = getCacheFile(context, archivePath)
        if (file.exists()) file.delete()
    }
}
