package io.captain.tools.util

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.core.content.FileProvider
import io.captain.tools.R
import java.io.File

/**
 * Helper to handle In-App APK downloads and installation.
 * Automatically fixes dynamic redirect filenames (e.g. Dropbox "1765") to .apk.
 */
object UpdateHelper {

    private var activeReceiver: BroadcastReceiver? = null

    fun downloadAndInstall(context: Context, url: String, openInBrowser: Boolean = false) {
        if (openInBrowser) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to open link", Toast.LENGTH_SHORT).show()
            }
            return
        }
        
        val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val uri = Uri.parse(url)
        
        val fileName = "Captain_Tools_Update.apk"
        
        // Clean up any old update APK file first
        try {
            val destDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            val oldFile = File(destDir, fileName)
            if (oldFile.exists()) {
                oldFile.delete()
            }
        } catch (ignored: Exception) {}

        val request = DownloadManager.Request(uri).apply {
            setTitle(context.getString(R.string.downloading_update))
            setDescription(context.getString(R.string.update_available_title))
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)
            setMimeType("application/vnd.android.package-archive") // Critical fix for Dropbox & direct links
            setAllowedOverMetered(true)
            setAllowedOverRoaming(true)
        }

        val downloadId = downloadManager.enqueue(request)
        Toast.makeText(context, R.string.downloading_update, Toast.LENGTH_LONG).show()

        // Unregister any previous receiver if it exists
        cleanup(context)

        // Register receiver to install APK when download is done
        val onComplete = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                val id = intent.getLongLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                if (id == downloadId) {
                    installApk(ctx, downloadManager, downloadId)
                    cleanup(ctx)
                }
            }
        }
        
        activeReceiver = onComplete
        androidx.core.content.ContextCompat.registerReceiver(
            context, 
            onComplete, 
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), 
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    fun cleanup(context: Context) {
        activeReceiver?.let {
            try {
                context.unregisterReceiver(it)
            } catch (e: Exception) {
                ZLog.d("UpdateHelper: Receiver already cleaned up.")
            }
            activeReceiver = null
        }
    }

    private fun installApk(context: Context, downloadManager: DownloadManager, downloadId: Long) {
        val query = DownloadManager.Query().setFilterById(downloadId)
        val cursor = downloadManager.query(query)
        if (cursor.moveToFirst()) {
            val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            if (DownloadManager.STATUS_SUCCESSFUL == cursor.getInt(statusIdx)) {
                val uriIdx = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                val fileUri = cursor.getString(uriIdx)
                
                var file: File? = null
                try {
                    if (fileUri != null) {
                        file = File(Uri.parse(fileUri).path!!)
                    }
                } catch (e: Exception) {
                    file = null
                }

                val destDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                val targetApk = File(destDir, "Captain_Tools_Update.apk")

                // Auto-fix for Dropbox/Redirect downloads named without .apk extension (e.g., "1765")
                if (file != null && file.exists() && file.absolutePath != targetApk.absolutePath) {
                    try {
                        file.copyTo(targetApk, overwrite = true)
                        file.delete()
                        file = targetApk
                    } catch (e: Exception) {
                        file = targetApk
                    }
                } else if (file == null || !file.exists()) {
                    file = targetApk
                }

                if (file.exists()) {
                    val contentUri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.provider",
                        file
                    )

                    val installIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(contentUri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(installIntent)
                } else {
                    Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show()
            }
        }
        cursor.close()
    }
}

// Extension to safely get long extra (workaround for older API)
private fun Intent.getLongLongExtra(name: String, defaultValue: Long): Long {
    return getLongExtra(name, defaultValue)
}
