package io.captain.tools.ui.tools.cleaner.engine

import android.os.Environment
import io.captain.tools.ui.tools.cleaner.model.JunkItem
import io.captain.tools.ui.tools.cleaner.model.JunkType
import java.io.File

/**
 * Scanner for world-class, innovative junk detection.
 */
object InnovativeScanner {

    private val AD_JUNK_KEYWORDS = listOf(
        "UnityAdsCache", "mraid", "applovin", "vungle", "adcolony",
        "mbridge", "supersonicads", "ironsource", "displayads"
    )

    private val JUNK_EXTENSIONS = listOf(".tmp", ".log", ".temp", ".cache", ".bak")

    // Critical files to skip even if 0 bytes
    private val SAFE_ZERO_BYTE_FILES = listOf(".nomedia", ".keep", ".gitkeep")

    // Hidden folders that should NOT be touched
    private val SAFE_DOT_FOLDERS = listOf(".android", ".ssh", ".data", ".google", ".system")

    /**
     * Scans for "Zombie Folders" - empty directory structures left behind by apps.
     */
    fun scanZombieFolders(root: File, onFound: (JunkItem) -> Unit) {
        if (!root.exists() || !root.isDirectory) return

        root.walkBottomUp().forEach { file ->
            if (file.isDirectory && file.listFiles()?.isEmpty() == true) {
                onFound(JunkItem(file, JunkType.EMPTY_FOLDER))
            }
        }
    }

    /**
     * Scans for 0-byte files (empty .py, .txt, .xml, etc.)
     */
    fun scanEmptyFiles(root: File, onFound: (JunkItem) -> Unit) {
        if (!root.exists() || !root.isDirectory) return

        root.walkTopDown().forEach { file ->
            if (file.isFile && file.length() == 0L) {
                if (!SAFE_ZERO_BYTE_FILES.contains(file.name.lowercase())) {
                    onFound(JunkItem(file, JunkType.TEMP_FILE))
                }
            }
        }
    }

    /**
     * Scans for Ad-related junk files (cached videos/images from ad networks).
     */
    fun scanAdJunk(onFound: (JunkItem) -> Unit) {
        val externalStorage = Environment.getExternalStorageDirectory()
        val dcim = File(externalStorage, "Android/data")
        if (!dcim.exists() || !dcim.isDirectory) return

        dcim.walkTopDown().maxDepth(3).forEach { file ->
            if (file.isFile && AD_JUNK_KEYWORDS.any { file.name.contains(it, ignoreCase = true) }) {
                onFound(JunkItem(file, JunkType.APP_CACHE))
            }
        }
    }

    /**
     * Scans for hidden gallery thumbnails that consume space.
     */
    fun scanThumbnailCache(onFound: (JunkItem) -> Unit) {
        val dcim = File(Environment.getExternalStorageDirectory(), "DCIM")
        val pictures = File(Environment.getExternalStorageDirectory(), "Pictures")

        val thumbPaths = listOf(".thumbnails", ".thumb", "thumbnails")

        listOf(dcim, pictures).forEach { root ->
            if (root.exists() && root.isDirectory) {
                root.walkTopDown().forEach { file ->
                    if (file.isDirectory && thumbPaths.contains(file.name.lowercase())) {
                        file.listFiles()?.forEach { thumb ->
                            if (thumb.isFile) onFound(JunkItem(thumb, JunkType.CACHE_FILE))
                        }
                    }
                }
            }
        }
    }

    /**
     * Scans for hidden junk inside folders starting with '.'
     */
    fun scanHiddenDotFolders(root: File, onFound: (JunkItem) -> Unit) {
        if (!root.exists() || !root.isDirectory) return

        val junkKeywords = listOf("cache", "tmp", "temp", "recycle", "junk", "thumbnail", "log")

        root.walkTopDown().maxDepth(3).forEach { file ->
            if (file.isDirectory && file.name.startsWith(".") && !SAFE_DOT_FOLDERS.contains(file.name.lowercase())) {
                val name = file.name.lowercase()
                if (junkKeywords.any { name.contains(it) }) {
                    file.listFiles()?.forEach { child ->
                        if (child.isFile) onFound(JunkItem(child, JunkType.APP_CACHE))
                    }
                }
            }
        }
    }

    /**
     * Deep Scan of system files for cache/temp folders
     */
    fun deepSystemScan(root: File, onFound: (JunkItem) -> Unit) {
        if (!root.exists() || !root.isDirectory) return

        root.walkTopDown().maxDepth(4).forEach { file ->
            if (file.isFile && JUNK_EXTENSIONS.any { file.name.lowercase().endsWith(it) }) {
                onFound(JunkItem(file, JunkType.APP_CACHE, isSelected = true))
            }
        }
    }
}
