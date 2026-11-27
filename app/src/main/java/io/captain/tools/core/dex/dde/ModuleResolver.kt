package io.captain.tools.core.dex.dde

import android.content.Context
import io.captain.tools.util.ZLog
import java.io.File
import java.io.FileOutputStream

/**
 * ModuleResolver: Resolves and locates sub-DEX engine modules in assets/dex/ or local code cache.
 */
object ModuleResolver {

    const val MODULE_SMALI = "smali_engine.dex"
    const val MODULE_JADX = "jadx_engine.dex"

    /**
     * Resolves and extracts the sub-DEX module from assets to codeCacheDir if needed.
     */
    @JvmStatic
    fun resolveModule(context: Context, moduleName: String): File? {
        val cacheDir = context.codeCacheDir ?: context.cacheDir
        val targetFile = File(cacheDir, moduleName)

        return try {
            val assetPath = "dex/$moduleName"
            val assetManager = context.assets
            val assetList = assetManager.list("dex") ?: emptyArray()

            if (!assetList.contains(moduleName)) {
                ZLog.w("⚠️ [ModuleResolver] Sub-DEX module '$moduleName' not found in assets/dex/.")
                return if (targetFile.exists()) targetFile else null
            }

            // Extract asset if file doesn't exist or is outdated
            assetManager.open(assetPath).use { input ->
                val assetSize = input.available().toLong()
                if (!targetFile.exists() || targetFile.length() != assetSize) {
                    ZLog.i("📦 [ModuleResolver] Extracting sub-DEX module '$moduleName' to cache...")
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output)
                    }
                }
            }

            if (targetFile.exists() && targetFile.length() > 0) {
                targetFile
            } else {
                null
            }
        } catch (e: Exception) {
            ZLog.e("❌ [ModuleResolver] Failed to resolve module '$moduleName': ${e.message}", e)
            if (targetFile.exists()) targetFile else null
        }
    }
}
