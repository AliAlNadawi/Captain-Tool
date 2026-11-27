package io.captain.tools.core.dex.dde

import io.captain.tools.util.ZLog
import java.io.File
import java.io.FileInputStream

/**
 * ModuleVerifier: Validates magic headers and file integrity of sub-DEX modules before dynamic classloading.
 */
object ModuleVerifier {

    private val DEX_MAGIC_HEADER = byteArrayOf(0x64, 0x65, 0x78, 0x0a) // "dex\n"

    /**
     * Verifies that the file is a valid DEX file.
     */
    @JvmStatic
    fun verifyDexFile(dexFile: File?): Boolean {
        if (dexFile == null || !dexFile.exists() || dexFile.length() < 36) {
            ZLog.w("⚠️ [ModuleVerifier] Invalid DEX file size or null reference.")
            return false
        }

        return try {
            FileInputStream(dexFile).use { input ->
                val header = ByteArray(4)
                val read = input.read(header)
                if (read == 4 && header.contentEquals(DEX_MAGIC_HEADER)) {
                    true
                } else {
                    ZLog.e("❌ [ModuleVerifier] File '${dexFile.name}' does not contain valid DEX magic header.")
                    false
                }
            }
        } catch (e: Exception) {
            ZLog.e("❌ [ModuleVerifier] Exception verifying DEX file '${dexFile.name}': ${e.message}", e)
            false
        }
    }
}
