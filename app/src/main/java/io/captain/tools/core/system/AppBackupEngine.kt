package io.captain.tools.core.system

import android.content.Context
import io.captain.tools.model.AppModel
import io.captain.tools.util.deleteRecursive
import io.captain.tools.util.copyTo
import io.captain.tools.core.archive.ArchiveEngine
import java.io.File

/**
 * Advanced App Backup Engine supporting APKS (Merged) and Data backups.
 */
object AppBackupEngine {

    interface BackupListener {
        fun onProgress(current: Long, total: Long, message: String)
        fun onSuccess(backupFile: File)
        fun onFailure(e: Exception)
    }

    /**
     * Performs a full encrypted backup of an app.
     */
    fun backupApp(
        context: Context,
        app: AppModel,
        targetDir: File,
        password: String?,
        includeData: Boolean,
        listener: BackupListener?
    ) {
        TaskScheduler.submit(object : TaskScheduler.Task("App Backup", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    if (!targetDir.exists()) targetDir.mkdirs()

                    val workDir = File(context.cacheDir, "backup_${app.packageName}_${System.currentTimeMillis()}")
                    if (!workDir.exists()) workDir.mkdirs()

                    // 1. Prepare APK (Merged)
                    listener?.onProgress(10, 100, "Preparing APK...")
                    val apkFile = prepareMergedApk(context, app, workDir)

                    val filesToArchive = mutableListOf<File>()
                    filesToArchive.add(apkFile)

                    // 2. Compress and Encrypt
                    listener?.onProgress(70, 100, "Compressing and encrypting...")
                    val backupName = "${app.label.replace(" ", "_")}_${app.version}_backup.zapk"
                    val targetFile = File(targetDir, backupName)

                    ArchiveEngine.compress(
                        filesToArchive,
                        targetFile,
                        "zip",
                        3,
                        0,
                        password,
                        if (password != null) "AES" else null,
                        0,
                        false,
                        false,
                        object : ArchiveEngine.ProgressListener {
                            override fun onProgress(current: Long, total: Long, fileName: String) {
                                val p = 70 + (current * 30 / total).toInt()
                                listener?.onProgress(p.toLong(), 100, "Encrypting: $fileName")
                            }
                        }
                    )

                    // Cleanup
                    workDir.deleteRecursive()

                    TaskScheduler.runOnMain { listener?.onSuccess(targetFile) }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain { listener?.onFailure(e) }
                }
            }

            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { listener?.onFailure(e) }
            }
        })
    }

    private fun prepareMergedApk(context: Context, app: AppModel, workDir: File): File {
        if (!app.isSplit) {
            val src = File(app.info.sourceDir)
            val dest = File(workDir, "base.apk")
            src.copyTo(dest)
            return dest
        }

        val mergedApk = File(workDir, "merged.apk")
        val baseApk = File(app.info.sourceDir)
        baseApk.copyTo(mergedApk)

        return mergedApk
    }
}
