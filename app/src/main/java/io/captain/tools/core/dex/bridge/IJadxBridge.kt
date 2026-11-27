package io.captain.tools.core.dex.bridge

import java.io.File

/**
 * Loose-coupling bridge interface for JADX Java decompilation pipeline.
 * Allows heavy JADX decompilation engine to be loaded on-demand via sub-DEX module.
 */
interface IJadxBridge {

    /**
     * Decompiles a single DEX or APK file into Java source files in the specified target directory.
     */
    @Throws(Exception::class)
    fun decompileToFolder(apkOrDexFile: File, outputFolder: File, progressCallback: ((Int, Int) -> Unit)?): Boolean

    /**
     * Decompiles a single class descriptor from a DEX file into Java source string.
     */
    @Throws(Exception::class)
    fun decompileSingleClass(apkOrDexFile: File, classDescriptor: String): String?

    /**
     * Returns true if the JADX bridge engine is available and loaded.
     */
    fun isAvailable(): Boolean
}
