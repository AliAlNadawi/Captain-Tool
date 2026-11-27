package io.captain.tools.core.dex.bridge

import io.captain.tools.util.ZLog
import jadx.api.JadxArgs
import jadx.api.JadxDecompiler
import java.io.File

/**
 * Local direct compiled implementation of IJadxBridge.
 * Acts as the default compiled bridge for JADX Java decompilation pipeline.
 */
class DefaultJadxBridge : IJadxBridge {

    override fun decompileToFolder(
        apkOrDexFile: File,
        outputFolder: File,
        progressCallback: ((Int, Int) -> Unit)?
    ): Boolean {
        return try {
            ZLog.i("⚡ [DefaultJadxBridge] Decompiling ${apkOrDexFile.name} to ${outputFolder.name}...")
            val args = JadxArgs().apply {
                inputFiles.add(apkOrDexFile)
                outDir = outputFolder
            }
            val decompiler = JadxDecompiler(args)
            decompiler.load()
            val classes = decompiler.classes
            val total = classes.size
            var current = 0
            for (cls in classes) {
                current++
                progressCallback?.invoke(current, total)
            }
            decompiler.save()
            true
        } catch (e: Exception) {
            ZLog.e("❌ [DefaultJadxBridge] Decompilation error: ${e.message}", e)
            false
        }
    }

    override fun decompileSingleClass(apkOrDexFile: File, classDescriptor: String): String? {
        return try {
            val args = JadxArgs().apply {
                inputFiles.add(apkOrDexFile)
            }
            val decompiler = JadxDecompiler(args)
            decompiler.load()
            val targetCls = decompiler.classes.find { 
                it.fullName == classDescriptor || it.rawName == classDescriptor 
            }
            targetCls?.code
        } catch (e: Exception) {
            ZLog.e("❌ [DefaultJadxBridge] Single class decompilation error: ${e.message}", e)
            null
        }
    }

    override fun isAvailable(): Boolean = true
}
