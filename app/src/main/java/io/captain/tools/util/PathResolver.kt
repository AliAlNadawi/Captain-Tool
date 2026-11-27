package io.captain.tools.util

import android.content.Context
import android.net.Uri
import android.os.Environment
import com.starry.FileUtils
import java.io.File
import java.io.FileOutputStream

/**
 * PathResolver - Sovereign path discovery and localization for Captain Tools.
 * Implements the "Sovereign Workspace Protocol" by copying external files to organized local directories.
 */
object PathResolver {

    fun resolve(context: Context, uri: Uri): String? {
        // Even if it's a file scheme, we copy it to our sovereign workspace for consistency and permission stability.
        return copyToSovereignWorkspace(context, uri)
    }

    /**
     * Categorizes and copies the incoming URI to the appropriate folder in /sdcard/z/
     */
    private fun copyToSovereignWorkspace(context: Context, uri: Uri): String? {
        try {
            val fileName = IntentHandler.getFileName(context, uri) ?: "received_${System.currentTimeMillis()}"
            val lowerName = fileName.lowercase()
            
            // 1. Determine Category
            val isApp = lowerName.endsWith(".apk") || lowerName.endsWith(".xapk") || 
                        lowerName.endsWith(".apks") || lowerName.endsWith(".apkm") || 
                        lowerName.endsWith(".zapk")
            
            val categoryDirName = if (isApp) "apk" else "documents"
            
            // 2. Setup Destination (Sovereign Workspace)
            val baseDir = File(Environment.getExternalStorageDirectory(), "z")
            val targetDir = File(baseDir, categoryDirName)
            if (!targetDir.exists()) targetDir.mkdirs()

            // 3. Generate Unique Name to prevent overwriting existing tools
            val finalFileName = io.captain.tools.util.generateUniqueName(targetDir, fileName)
            val destFile = File(targetDir, finalFileName)
            
            ZLog.i("PathResolver: Localizing file to sovereign workspace: ${destFile.absolutePath}")
            
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
            
            return destFile.absolutePath
        } catch (e: Exception) {
            ZLog.e("PathResolver: Failed to localize file: ${e.message}")
            return null
        }
    }

    /**
     * Legacy resolver - kept for internal app-to-app path resolution if needed.
     */
    fun tryResolveRealPath(context: Context, uri: Uri): String? {
        try {
            val path = FileUtils.getPath(uri, context)
            if (path != null && File(path).exists()) return path
        } catch (ignored: Exception) {}

        val uriString = uri.toString()
        if (uriString.contains("com.android.externalstorage.documents/document/primary%3A")) {
            val relativePath = uriString.substringAfter("primary%3A").replace("%2F", "/")
            val file = File(Environment.getExternalStorageDirectory(), relativePath)
            if (file.exists()) return file.absolutePath
        }
        return null
    }
}
