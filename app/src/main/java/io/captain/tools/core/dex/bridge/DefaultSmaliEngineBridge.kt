package io.captain.tools.core.dex.bridge

import com.android.tools.smali.baksmali.Adaptors.ClassDefinition
import com.android.tools.smali.baksmali.BaksmaliOptions
import com.android.tools.smali.baksmali.formatter.BaksmaliWriter
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.writer.builder.DexBuilder
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore
import com.android.tools.smali.smali.SmaliOptions
import com.android.tools.smali.smali2.Smali
import io.captain.tools.core.dex.AdvancedDexEngine
import io.captain.tools.util.ZLog
import org.jf.util.IndentingWriter
import java.io.StringWriter

/**
 * Local direct compiled implementation of ISmaliEngineBridge.
 * Acts as the default compiled bridge for Smali/Baksmali operations.
 */
class DefaultSmaliEngineBridge : ISmaliEngineBridge {

    override fun assembleSmali(smaliCode: String, apiLevel: Int): ByteArray {
        val opcodes = Opcodes.forApi(apiLevel)
        val dexBuilder = DexBuilder(opcodes)
        val smaliOptions = SmaliOptions().apply {
            this.apiLevel = apiLevel
        }
        val classDef = Smali.assemble(smaliCode, smaliOptions, apiLevel)
        dexBuilder.internClassDef(classDef)
        val memoryDataStore = MemoryDataStore()
        dexBuilder.writeTo(memoryDataStore)
        return memoryDataStore.getBuffer()
    }

    override fun disassembleClass(classDefData: Any, options: Any?): String {
        if (classDefData !is ClassDef) {
            throw IllegalArgumentException("Expected ClassDef instance")
        }
        val stringWriter = StringWriter()
        val baksmaliOptions = (options as? BaksmaliOptions) ?: BaksmaliOptions()
        val classDefinition = ClassDefinition(baksmaliOptions, classDefData)
        val writer = BaksmaliWriter(IndentingWriter(stringWriter))
        classDefinition.writeTo(writer)
        return stringWriter.toString()
    }

    override fun rebuildDex(
        originalDexBytes: ByteArray,
        modifiedClasses: Map<String, String>,
        options: Any?
    ): ByteArray {
        ZLog.i("⚡ [DefaultSmaliBridge] Rebuilding DEX with ${modifiedClasses.size} modified classes...")
        val compOptions = (options as? AdvancedDexEngine.CompilationOptions) ?: AdvancedDexEngine.CompilationOptions()
        val opcodes = Opcodes.forApi(35)
        return AdvancedDexEngine.rebuildSingleDex(originalDexBytes, modifiedClasses, opcodes, compOptions)
    }

    override fun isAvailable(): Boolean = true
}
