package io.captain.tools.util

import android.content.Context
import io.captain.tools.model.FileModel
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.*

object TrashManager {
    private const val TRASH_DIR_NAME = ".trash"
    private const val METADATA_FILE = "trash_metadata.json"

    fun getTrashDir(context: Context): File {
        val dir = File(context.filesDir, TRASH_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun getMetadataFile(context: Context): File {
        return File(getTrashDir(context), METADATA_FILE)
    }

    fun moveToTrash(context: Context, files: List<FileModel>): Int {
        val trashDir = getTrashDir(context)
        val metadata = loadMetadata(context)
        var movedCount = 0

        for (fileModel in files) {
            val sourceFile = fileModel.realFile ?: continue
            if (!sourceFile.exists()) continue

            val trashName = "${System.currentTimeMillis()}_${sourceFile.name}"
            val destFile = File(trashDir, trashName)

            try {
                // Try rename first (fastest)
                var success = sourceFile.renameTo(destFile)
                
                // If rename fails (common for cross-filesystem moves), use copy and delete
                if (!success) {
                    sourceFile.copyRecursivelyTo(destFile)
                    sourceFile.deleteRecursive()
                    success = true
                }

                if (success) {
                    val entry = JSONObject().apply {
                        put("originalPath", sourceFile.absolutePath)
                        put("trashName", trashName)
                        put("deleteTime", System.currentTimeMillis())
                        put("isDirectory", sourceFile.isDirectory)
                    }
                    metadata.put(entry)
                    movedCount++
                }
            } catch (e: Exception) {
                ZLog.e("TrashManager: Failed to move file to trash", e)
            }
        }

        saveMetadata(context, metadata)
        return movedCount
    }

    fun restoreFiles(context: Context, trashNames: List<String>): Int {
        val trashDir = getTrashDir(context)
        val metadata = loadMetadata(context)
        val newMetadata = JSONArray()
        var restoredCount = 0

        val toRestore = trashNames.toSet()

        for (i in 0 until metadata.length()) {
            val entry = metadata.getJSONObject(i)
            val trashName = entry.getString("trashName")
            val originalPath = entry.getString("originalPath")

            if (toRestore.contains(trashName)) {
                val trashFile = File(trashDir, trashName)
                val originalFile = File(originalPath)

                try {
                    // Ensure parent directory exists
                    originalFile.parentFile?.mkdirs()

                    if (trashFile.exists()) {
                        // Try rename first
                        var success = trashFile.renameTo(originalFile)
                        
                        // Fallback to copy and delete
                        if (!success) {
                            trashFile.copyRecursivelyTo(originalFile)
                            trashFile.deleteRecursive()
                            success = true
                        }
                        
                        if (success) {
                            restoredCount++
                            continue // Don't add to newMetadata
                        }
                    }
                } catch (e: Exception) {
                    ZLog.e("TrashManager: Failed to restore file from trash", e)
                }
            }
            newMetadata.put(entry)
        }

        saveMetadata(context, newMetadata)
        return restoredCount
    }

    fun deletePermanently(context: Context, trashNames: List<String>): Int {
        val trashDir = getTrashDir(context)
        val metadata = loadMetadata(context)
        val newMetadata = JSONArray()
        var deletedCount = 0

        val toDelete = trashNames.toSet()

        for (i in 0 until metadata.length()) {
            val entry = metadata.getJSONObject(i)
            val trashName = entry.getString("trashName")

            if (toDelete.contains(trashName)) {
                val trashFile = File(trashDir, trashName)
                if (trashFile.exists()) {
                    if (trashFile.isDirectory) {
                        trashFile.deleteRecursive()
                    } else {
                        trashFile.delete()
                    }
                }
                deletedCount++
            } else {
                newMetadata.put(entry)
            }
        }

        saveMetadata(context, newMetadata)
        return deletedCount
    }

    fun emptyTrash(context: Context) {
        val trashDir = getTrashDir(context)
        trashDir.deleteRecursive()
        trashDir.mkdirs()
        saveMetadata(context, JSONArray())
    }

    fun performAutoCleanup(context: Context) {
        val metadata = loadMetadata(context)
        val newMetadata = JSONArray()
        val trashDir = getTrashDir(context)
        val now = System.currentTimeMillis()
        val thirtyDaysInMillis = 30L * 24 * 60 * 60 * 1000

        var changed = false
        for (i in 0 until metadata.length()) {
            val entry = metadata.getJSONObject(i)
            val deleteTime = entry.getLong("deleteTime")
            val trashName = entry.getString("trashName")

            if (now - deleteTime > thirtyDaysInMillis) {
                // Delete file
                val trashFile = File(trashDir, trashName)
                if (trashFile.exists()) {
                    try {
                        if (trashFile.isDirectory) trashFile.deleteRecursive()
                        else trashFile.delete()
                    } catch (e: Exception) {
                        ZLog.e("TrashManager: Failed auto cleanup for file", e)
                    }
                }
                changed = true
            } else {
                newMetadata.put(entry)
            }
        }

        if (changed) {
            saveMetadata(context, newMetadata)
        }
    }

    fun getTrashItems(context: Context): List<TrashItem> {
        val metadata = loadMetadata(context)
        val items = mutableListOf<TrashItem>()
        val trashDir = getTrashDir(context)

        for (i in 0 until metadata.length()) {
            val entry = metadata.getJSONObject(i)
            val trashName = entry.getString("trashName")
            val trashFile = File(trashDir, trashName)
            
            if (trashFile.exists()) {
                items.add(TrashItem(
                    trashName = trashName,
                    originalPath = entry.getString("originalPath"),
                    deleteTime = entry.getLong("deleteTime"),
                    size = trashFile.length(),
                    isDirectory = entry.getBoolean("isDirectory")
                ))
            }
        }
        return items.sortedByDescending { it.deleteTime }
    }

    private fun loadMetadata(context: Context): JSONArray {
        val file = getMetadataFile(context)
        if (!file.exists()) return JSONArray()
        return try {
            JSONArray(file.readText())
        } catch (e: Exception) {
            JSONArray()
        }
    }

    private fun saveMetadata(context: Context, metadata: JSONArray) {
        val file = getMetadataFile(context)
        try {
            file.writeText(metadata.toString())
        } catch (e: Exception) {
            ZLog.e("TrashManager: Failed to save metadata", e)
        }
    }

    data class TrashItem(
        val trashName: String,
        val originalPath: String,
        val deleteTime: Long,
        val size: Long,
        val isDirectory: Boolean
    ) {
        val name: String get() = File(originalPath).name
    }
}
