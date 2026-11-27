package io.captain.tools.core.dex.bridge

/**
 * Loose-coupling bridge interface for Smali assembly, Baksmali disassembly, and DexBuilder operations.
 * Allows heavy Smali/Baksmali engine to be dynamically loaded on-demand via sub-DEX modules or fallback locally.
 */
interface ISmaliEngineBridge {

    /**
     * Assembles a single Smali source code string into raw DEX bytecode.
     */
    @Throws(Exception::class)
    fun assembleSmali(smaliCode: String, apiLevel: Int): ByteArray

    /**
     * Disassembles a class definition or DEX class bytecode into human-readable Smali format.
     */
    @Throws(Exception::class)
    fun disassembleClass(classDefData: Any, options: Any?): String

    /**
     * Rebuilds or patches a DEX file with modified Smali classes in parallel.
     */
    @Throws(Exception::class)
    fun rebuildDex(
        originalDexBytes: ByteArray,
        modifiedClasses: Map<String, String>,
        options: Any?
    ): ByteArray

    /**
     * Returns true if the bridge engine is active and ready.
     */
    fun isAvailable(): Boolean
}
