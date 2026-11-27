package io.captain.tools.core.system

import android.app.Service
import android.content.Intent
import io.captain.tools.core.IWorkerService
import io.captain.tools.core.IWorkerCallback
import io.captain.tools.core.dex.DexParser
import android.os.Bundle
import android.os.IBinder
import android.os.RemoteException
import java.io.File
import java.util.concurrent.Executors

/**
 * Service running in the :worker process to handle heavy operations.
 */
class WorkerService : Service() {

    private val executor = Executors.newFixedThreadPool(4)

    override fun onCreate() {
        super.onCreate()
    }

    private val binder = object : IWorkerService.Stub() {
        override fun executeTask(taskType: String, params: Bundle, callback: IWorkerCallback) {
            executor.execute {
                try {
                    handleTask(taskType, params, callback)
                } catch (e: Exception) {
                    io.captain.tools.util.ZLog.e("Worker task failed: $taskType", e)
                    try {
                        callback.onFailure(e.message ?: "Unknown error")
                    } catch (ignored: RemoteException) {
                        io.captain.tools.util.ZLog.w("Failed to notify worker callback about failure")
                    }
                }
            }
        }

        override fun cancelTask(taskId: Long) {
            // Future implementation: handle task cancellation
        }
    }

    private val apkRepository = io.captain.tools.data.repository.ApkRepository()

    override fun onBind(intent: Intent?): IBinder = binder

    private fun handleTask(taskType: String, params: Bundle, callback: IWorkerCallback) {
        when (taskType) {
            "SIGN_APK" -> performSign(params, callback)
            "ZIPALIGN" -> performZipalign(params, callback)
            "SAVE_DEX" -> performSaveDex(params, callback)
            "COMPRESS" -> performCompress(params, callback)
            "EXTRACT" -> performExtract(params, callback)
            "CONVERT_UNIVERSAL" -> performConvertUniversal(params, callback)
            else -> callback.onFailure("Unsupported task type: $taskType")
        }
    }

    private fun performSign(params: Bundle, callback: IWorkerCallback) {
        params.classLoader = io.captain.tools.model.KeyConfig::class.java.classLoader
        val inputPath = params.getString("inputPath") ?: return
        val outputPath = params.getString("outputPath") ?: return
        val config = params.getParcelable<io.captain.tools.model.KeyConfig>("config") ?: io.captain.tools.model.KeyConfig()

        apkRepository.signApkProfessional(this, File(inputPath), File(outputPath), config, object : io.captain.tools.data.repository.ApkRepository.ApkOperationCallback {
            override fun onProgress(current: Long, total: Long, name: String) {
                callback.onProgress(current, total, name)
            }
            override fun onSuccess(count: Int) {
                callback.onSuccess(Bundle().apply { putInt("count", count) })
            }
            override fun onFailure(e: Exception) {
                callback.onFailure(e.message)
            }
        })
    }

    private fun performZipalign(params: Bundle, callback: IWorkerCallback) {
        val inputPath = params.getString("inputPath") ?: return
        val outputPath = params.getString("outputPath") ?: return
        
        apkRepository.zipalign(File(inputPath), File(outputPath), object : io.captain.tools.data.repository.ApkRepository.ApkOperationCallback {
            override fun onProgress(current: Long, total: Long, name: String) {
                callback.onProgress(current, total, name)
            }
            override fun onSuccess(count: Int) {
                callback.onSuccess(Bundle().apply { putInt("count", count) })
            }
            override fun onFailure(e: Exception) {
                callback.onFailure(e.message)
            }
        })
    }

    private fun performSaveDex(params: Bundle, callback: IWorkerCallback) {
        val apkPath = params.getString("apkPath")
        val apkFile = if (apkPath != null) File(apkPath) else null
        
        // Deserialize the complex map
        val batchUpdates = mutableMapOf<String, MutableMap<String, String>>()
        val batchBundle = params.getBundle("batchUpdates")
        batchBundle?.keySet()?.forEach { dexKey ->
            val classBundle = batchBundle.getBundle(dexKey)
            val classMap = mutableMapOf<String, String>()
            classBundle?.keySet()?.forEach { classDesc ->
                classMap[classDesc] = classBundle.getString(classDesc) ?: ""
            }
            batchUpdates[dexKey] = classMap
        }

        try {
            if (apkFile != null) {
                DexParser.saveMultipleDex(apkFile, batchUpdates as Map<String, Map<String, String>>) { current, total, msg ->
                    try {
                        callback.onProgress(current, total, msg)
                    } catch (ignored: Exception) {}
                }
            } else {
                // Handle single dex update if needed
                batchUpdates.forEach { (dexPath, classes) ->
                    DexParser.saveClasses(dexPath, classes) { current, total, msg ->
                        try {
                            callback.onProgress(current, total, msg)
                        } catch (ignored: Exception) {}
                    }
                }
            }
            callback.onSuccess(Bundle().apply { putInt("count", batchUpdates.size) })
        } catch (e: Exception) {
            callback.onFailure(e.message ?: "Failed to save DEX")
        }
    }

    private fun performCompress(params: Bundle, callback: IWorkerCallback) {
        val filePaths = params.getStringArrayList("filePaths") ?: return
        val archivePath = params.getString("archivePath") ?: return
        val format = params.getString("format") ?: "ZIP"
        val level = params.getInt("level", 3)
        val method = params.getInt("method", 0)
        val encryption = params.getString("encryption") ?: "None"
        val password = params.getString("password") ?: ""
        val splitSizeStr = params.getString("splitSize") ?: "No"
        val deleteAfter = params.getBoolean("deleteAfter", false)
        val encryptHeaders = params.getBoolean("encryptHeaders", false)
        val addRecovery = params.getBoolean("addRecovery", false)

        val splitSize = when (splitSizeStr) {
            "5MB" -> 5 * 1024 * 1024L
            "10MB" -> 10 * 1024 * 1024L
            "24MB" -> 24 * 1024 * 1024L
            "50MB" -> 50 * 1024 * 1024L
            "100MB" -> 100 * 1024 * 1024L
            else -> 0L
        }

        val files = filePaths.map { io.captain.tools.model.FileModel(File(it)) }
        val archiveFile = File(archivePath)
        
        val fileRepository = io.captain.tools.data.repository.FileRepository()
        fileRepository.compressItems(files, archiveFile, format, level, method, encryption, password, splitSize, deleteAfter, encryptHeaders, addRecovery, object : io.captain.tools.data.repository.FileRepository.FileOperationCallback {
            override fun onProgress(current: Long, total: Long, name: String) {
                callback.onProgress(current.toLong(), total.toLong(), name)
            }
            override fun onSuccess(count: Int) {
                callback.onSuccess(Bundle().apply { putInt("count", count) })
            }
            override fun onFailure(e: Exception) {
                callback.onFailure(e.message)
            }
        })
    }

    private fun performExtract(params: Bundle, callback: IWorkerCallback) {
        val zipPath = params.getString("zipPath") ?: return
        val destDirPath = params.getString("destPath") ?: params.getString("destDirPath") ?: return
        val password = params.getString("password")
        
        val file = File(zipPath)
        val destDir = File(destDirPath)
        val fileRepository = io.captain.tools.data.repository.FileRepository()
        
        val operationCallback = object : io.captain.tools.data.repository.FileRepository.FileOperationCallback {
            override fun onProgress(current: Long, total: Long, name: String) {
                callback.onProgress(current.toLong(), total.toLong(), name)
            }
            override fun onSuccess(count: Int) {
                callback.onSuccess(Bundle().apply { putInt("count", count) })
            }
            override fun onFailure(e: Exception) {
                callback.onFailure(e.message)
            }
        }

        if (file.name.lowercase().endsWith(".7z")) {
            fileRepository.extract7z(file, destDir, password, operationCallback)
        } else {
            fileRepository.extractZip(file, destDir, password, operationCallback)
        }
    }

    private fun performConvertUniversal(params: Bundle, callback: IWorkerCallback) {
        val apksPath = params.getString("apksPath") ?: return
        val splitNames = params.getStringArrayList("selectedSplits") ?: return
        
        val apksFile = File(apksPath)
        val repo = io.captain.tools.data.repository.ApkRepository()
        
        // Map splitNames back to SplitItem for repo
        val items = splitNames.map { io.captain.tools.model.SplitItem(it, 0, "", true) }
        
        repo.convertToUniversalApk(apksFile, items, cacheDir, object : io.captain.tools.data.repository.ApkRepository.ApkOperationCallback {
            override fun onProgress(current: Long, total: Long, name: String) {
                try {
                    callback.onProgress(current, total, name)
                } catch (ignored: Exception) {}
            }
            override fun onSuccess(count: Int) {
                try {
                    callback.onSuccess(Bundle().apply { putInt("count", count) })
                } catch (ignored: Exception) {}
            }
            override fun onFailure(e: Exception) {
                try {
                    callback.onFailure(e.message)
                } catch (ignored: Exception) {}
            }
        })
    }
}
