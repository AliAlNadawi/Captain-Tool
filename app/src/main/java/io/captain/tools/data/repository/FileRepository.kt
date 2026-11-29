package io.captain.tools.data.repository

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import io.captain.tools.ZApp
import io.captain.tools.core.archive.ArchiveEngine
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.model.FileModel
import io.captain.tools.util.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.*
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FileRepository @Inject constructor(@ApplicationContext private val context: Context) {

    // Legacy constructor for non-DI cases
    constructor() : this(ZApp.getContext())

    interface FileOperationCallback {
        fun onProgress(current: Long, total: Long, name: String)
        fun onDetailedProgress(info: io.captain.tools.core.system.FileTransferEngine.ProgressInfo) {}
        fun onSuccess(successCount: Int)
        fun onFailure(e: Exception)
    }

    suspend fun createItem(parent: File, name: String, isDirectory: Boolean) = withContext(Dispatchers.IO) {
        val newFile = File(parent, name)
        if (newFile.absolutePath.isDataOrObb() && io.captain.tools.core.system.shizuku.ShizukuManager.isAvailable()) {
            val success = if (isDirectory) {
                io.captain.tools.core.system.shizuku.ShizukuManager.service?.createDirectory(newFile.absolutePath) == true
            } else {
                io.captain.tools.core.system.shizuku.ShizukuManager.service?.createFile(newFile.absolutePath) == true
            }
            if (!success) throw IOException("Failed to create ${if (isDirectory) "directory" else "file"} via Shizuku: $name")
            return@withContext
        }
        if (isDirectory) {
            if (!newFile.mkdirs()) throw IOException("Failed to create directory: $name")
        } else {
            if (!newFile.createNewFile()) throw IOException("Failed to create file: $name")
        }
    }

    suspend fun renameItem(oldFile: File, newName: String) = withContext(Dispatchers.IO) {
        val newFile = File(oldFile.parentFile, newName)
        if (oldFile.absolutePath.isDataOrObb() && io.captain.tools.core.system.shizuku.ShizukuManager.isAvailable()) {
            val success = io.captain.tools.core.system.shizuku.ShizukuManager.service?.moveFile(oldFile.absolutePath, newFile.absolutePath) == true
            if (!success) throw IOException("Failed to rename via Shizuku: ${oldFile.name}")
            return@withContext
        }
        if (!oldFile.renameTo(newFile)) throw IOException("Failed to rename ${oldFile.name}")
    }

    suspend fun renameZipItem(fullPath: String, newName: String, password: String?) = withContext(Dispatchers.IO) {
        if (fullPath.contains("!")) {
            val parts = fullPath.split("!", limit = 2)
            File(parts[0]).updateZipEntries(mapOf(parts[1] to File(newName)), password)
        }
    }

    fun deleteItems(items: List<FileModel>, password: String?, callback: FileOperationCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task("Delete Items", TaskScheduler.Priority.HIGH, "FILE_TASK") {
            override fun onExecute() {
                val archiveGroups = mutableMapOf<String, MutableList<String>>()
                val otherItems = mutableListOf<FileModel>()
                
                for (item in items) {
                    if (item.path.contains("!")) {
                        val parts = item.path.split("!", limit = 2)
                        archiveGroups.getOrPut(parts[0]) { mutableListOf() }.add(parts[1])
                    } else {
                        otherItems.add(item)
                    }
                }

                val total = items.size
                var currentCount = 0L

                for ((zipPath, entries) in archiveGroups) {
                    if (isCancelled()) return
                    File(zipPath).deleteZipEntriesBatch(entries, password) { c, t ->
                        if (t > 0) {
                            val progress = currentCount + (c.toFloat() / t * entries.size).toLong()
                            TaskScheduler.runOnMain { callback.onProgress(progress, total.toLong(), "Batch") }
                        }
                    }
                    io.captain.tools.core.archive.ArchiveCacheManager.removeEntry(context, zipPath)
                    currentCount += entries.size
                }

                for (item in otherItems) {
                    if (isCancelled()) return
                    val realFile = item.realFile ?: File(item.path)
                    val exists = if (realFile.absolutePath.isDataOrObb() && io.captain.tools.core.system.shizuku.ShizukuManager.isAvailable()) {
                        io.captain.tools.core.system.shizuku.ShizukuManager.service?.exists(realFile.absolutePath) == true
                    } else {
                        realFile.exists()
                    }
                    if (exists) {
                        currentCount++
                        TaskScheduler.runOnMain { callback.onProgress(currentCount, total.toLong(), item.name) }
                        if (realFile.absolutePath.isDataOrObb() && io.captain.tools.core.system.shizuku.ShizukuManager.isAvailable()) {
                            io.captain.tools.core.system.shizuku.ShizukuManager.service?.deletePath(realFile.absolutePath)
                        } else if (realFile.absolutePath.isDataOrObb()) {
                            val df = getDocumentFile(context, realFile)
                            if (df?.exists() == true) df.delete()
                            else realFile.deleteRecursive()
                        } else {
                            realFile.deleteRecursive()
                        }
                    }
                }

                TaskScheduler.runOnMain { callback.onSuccess(total) }
            }

            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { callback.onFailure(e) }
            }
        })
    }

    fun cleanFolders(folders: List<FileModel>, callback: FileOperationCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task("Clean Folders", TaskScheduler.Priority.HIGH, "FILE_TASK") {
            override fun onExecute() {
                for (f in folders) {
                    TaskScheduler.runOnMain { callback.onProgress(0, 0, f.name) }
                    f.realFile?.let { dir ->
                        if (dir.isDirectory) {
                            dir.listFiles()?.forEach { it.deleteRecursive() }
                        }
                    }
                }
                TaskScheduler.runOnMain { callback.onSuccess(folders.size) }
            }
            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { callback.onFailure(e) }
            }
        })
    }

    fun copyItems(sources: List<FileModel>, targetDir: File, password: String?, resolutionMap: Map<String, String>?, callback: FileOperationCallback) {
        performIo("Copy", sources, targetDir, password, resolutionMap, true, callback)
    }

    fun moveItems(sources: List<FileModel>, targetDir: File, password: String?, resolutionMap: Map<String, String>?, callback: FileOperationCallback) {
        performIo("Move", sources, targetDir, password, resolutionMap, false, callback)
    }

    private fun performIo(name: String, sources: List<FileModel>, targetDir: File, password: String?, resMap: Map<String, String>?, isCopy: Boolean, callback: FileOperationCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task(name, TaskScheduler.Priority.HIGH, "FILE_TASK") {
            override fun onExecute() {
                val stats = io.captain.tools.core.system.FileTransferEngine.calculateStats(sources) {
                    isCancelled() || io.captain.tools.core.system.FileTransferService.isCancelledRequested
                }
                val transferredTracker = LongArray(1)
                val completedTracker = IntArray(1)
                var successCount = 0

                val currentTask = this
                val listener = object : io.captain.tools.core.system.FileTransferEngine.TransferListener {
                    override fun onProgress(info: io.captain.tools.core.system.FileTransferEngine.ProgressInfo) {
                        io.captain.tools.core.system.FileTransferService.notifyProgress(info)
                        TaskScheduler.runOnMain {
                            callback.onDetailedProgress(info)
                            callback.onProgress(info.bytesTransferred, info.totalBytes, info.currentFileName)
                        }
                    }

                    override fun isCancelled(): Boolean {
                        return currentTask.isCancelled() || io.captain.tools.core.system.FileTransferService.isCancelledRequested
                    }
                }

                for (s in sources) {
                    if (listener.isCancelled()) {
                        ZLog.d("FileRepository: $name cancelled by user.")
                        break
                    }

                    val dName = resMap?.get(s.path) ?: s.name
                    if (dName == "SKIP_TOKEN") continue

                    val dest = File(targetDir, dName)
                    if (s.path.contains("!")) {
                        extractZipEntry(s.path, dest, password)
                        successCount++
                    } else {
                        val realFile = s.realFile ?: File(s.path)
                        if (realFile.exists()) {
                            if (isCopy) {
                                io.captain.tools.core.system.FileTransferEngine.copy(
                                    realFile, dest, stats, transferredTracker, completedTracker, listener
                                )
                            } else {
                                io.captain.tools.core.system.FileTransferEngine.move(
                                    realFile, dest, stats, transferredTracker, completedTracker, listener
                                )
                            }
                            if (!listener.isCancelled()) {
                                successCount++
                            }
                        }
                    }
                }

                if (!listener.isCancelled()) {
                    TaskScheduler.runOnMain { callback.onSuccess(successCount) }
                } else {
                    TaskScheduler.runOnMain { callback.onFailure(java.util.concurrent.CancellationException("Operation cancelled by user")) }
                }
            }

            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { callback.onFailure(e) }
            }
        })
    }

    fun extractZip(zip: File, dest: File, pwd: String?, cb: FileOperationCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task("Extract", TaskScheduler.Priority.HIGH, "FILE_TASK") {
            override fun onExecute() {
                ArchiveEngine.extract(zip, dest, pwd, object : ArchiveEngine.ProgressListener {
                    override fun onProgress(current: Long, total: Long, fileName: String) {
                        TaskScheduler.runOnMain { cb.onProgress(current, total, fileName) }
                    }
                })
                TaskScheduler.runOnMain { cb.onSuccess(1) }
            }
            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { cb.onFailure(e) }
            }
        })
    }

    fun extract7z(zip: File, dest: File, pwd: String?, cb: FileOperationCallback) {
        extractZip(zip, dest, pwd, cb)
    }

    fun extractZipItems(items: List<FileModel>, dest: File, pwd: String?, cb: FileOperationCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task("Extract Items", TaskScheduler.Priority.HIGH, "FILE_TASK") {
            override fun onExecute() {
                for (m in items) {
                    if (m.path.contains("!")) {
                        extractZipEntry(m.path, File(dest, m.name), pwd)
                    }
                }
                TaskScheduler.runOnMain { cb.onSuccess(items.size) }
            }
            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { cb.onFailure(e) }
            }
        })
    }

    fun compressItems(items: List<FileModel>, target: File, format: String, level: Int, method: Int, enc: String, pwd: String?, split: Long, delete: Boolean, encHeaders: Boolean, recovery: Boolean, cb: FileOperationCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task("Compress", TaskScheduler.Priority.HIGH, "FILE_TASK") {
            override fun onExecute() {
                val files = items.mapNotNull { it.realFile ?: File(it.path).takeIf { it.exists() } }
                ArchiveEngine.compress(files, target, format, level, method, pwd, enc, split, encHeaders, recovery, object : ArchiveEngine.ProgressListener {
                    override fun onProgress(current: Long, total: Long, fileName: String) {
                        TaskScheduler.runOnMain { cb.onProgress(current, total, fileName) }
                    }
                })
                if (delete) files.forEach { it.deleteRecursive() }
                TaskScheduler.runOnMain { cb.onSuccess(items.size) }
            }
            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { cb.onFailure(e) }
            }
        })
    }
}
