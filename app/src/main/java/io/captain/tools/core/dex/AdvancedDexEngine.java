package io.captain.tools.core.dex;

import io.captain.tools.core.NativeEngine;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Annotation;
import com.android.tools.smali.dexlib2.iface.Field;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.MethodParameter;
import com.android.tools.smali.dexlib2.iface.debug.DebugItem;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.writer.builder.DexBuilder;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.smali2.Smali;
import com.android.tools.smali.smali.SmaliOptions;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import io.captain.tools.util.FileUtils;

/**
 * Advanced DEX Engine (Optimized)
 * Uses thread-safe DexBuilder for high-speed parallel rebuilding.
 */
public class AdvancedDexEngine implements IDexEngine {

    public interface ProgressListener {
        void onProgress(int current, int total, String message);
    }

    private volatile boolean isCancelled = false;

    @Override
    public boolean isCancelled() {
        return isCancelled;
    }

    public void stop() {
        isCancelled = true;
    }

    private static AdvancedDexEngine instance;
    public static AdvancedDexEngine getInstance() {
        if (instance == null) instance = new AdvancedDexEngine();
        return instance;
    }


    private final Map<String, String> pendingSmaliMap = new ConcurrentHashMap<>();
    private final Map<String, List<String>> dexClassMap = new LinkedHashMap<>();
    private final Map<String, String> typeToDexMap = new ConcurrentHashMap<>();
    private final Set<String> deletedClasses = ConcurrentHashMap.newKeySet();
    private final List<String> dexPaths = new ArrayList<>();
    private int dexVersion = 35;

    public static class CompilationOptions {
        public String targetDexVersion = "Keep the same";
        public boolean removeAllDebug = false;
        public boolean removeDebugSource = false;
        public boolean removeDebugLine = false;
        public boolean removeDebugParam = false;
        public boolean removeDebugPrologue = false;
        public boolean removeDebugLocal = false;
    }

    private CompilationOptions options = new CompilationOptions();

    public void setOptions(CompilationOptions options) {
        this.options = options;
    }

    public void shareFromClassTree(io.captain.tools.ui.dex.ClassTree classTree, List<String> paths) {
        if (classTree == null) return;
        dexPaths.clear();
        dexPaths.addAll(paths);
        dexClassMap.clear();
        typeToDexMap.clear();
        deletedClasses.clear();

        this.dexVersion = classTree.dexVersion;
        if (classTree.typeToDexMap != null) {
            typeToDexMap.putAll(classTree.typeToDexMap);
        }
        if (classTree.dexClassMap != null) {
            dexClassMap.putAll(classTree.dexClassMap);
        }
        io.captain.tools.util.ZLog.i("🚀 [DEX Engine] Shared " + typeToDexMap.size() + " types directly from ClassTree in 0ms!");
    }

    public void loadMultiDex(List<String> paths) throws Exception {
        io.captain.tools.util.ZLog.i("🚀 [DEX Engine] Loading " + paths.size() + " DEX files...");
        dexPaths.clear();
        dexPaths.addAll(paths);
        dexClassMap.clear();
        typeToDexMap.clear();
        deletedClasses.clear();

        for (String path : paths) {
            byte[] data;
            if (path.contains("!")) {
                String[] parts = path.split("!", 2);
                data = DexParser.extractDexData(new File(parts[0]), parts[1]);
            } else {
                File file = new File(path);
                if (!file.exists()) continue;
                try (FileInputStream fis = new FileInputStream(file)) {
                    data = DexParser.readAllBytes(fis);
                }
            }

            if (data == null || data.length <= 8) continue;

            String versionStr = new String(data, 4, 3);
            try { 
                dexVersion = Integer.parseInt(versionStr); 
            } catch (Exception e) {
                dexVersion = 35;
                io.captain.tools.util.ZLog.w("Failed to parse DEX version from '" + versionStr + "', defaulting to 35");
            }

            DexBackedDexFile dexFile = new DexBackedDexFile(Opcodes.forDexVersion(dexVersion), data);
            List<String> classNames = new ArrayList<>();
            for (ClassDef cd : dexFile.getClasses()) {
                String type = cd.getType();
                typeToDexMap.put(type, path);
                classNames.add(type);
            }
            dexClassMap.put(new File(path).getName(), classNames);
        }
    }

    public ClassDef getClassDef(String type) {
        if (type == null) return null;
        String typeName = (type.length() > 2 && type.startsWith("L") && type.endsWith(";"))
                ? type.substring(1, type.length() - 1)
                : type;

        if (io.captain.tools.ui.dex.DexEliteEditorActivity.classTree != null &&
                io.captain.tools.ui.dex.DexEliteEditorActivity.classTree.classMap != null) {
            ClassDef cd = io.captain.tools.ui.dex.DexEliteEditorActivity.classTree.classMap.get(typeName);
            if (cd != null) return cd;
        }

        String path = typeToDexMap.get(type);
        if (path == null) return null;
        try {
            DexFile dexFile = DexParser.loadDex(path);
            if (dexFile != null) {
                for (ClassDef cd : dexFile.getClasses()) {
                    if (cd.getType().equals(type)) return cd;
                }
            }
        } catch (Exception e) {
            io.captain.tools.util.ZLog.e("Failed to load ClassDef for " + type, e);
        }
        return null;
    }

    public Map<String, String> getTypeToDexMap() {
        return typeToDexMap;
    }

    public void addPendingModification(String classDescriptor, String smaliCode) {
        pendingSmaliMap.put(classDescriptor, smaliCode);
    }

    public void removePendingModification(String classDescriptor) {
        pendingSmaliMap.remove(classDescriptor);
    }

    public boolean hasPendingModification(String classDescriptor) {
        return pendingSmaliMap.containsKey(classDescriptor);
    }

    public void removeClass(String classDescriptor) {

        deletedClasses.add(classDescriptor);
        pendingSmaliMap.remove(classDescriptor);
    }

    public String getSmaliCode(String classDescriptor) {
        if (pendingSmaliMap.containsKey(classDescriptor)) {
            return pendingSmaliMap.get(classDescriptor);
        }
        ClassDef cd = getClassDef(classDescriptor);
        if (cd == null) return null;
        
        // Use optimized decompiler if possible, or fall back to repository logic
        // For now, let's assume we use the original logic but need to handle types
        return null; // Will be handled by DexParser
    }

    private final Map<String, String> dexToTempMap = new ConcurrentHashMap<>();

    public Map<String, String> getDexToTempMap() {
        return dexToTempMap;
    }



    /**
     * Rebuilds a single DEX file with modified classes using high-speed parallel interning.
     */
    public static byte[] rebuildSingleDex(byte[] originalDexData, Map<String, String> modifiedSmali, Opcodes opcodes, CompilationOptions options) throws Exception {
        DexBackedDexFile originalDex = new DexBackedDexFile(opcodes, originalDexData);
        DexBuilder dexBuilder = new DexBuilder(opcodes);
        
        int targetVer = opcodes.api;
        int numThreads = Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
        ExecutorService executor = Executors.newFixedThreadPool(numThreads);
        
        Map<String, ClassDef> compiledClasses = new ConcurrentHashMap<>();
        final Exception[] threadException = {null};
        
        // Parallel Assembly of Smali
        if (modifiedSmali != null && !modifiedSmali.isEmpty()) {
            for (Map.Entry<String, String> entry : modifiedSmali.entrySet()) {
                if (threadException[0] != null) break;
                executor.execute(() -> {
                    try {
                        ClassDef cd = Smali.assemble(entry.getValue(), new SmaliOptions(), targetVer);
                        compiledClasses.put(entry.getKey(), cd);
                    } catch (Exception e) {
                        synchronized (threadException) { threadException[0] = e; }
                    }
                });
            }
        }
        
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.MINUTES);
        if (threadException[0] != null) throw threadException[0];
        
        // Parallel Interning
        executor = Executors.newFixedThreadPool(numThreads);
        for (ClassDef cd : originalDex.getClasses()) {
            if (threadException[0] != null) break;
            executor.execute(() -> {
                try {
                    ClassDef targetCd = compiledClasses.getOrDefault(cd.getType(), cd);
                    if (options != null && (options.removeAllDebug || options.removeDebugSource)) {
                        targetCd = new DebugInfoStripper(targetCd, options);
                    }
                    dexBuilder.internClassDef(targetCd);
                } catch (Exception e) {
                    synchronized (threadException) { threadException[0] = e; }
                }
            });
        }
        
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.MINUTES);
        if (threadException[0] != null) throw threadException[0];
        
        MemoryDataStore memStore = new MemoryDataStore();
        dexBuilder.writeTo(memStore);
        return memStore.getData();
    }

    public void saveAll(ProgressListener listener) throws Exception {
        io.captain.tools.util.ZLog.i("💾 [DEX Engine] Save Pipeline Started...");
        // [IRON SHIELD 3.0] Trigger lazy integrity check
        io.captain.tools.core.security.IntegrityCore.INSTANCE.ensureIntegrity();
        
        if (io.captain.tools.core.security.SecurityState.INSTANCE.isTampered()) {
            throw new SecurityException("Structural Integrity Compromised. DEX modification is locked for safety.");
        }
        
        if (dexClassMap.isEmpty()) return;

        dexToTempMap.clear();
        int totalDexFiles = dexClassMap.size();
        int currentDexCount = 0;
        
        // ... same opcode setup ...

        int targetVer = dexVersion;
        if (options.targetDexVersion != null && !options.targetDexVersion.equals("Keep the same")) {
            try { targetVer = Integer.parseInt(options.targetDexVersion); } catch (Exception ignored) {}
        }
        Opcodes opcodes = Opcodes.forDexVersion(targetVer);
        final int finalTargetVer = targetVer;

        for (Map.Entry<String, List<String>> entry : dexClassMap.entrySet()) {
            if (isCancelled) break;
            final String fileName = entry.getKey();
            List<String> classesInThisDex = entry.getValue();
            
            final int currentDexCountFinal = currentDexCount;
            if (listener != null) listener.onProgress(currentDexCountFinal, totalDexFiles, "Processing " + fileName);

            String singleModifiedType = null;
            int modifiedInThisDex = 0;
            for (String type : classesInThisDex) {
                if (pendingSmaliMap.containsKey(type)) {
                    modifiedInThisDex++;
                    singleModifiedType = type;
                }
                if (deletedClasses.contains(type)) {
                    modifiedInThisDex = 999; 
                }
            }

            if (modifiedInThisDex == 0 && !(options.removeAllDebug || options.removeDebugSource || options.removeDebugLine || 
                options.removeDebugParam || options.removeDebugPrologue || options.removeDebugLocal)) {
                currentDexCount++;
                continue;
            }

            // PRO-SPEED: Surgical Injection for single-class modifications
            if (modifiedInThisDex == 1 && !options.removeAllDebug) {
                try {
                    String fullPath = null;
                    for (String p : dexPaths) { if (p.endsWith(fileName)) { fullPath = p; break; } }
                    
                    if (fullPath != null && !fullPath.contains("!")) {
                        ClassDef assembledCd = Smali.assemble(pendingSmaliMap.get(singleModifiedType), new SmaliOptions(), finalTargetVer);
                        DexBuilder singleBuilder = new DexBuilder(opcodes);
                        singleBuilder.internClassDef(assembledCd);
                        MemoryDataStore ms = new MemoryDataStore();
                        singleBuilder.writeTo(ms);
                        
                        if (NativeEngine.nativeInjectClass(fullPath, singleModifiedType, ms.getData())) {
                            pendingSmaliMap.remove(singleModifiedType);
                            currentDexCount++;
                            continue;
                        }
                    }
                } catch (Exception e) {
                    io.captain.tools.util.ZLog.e("Surgical injection failed", e);
                }
            }

            // Optimized: Thread-safe DexBuilder allows parallel interning
            DexBuilder dexBuilder = new DexBuilder(opcodes);
            int numThreads = Runtime.getRuntime().availableProcessors();
            ExecutorService executor = Executors.newFixedThreadPool(numThreads);
            
            AtomicInteger processedCount = new AtomicInteger(0);
            int totalClasses = classesInThisDex.size();
            final Exception[] threadException = {null};

            for (String type : classesInThisDex) {
                if (isCancelled || threadException[0] != null) break;

                executor.execute(() -> {
                    if (isCancelled) return;
                    try {
                        if (deletedClasses.contains(type)) {
                            int p = processedCount.incrementAndGet();
                            if (p % 100 == 0 && listener != null) {
                                listener.onProgress(currentDexCountFinal, totalDexFiles, "Compiling " + fileName + " (" + p + "/" + totalClasses + ")");
                            }
                            return;
                        }

                        ClassDef cd;
                        if (pendingSmaliMap.containsKey(type)) {
                            try {
                                cd = Smali.assemble(pendingSmaliMap.get(type), new SmaliOptions(), finalTargetVer);
                                pendingSmaliMap.remove(type);
                            } catch (Exception e) {
                                synchronized (threadException) {
                                    threadException[0] = new Exception("COMPILE_ERROR:" + type + ":" + e.getMessage());
                                }
                                return;
                            }
                        } else {
                            cd = getClassDef(type);
                        }

                        if (cd != null) {
                            ClassDef strippedDef = cd;
                            if (options.removeAllDebug || options.removeDebugSource || options.removeDebugLine || 
                                options.removeDebugParam || options.removeDebugPrologue || options.removeDebugLocal) {
                                strippedDef = new DebugInfoStripper(cd, options);
                            }
                            
                            // INTERNING IS NOW THREAD-SAFE!
                            synchronized (dexBuilder) {
                                dexBuilder.internClassDef(strippedDef);
                            }
                        }
                        
                        int p = processedCount.incrementAndGet();
                        if (p % 100 == 0 && listener != null) {
                            listener.onProgress(currentDexCountFinal, totalDexFiles, "Compiling " + fileName + " (" + p + "/" + totalClasses + ")");
                        }
                    } catch (Exception e) {
                        synchronized (threadException) { threadException[0] = e; }
                    }
                });
            }

            executor.shutdown();
            if (!executor.awaitTermination(1, TimeUnit.HOURS)) {
                executor.shutdownNow();
            }
            
            if (isCancelled) throw new Exception("Build cancelled");
            if (threadException[0] != null) throw threadException[0];

            if (listener != null) listener.onProgress(currentDexCountFinal, totalDexFiles, "Writing " + fileName);
            io.captain.tools.util.ZLog.d("💾 [DEX Engine] Committing " + fileName + " via Native MMAP...");
            
            // ULTRA OPTIMIZED: Use MemoryDataStore + Native Mmap Write for insane speed
            MemoryDataStore memStore = new MemoryDataStore();
            dexBuilder.writeTo(memStore);
            byte[] dexBytes = memStore.getData();

            File tempBuild = File.createTempFile("build_" + fileName, ".dex");
            
            boolean success = NativeEngine.nativeWriteDexFast(dexBytes, tempBuild.getAbsolutePath());
            
            if (!success) {
                // Fallback to standard Java writing if native fails
                try (FileOutputStream fos = new FileOutputStream(tempBuild)) {
                    fos.write(dexBytes);
                }
            }

            for (String fullPath : dexPaths) {
                if (fullPath.endsWith(fileName)) {
                    dexToTempMap.put(fullPath, tempBuild.getAbsolutePath());
                    break;
                }
            }
            currentDexCount++;
        }
        deletedClasses.clear();
    }

    private static class DebugInfoStripper implements ClassDef {
        private final ClassDef delegate;
        private final CompilationOptions options;

        public DebugInfoStripper(ClassDef delegate, CompilationOptions options) {
            this.delegate = delegate;
            this.options = options;
        }

        @Override public String getType() { return delegate.getType(); }
        @Override public int getAccessFlags() { return delegate.getAccessFlags(); }
        @Override public String getSuperclass() { return delegate.getSuperclass(); }
        @Override public List<String> getInterfaces() { return delegate.getInterfaces(); }
        @Override public String getSourceFile() { 
            return options.removeDebugSource || options.removeAllDebug ? null : delegate.getSourceFile(); 
        }
        @Override public Set<? extends Annotation> getAnnotations() { return delegate.getAnnotations(); }
        @Override public Iterable<? extends Field> getStaticFields() { return delegate.getStaticFields(); }
        @Override public Iterable<? extends Field> getInstanceFields() { return delegate.getInstanceFields(); }
        @Override public Iterable<? extends Field> getFields() { return delegate.getFields(); }
        
        @Override public Iterable<? extends Method> getDirectMethods() { return wrapMethods(delegate.getDirectMethods()); }
        @Override public Iterable<? extends Method> getVirtualMethods() { return wrapMethods(delegate.getVirtualMethods()); }
        @Override public Iterable<? extends Method> getMethods() { return wrapMethods(delegate.getMethods()); }

        private Iterable<? extends Method> wrapMethods(Iterable<? extends Method> methods) {
            List<Method> wrapped = new ArrayList<>();
            for (Method m : methods) wrapped.add(new MethodStripper(m, options));
            return wrapped;
        }

        @Override public int compareTo(CharSequence o) { return delegate.getType().compareTo(o.toString()); }
        @Override public int length() { return delegate.getType().length(); }
        @Override public char charAt(int index) { return delegate.getType().charAt(index); }
        @Override public CharSequence subSequence(int start, int end) { return delegate.getType().subSequence(start, end); }
        @Override public String toString() { return delegate.getType(); }
        @Override public void validateReference() {}
    }

    private static class MethodStripper implements Method {
        private final Method delegate;
        private final CompilationOptions options;

        public MethodStripper(Method delegate, CompilationOptions options) {
            this.delegate = delegate;
            this.options = options;
        }

        @Override public String getDefiningClass() { return delegate.getDefiningClass(); }
        @Override public String getName() { return delegate.getName(); }
        @Override public List<? extends MethodParameter> getParameters() { return delegate.getParameters(); }
        @Override public List<? extends CharSequence> getParameterTypes() { return delegate.getParameterTypes(); }
        @Override public String getReturnType() { return delegate.getReturnType(); }
        @Override public int getAccessFlags() { return delegate.getAccessFlags(); }
        @Override public Set<? extends Annotation> getAnnotations() { return delegate.getAnnotations(); }
        @Override public Set<com.android.tools.smali.dexlib2.HiddenApiRestriction> getHiddenApiRestrictions() { return delegate.getHiddenApiRestrictions(); }
        
        @Override public MethodImplementation getImplementation() {
            MethodImplementation impl = delegate.getImplementation();
            if (impl == null) return null;
            return new MethodImplementationStripper(impl, options);
        }

        @Override public int compareTo(com.android.tools.smali.dexlib2.iface.reference.MethodReference o) { return delegate.compareTo(o); }
        @Override public void validateReference() {}
    }

    private static class MethodImplementationStripper implements MethodImplementation {
        private final MethodImplementation delegate;
        private final CompilationOptions options;

        public MethodImplementationStripper(MethodImplementation delegate, CompilationOptions options) {
            this.delegate = delegate;
            this.options = options;
        }

        @Override public int getRegisterCount() { return delegate.getRegisterCount(); }
        @Override public Iterable<? extends Instruction> getInstructions() { return delegate.getInstructions(); }
        @Override public List<? extends com.android.tools.smali.dexlib2.iface.TryBlock<? extends com.android.tools.smali.dexlib2.iface.ExceptionHandler>> getTryBlocks() { return delegate.getTryBlocks(); }

        @Override public Iterable<? extends DebugItem> getDebugItems() {
            if (options.removeAllDebug) return Collections.emptyList();
            List<DebugItem> filtered = new ArrayList<>();
            for (DebugItem item : delegate.getDebugItems()) {
                boolean remove = false;
                switch (item.getDebugItemType()) {
                    case com.android.tools.smali.dexlib2.DebugItemType.SET_SOURCE_FILE:
                        if (options.removeDebugSource) remove = true;
                        break;
                    case com.android.tools.smali.dexlib2.DebugItemType.LINE_NUMBER:
                        if (options.removeDebugLine) remove = true;
                        break;
                    case com.android.tools.smali.dexlib2.DebugItemType.PROLOGUE_END:
                    case com.android.tools.smali.dexlib2.DebugItemType.EPILOGUE_BEGIN:
                        if (options.removeDebugPrologue) remove = true;
                        break;
                    case com.android.tools.smali.dexlib2.DebugItemType.START_LOCAL:
                    case com.android.tools.smali.dexlib2.DebugItemType.END_LOCAL:
                    case com.android.tools.smali.dexlib2.DebugItemType.RESTART_LOCAL:
                        if (options.removeDebugLocal) remove = true;
                        break;
                }
                if (!remove) filtered.add(item);
            }
            return filtered;
        }
    }
}
