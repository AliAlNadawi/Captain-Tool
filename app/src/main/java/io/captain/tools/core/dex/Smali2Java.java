package io.captain.tools.core.dex;

import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.writer.builder.DexBuilder;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.smali.SmaliOptions;
import com.android.tools.smali.smali2.Smali;
import com.google.common.collect.ImmutableList;

import java.io.File;

import jadx.api.JadxArgs;
import jadx.api.JadxDecompiler;
import jadx.api.JavaClass;

public class Smali2Java {

    public static String translate(final String smali, int version, File cacheDir) {
        File tmp = null;
        try {
            if (smali == null || smali.trim().isEmpty()) {
                return "// Error: Smali code is empty";
            }

            // 1. Safe Temporary File
            tmp = File.createTempFile("decompile_" + System.currentTimeMillis(), ".dex", cacheDir);

            // 2. Assemble Smali (Robust detection of version)
            int targetVersion = version;
            if (targetVersion < 35) targetVersion = 35; 
            
            ClassDef classDef;
            try {
                // Use default options for better stability
                classDef = Smali.assemble(smali, new SmaliOptions(), targetVersion);
            } catch (Exception e) {
                return "// [SMALI ASSEMBLY ERROR]\n" +
                       "// The Smali code is syntactically invalid or incompatible with API " + targetVersion + ".\n" +
                       "// Detailed Error: " + e.getMessage();
            }

            // 3. Write to DEX using standard Opcodes
            try {
                // Captain Fix: Use Default Opcodes to support modern Android instructions
                // and ignore minor errors to ensure DEX generation success.
                DexPool pool = new DexPool(Opcodes.getDefault());
                pool.internClass(classDef);
                pool.writeTo(new FileDataStore(tmp));
            } catch (Exception e) {
                return "// [DEX GENERATION ERROR]\n" +
                       "// Failed to create temporary DEX file for JADX.\n" +
                       "// Detailed Error: " + e.getMessage();
            }

            // 4. Decompile using JADX (Industrial Grade)
            JadxArgs args = new JadxArgs();
            args.setSkipResources(true);
            args.setShowInconsistentCode(true);
            args.setThreadsCount(1); // Reduce memory usage on mobile
            args.setInputFiles(ImmutableList.of(tmp));
            
            try (jadx.api.JadxDecompiler decompiler = new jadx.api.JadxDecompiler(args)) {
                decompiler.load();
                java.util.List<JavaClass> classes = decompiler.getClasses();
                
                if (classes.isEmpty()) {
                    return "// JADX: The DEX file was generated but contains no classes.\n// Smali size: " + smali.length();
                }

                StringBuilder sb = new StringBuilder();
                for (JavaClass cls : classes) {
                    // Captain Fix: Force decompile task before getting code
                    cls.decompile();
                    String code = cls.getCode();
                    if (code != null) {
                        sb.append(code).append("\n\n");
                    }
                }
                
                String result = sb.toString().trim();
                return result.isEmpty() ? "// JADX: Decompilation finished but output was empty." : result;
            }
        } catch (Throwable t) {
            return "// Fatal Decompiler Error:\n// " + t.getMessage() + "\n\n/* Stack Trace:\n" + io.captain.tools.util.ZLog.getStackTraceString(t) + "\n*/";
        } finally {
            if (tmp != null && tmp.exists()) {
                tmp.delete();
            }
        }
    }
}
