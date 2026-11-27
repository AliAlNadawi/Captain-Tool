package io.captain.tools.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.model.FileModel
import io.captain.tools.util.showLoadingDialog
import io.captain.tools.util.generateUniqueName
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

/**
 * Handles incoming intents from external applications for global file handling.
 * Following Captain Tools "Local-First" and "Security-First" philosophy.
 */
object IntentHandler {

    /**
     * Processes an incoming ACTION_VIEW or ACTION_SEND intent.
     * If the URI is a content URI, it copies the file to a temporary location.
     * @param activity The calling activity context.
     * @param intent The intent to process.
     * @param callback Called with the resolved FileModel when ready.
     */
    @JvmStatic
    fun handleFileIntent(activity: Activity, intent: Intent, callback: (FileModel?) -> Unit) {
        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            }
            else -> null
        }

        if (uri == null) {
            callback(null)
            return
        }

        // PRO-FIX: Check if the URI points to a directory
        if (uri.scheme == "file") {
            val file = uri.path?.let { File(it) }
            if (file != null && file.isDirectory) {
                callback(FileModel(file))
                return
            }
        }

        val fileName = getFileName(activity, uri) ?: "external_file"
        val lowerName = fileName.lowercase()
        val isPdf = lowerName.endsWith(".pdf")
        val isApp = lowerName.endsWith(".apk") || lowerName.endsWith(".apks") || lowerName.endsWith(".xapk")

        // For PDF or APK, we might want to ask the user if they want to save it permanently in Captain Tools
        if (isPdf || isApp) {
            val builder = AlertDialog.Builder(activity)
                .setTitle(if (isPdf) R.string.open_pdf_title else R.string.install_package)
                .setMessage(R.string.open_external_file_choice)
                .setPositiveButton(R.string.save_and_open) { _, _ ->
                    performCopy(activity, uri, fileName, permanent = true, callback = callback)
                }
                .setNegativeButton(R.string.open_only) { _, _ ->
                    performCopy(activity, uri, fileName, permanent = false, callback = callback)
                }
                .setNeutralButton(R.string.cancel) { _, _ -> callback(null) }
            builder.show()
        } else {
            // For text/code files, usually we just open them temporarily unless they want to save later
            performCopy(activity, uri, fileName, permanent = false, callback = callback)
        }
    }

    private fun performCopy(
        context: Context,
        uri: Uri,
        fileName: String,
        permanent: Boolean,
        callback: (FileModel?) -> Unit
    ) {
        val progress = showLoadingDialog(context, context.getString(R.string.processing))

        TaskScheduler.submit(object : TaskScheduler.Task("IntentCopy", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    val destFile: File = if (permanent) {
                        val baseDir = File(Environment.getExternalStorageDirectory(), "z")
                        val subDir = if (fileName.lowercase().endsWith(".apk")) "apks" else "documents"
                        val targetDir = File(baseDir, subDir)
                        if (!targetDir.exists()) targetDir.mkdirs()
                        File(targetDir, generateUniqueName(targetDir, fileName))
                    } else {
                        val tempDir = File(context.cacheDir, "external_temp")
                        if (!tempDir.exists()) tempDir.mkdirs()
                        File(tempDir, fileName)
                    }

                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(destFile).use { output ->
                            input.copyTo(output)
                        }
                    }

                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        callback(FileModel(destFile))
                    }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(context, context.getString(R.string.failed_prefix, e.message), Toast.LENGTH_LONG).show()
                        callback(null)
                    }
                }
            }
        })
    }

    @JvmStatic
    fun getFileName(context: Context, uri: Uri): String? {
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index != -1) return cursor.getString(index)
                }
            }
        }
        return uri.path?.let { File(it).name }
    }
}
