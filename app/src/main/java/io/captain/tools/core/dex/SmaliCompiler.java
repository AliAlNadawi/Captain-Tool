package io.captain.tools.core.dex;

import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.writer.builder.DexBuilder;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.smali.SmaliOptions;
import com.android.tools.smali.smali2.Smali;

import java.io.File;
import java.util.List;

/**
 * Robust Smali to DEX compiler using the integrated smali library.
 */
public class SmaliCompiler {

    public static void compile(List<String> smaliCodes, File outputDex) throws Exception {
        SmaliOptions options = new SmaliOptions();
        options.apiLevel = 24; // Min SDK
        
        DexBuilder dexBuilder = new DexBuilder(Opcodes.forApi(options.apiLevel));
        
        for (int i = 0; i < smaliCodes.size(); i++) {
            String code = smaliCodes.get(i);
            try {
                ClassDef classDef = Smali.assemble(code, options);
                if (classDef == null) {
                    throw new RuntimeException("Smali assembly failed for class " + i + " (ClassDef is null)");
                }
                dexBuilder.internClassDef(classDef);
            } catch (Exception e) {
                io.captain.tools.util.ZLog.e("Smali Compilation Error at class index " + i);
                io.captain.tools.util.ZLog.e("Code causing error:\n" + code);
                io.captain.tools.util.ZLog.e("Exception: " + e.getMessage());
                throw new Exception("Smali Error at class [" + i + "]: " + e.getMessage());
            }
        }
        
        dexBuilder.writeTo(new FileDataStore(outputDex));
    }
}
