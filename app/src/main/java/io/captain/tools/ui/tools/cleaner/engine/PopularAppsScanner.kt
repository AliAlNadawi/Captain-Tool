package io.captain.tools.ui.tools.cleaner.engine

import android.os.Environment
import io.captain.tools.ui.tools.cleaner.model.JunkItem
import io.captain.tools.ui.tools.cleaner.model.JunkType
import java.io.File

object PopularAppsScanner {

    private val WHATSAPP_PATHS = listOf(
        "WhatsApp/Media/.Statuses",
        "WhatsApp/Media/WhatsApp Images/Sent",
        "WhatsApp/Media/WhatsApp Video/Sent",
        "WhatsApp/Media/WhatsApp Voice Notes",
        "WhatsApp/Media/WhatsApp Audio/Sent",
        "WhatsApp/Media/.Links",
        "WhatsApp/Media/.Thumbs",
        "Android/media/com.whatsapp/WhatsApp/Media/.Statuses",
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent",
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/Sent",
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes",
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio/Sent",
        "Android/media/com.whatsapp/WhatsApp/Media/.Links",
        "Android/media/com.whatsapp/WhatsApp/Media/.Thumbs",
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/Private",
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Private"
    )

    private val TELEGRAM_PATHS = listOf(
        "Telegram/Telegram Images",
        "Telegram/Telegram Video",
        "Telegram/Telegram Documents",
        "Telegram/Telegram Audio"
    )

    private val MT_MANAGER_PATHS = listOf(
        ".mt/recycle",
        "MTManager/recycle",
        ".MTManager/recycle"
    )

    fun scan(isCancelled: () -> Boolean, onAppJunkFound: (JunkItem) -> Unit) {
        val root = Environment.getExternalStorageDirectory()
        val rootPath = root.absolutePath

        // Scan WhatsApp
        scanPaths(rootPath, WHATSAPP_PATHS, JunkType.WHATSAPP, isCancelled, onAppJunkFound)

        // Scan Telegram
        scanPaths(rootPath, TELEGRAM_PATHS, JunkType.TELEGRAM, isCancelled, onAppJunkFound)

        // Scan MT Manager
        scanPaths(rootPath, MT_MANAGER_PATHS, JunkType.APP_CACHE, isCancelled, onAppJunkFound)
    }

    private fun scanPaths(
        rootPath: String,
        paths: List<String>,
        type: JunkType,
        isCancelled: () -> Boolean,
        onAppJunkFound: (JunkItem) -> Unit
    ) {
        for (relPath in paths) {
            if (isCancelled()) return
            val fullPath = if (rootPath.endsWith("/")) "$rootPath$relPath" else "$rootPath/$relPath"

            val file = File(fullPath)
            if (file.exists()) {
                if (file.isDirectory) {
                    file.listFiles()?.forEach { child ->
                        if (child.isFile) {
                            onAppJunkFound(JunkItem(child, type))
                        } else if (child.isDirectory) {
                            child.listFiles()?.forEach { grandChild ->
                                if (grandChild.isFile) onAppJunkFound(JunkItem(grandChild, type))
                            }
                        }
                    }
                } else {
                    onAppJunkFound(JunkItem(file, type))
                }
            }
        }
    }
}
