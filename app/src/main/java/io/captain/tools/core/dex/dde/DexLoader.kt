package io.captain.tools.core.dex.dde

import android.content.Context
import android.os.Build
import io.captain.tools.util.ZLog
import dalvik.system.DexClassLoader
import dalvik.system.InMemoryDexClassLoader
import java.io.File
import java.nio.ByteBuffer

/**
 * DexLoader: Instantiates ClassLoader for dynamic sub-DEX modules.
 * Uses InMemoryDexClassLoader on API 26+ (Android 8.0+) and DexClassLoader on API 24/25 (Android 7.0/7.1).
 */
object DexLoader {

    /**
     * Loads a sub-DEX module file into a dedicated ClassLoader.
     */
    @JvmStatic
    fun loadDexModule(context: Context, dexFile: File, parentClassLoader: ClassLoader): ClassLoader? {
        if (!ModuleVerifier.verifyDexFile(dexFile)) {
            ZLog.e("❌ [DexLoader] Refusing to load unverified DEX file: ${dexFile.name}")
            return null
        }

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ZLog.i("⚡ [DexLoader] Loading '${dexFile.name}' via InMemoryDexClassLoader (API ${Build.VERSION.SDK_INT})...")
                val bytes = dexFile.readBytes()
                val buffer = ByteBuffer.wrap(bytes)
                InMemoryDexClassLoader(buffer, parentClassLoader)
            } else {
                ZLog.i("⚡ [DexLoader] Loading '${dexFile.name}' via DexClassLoader (API ${Build.VERSION.SDK_INT})...")
                val optDir = context.codeCacheDir ?: context.cacheDir
                DexClassLoader(dexFile.absolutePath, optDir.absolutePath, null, parentClassLoader)
            }
        } catch (e: Exception) {
            ZLog.e("❌ [DexLoader] ClassLoader instantiation failed for '${dexFile.name}': ${e.message}", e)
            null
        }
    }
}
