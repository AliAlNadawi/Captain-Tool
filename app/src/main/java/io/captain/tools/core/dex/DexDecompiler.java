package io.captain.tools.core.dex;

import com.android.tools.smali.baksmali.BaksmaliOptions;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import org.jf.util.IndentingWriter;

import java.io.IOException;
import java.io.StringWriter;

/**
 * Handles Smali decompilation logic for DEX classes.
 */
public class DexDecompiler {

    public static String decompileClass(String dexPath, String classDescriptor, java.util.function.Function<String, DexFile> dexLoader) throws IOException {
        DexFile dex = dexLoader.apply(dexPath);
        for (ClassDef classDef : dex.getClasses()) {
            if (classDef.getType().equals(classDescriptor)) {
                return decompileClassDef(classDef);
            }
        }
        return null;
    }

    public static String decompileClassDef(ClassDef classDef) throws IOException {
        try {
            return io.captain.tools.core.dex.dde.EngineFactory.getSmaliEngine(null).disassembleClass(classDef, new BaksmaliOptions());
        } catch (Exception e) {
            StringWriter stringWriter = new StringWriter();
            BaksmaliOptions options = new BaksmaliOptions();
            com.android.tools.smali.baksmali.Adaptors.ClassDefinition classDefinition = new com.android.tools.smali.baksmali.Adaptors.ClassDefinition(options, classDef);
            com.android.tools.smali.baksmali.formatter.BaksmaliWriter writer = new com.android.tools.smali.baksmali.formatter.BaksmaliWriter(new IndentingWriter(stringWriter));
            classDefinition.writeTo(writer);
            return stringWriter.toString();
        }
    }
}
