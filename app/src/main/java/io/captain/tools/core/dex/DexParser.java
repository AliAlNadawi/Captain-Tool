package io.captain.tools.core.dex;

import io.captain.tools.core.system.TaskScheduler;
import io.captain.tools.ZApp;
import io.captain.tools.util.FileUtils;
import io.captain.tools.util.UIUtils;
import io.captain.tools.model.FileModel;

import io.captain.tools.util.ZLog;
import android.util.LruCache;
import org.antlr.runtime.CommonTokenStream;
import com.android.tools.smali.baksmali.BaksmaliOptions;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MultiDexContainer;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction21c;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction31c;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import com.android.tools.smali.dexlib2.writer.builder.DexBuilder;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.smali2.Smali;
import com.android.tools.smali.smali.SmaliOptions;
import com.android.tools.smali.smali.smaliFlexLexer;
import com.android.tools.smali.smali.smaliParser;
import com.android.tools.smali.smali.smaliTreeWalker;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public class DexParser {

    private static final String ENGINE_TAG = "[Z-DexEngine]";

    private static boolean isNativeLoaded = false;
    static {
        try {
            System.loadLibrary("zcore");
            isNativeLoaded = true;
        } catch (UnsatisfiedLinkError e) {
            io.captain.tools.util.ZLog.e("Failed to load native library zcore: " + e.getMessage());
        }
    }

    public static class CompilationException extends Exception {
        public final io.captain.tools.model.CompilationError error;
        public CompilationException(io.captain.tools.model.CompilationError error) {
            super(error.message);
            this.error = error;
        }
    }

    public static class PerformanceTracker {
        private final long startTime;
        private final String operation;
        private long lastCheckpoint;

        public PerformanceTracker(String operation) {
            this.operation = operation;
            this.startTime = System.currentTimeMillis();
            this.lastCheckpoint = startTime;
            io.captain.tools.util.ZLog.i("▶ START: " + operation);
        }

        public void checkpoint(String step) {
            long now = System.currentTimeMillis();
            io.captain.tools.util.ZLog.d(String.format("   ▪ %-20s: %d ms", step, (now - lastCheckpoint)));
            lastCheckpoint = now;
        }

        public void finish(String result, String details) {
            long total = System.currentTimeMillis() - startTime;
            io.captain.tools.util.ZLog.i(String.format("▐▐▐ FINISH [%s] in %d ms", operation, total));
            io.captain.tools.util.ZLog.i("▐▐▐ RESULT: " + result);
            if (details != null && !details.isEmpty()) {
                io.captain.tools.util.ZLog.i("▐▐▐ WHY: " + details);
            }
        }
    }

    public static native boolean nativeQuickSearch(String dexPath, String query);

    private static final LruCache<String, com.android.tools.smali.dexlib2.iface.ClassDef> compilationCache =
            new LruCache<>(100);

    private static final LruCache<String, DexSnapshot> snapshotCache =
            new LruCache<>(15); // Reduced for memory efficiency, using lazy indexing instead

    public static void clearCaches() {
        compilationCache.evictAll();
        snapshotCache.evictAll();
        io.captain.tools.util.ZLog.d("Caches cleared successfully");
    }

    public static void init(android.content.Context context) {
    }

    private static String getSnapshotKey(String path) {
        String normalizedPath = FileUtils.getNormalizedPath(path);
        File file;
        String entry = null;

        if (normalizedPath.contains("!")) {
            String[] parts = normalizedPath.split("!", 2);
            file = new File(parts[0]);
            entry = parts[1];
        } else {
            file = new File(normalizedPath);
        }

        try {
            byte[] headerSignature = new byte[20];
            try (FileInputStream fis = new FileInputStream(file)) {
                if (entry != null) {
                    try (ZipFile zip = new ZipFile(file)) {
                        ZipEntry zipEntry = zip.getEntry(entry);
                        if (zipEntry != null) {
                            try (InputStream is = zip.getInputStream(zipEntry)) {
                                is.skip(12);
                                is.read(headerSignature);
                            }
                        }
                    }
                } else {
                    fis.skip(12);
                    fis.read(headerSignature);
                }
                return bytesToHex(headerSignature);
            }
        } catch (Exception e) {
            return normalizedPath;
        }
    }

    public static void prepareSnapshot(String dexPath) {
        TaskScheduler.submit(new TaskScheduler.Task("Snapshot Background Indexing", TaskScheduler.Priority.LOW, "BackgroundSnapshot") {
            @Override
            public void onExecute() throws Exception {
                getSnapshot(dexPath);
            }
        });
    }

    public static DexSnapshot getSnapshot(String dexPath) {
        try {
            String key = getSnapshotKey(dexPath);
            DexSnapshot snapshot = snapshotCache.get(key);
            if (snapshot == null) {
                loadDex(dexPath); // This populates the cache
                snapshot = snapshotCache.get(key);
            }
            return snapshot;
        } catch (Exception e) {
            return null;
        }
    }

    public static List<ClassInfo> getClassInfoList(String dexPath, boolean lazy) throws IOException {
        // Trigger snapshot creation if not exists
        if (!lazy) {
            prepareSnapshot(dexPath);
        }
        List<ClassInfo> classes = new ArrayList<>();
        DexFile dex = loadDex(dexPath);
        for (ClassDef classDef : dex.getClasses()) {
            ClassInfo info = new ClassInfo();
            info.descriptor = classDef.getType();
            if (!lazy) {
                info.accessFlags = classDef.getAccessFlags();
            }
            classes.add(info);
        }
        return classes;
    }

    public static List<ClassInfo> getClassInfoList(String dexPath) throws IOException {
        return getClassInfoList(dexPath, false);
    }

    public static class ClassInfo {
        public String descriptor;
        public int accessFlags;

        public boolean isInterface() {
            return (accessFlags & 0x0200) != 0;
        }
        public boolean isEnum() {
            return (accessFlags & 0x4000) != 0;
        }
        public boolean isAbstract() {
            return (accessFlags & 0x0400) != 0;
        }
    }

    public static List<String> getClassList(String dexPath) throws IOException {
        List<String> classes = new ArrayList<>();
        DexFile dex = loadDex(dexPath);
        for (ClassDef classDef : dex.getClasses()) {
            classes.add(classDef.getType());
        }
        return classes;
    }

    public static String decompileClass(String dexPath, String classDescriptor) throws IOException {
        return DexDecompiler.decompileClass(dexPath, classDescriptor, path -> {
            try { return loadDex(path); } catch (IOException e) { throw new RuntimeException(e); }
        });
    }

    public static String decompileClassDef(ClassDef classDef) throws IOException {
        return DexDecompiler.decompileClassDef(classDef);
    }

    public static DexFile loadDex(String path) throws IOException {
        String normalizedPath = FileUtils.getNormalizedPath(path);
        File file;
        String entry = null;

        if (normalizedPath.contains("!")) {
            String[] parts = normalizedPath.split("!", 2);
            file = new File(parts[0]);
            entry = parts[1];
        } else {
            file = new File(normalizedPath);
        }

        // Phase 1: Content-Based Indexing
        // Instead of using path as key, we use the SHA-1 signature from the DEX header
        String contentKey = null;
        byte[] headerSignature = new byte[20];
        try (FileInputStream fis = new FileInputStream(file)) {
            if (entry != null) {
                try (ZipFile zip = new ZipFile(file)) {
                    ZipEntry zipEntry = zip.getEntry(entry);
                    if (zipEntry != null) {
                        try (InputStream is = zip.getInputStream(zipEntry)) {
                            is.skip(12); // Skip magic, checksum
                            is.read(headerSignature);
                        }
                    }
                }
            } else {
                fis.skip(12);
                fis.read(headerSignature);
            }
            contentKey = bytesToHex(headerSignature);
        } catch (Exception e) {
            io.captain.tools.util.ZLog.w("Failed to calculate content key: " + e.getMessage());
            contentKey = normalizedPath; // Fallback to path
        }

        if (snapshotCache.get(contentKey) != null) {
            return snapshotCache.get(contentKey).getDexFile();
        }

        Opcodes opcodes = Opcodes.getDefault();
        DexFile dexFile;
        if (entry != null) {
            MultiDexContainer<? extends DexFile> container = DexFileFactory.loadDexContainer(file, opcodes);
            MultiDexContainer.DexEntry<? extends DexFile> dexEntry = container.getEntry(entry);
            if (dexEntry == null) throw new IOException("Entry not found: " + entry);
            dexFile = dexEntry.getDexFile();
        } else {
            dexFile = DexFileFactory.loadDexFile(file, opcodes);
        }

        if (dexFile instanceof com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile) {
            snapshotCache.put(contentKey, new DexSnapshot((com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile) dexFile));
        }

        return dexFile;
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    public interface ProgressCallback {
        void onProgress(long current, long total, String status);
    }

    public static void saveClasses(String dexPath, Map<String, String> modifiedClasses, ProgressCallback callback) throws Exception {
        saveClasses(dexPath, modifiedClasses, () -> false, callback);
    }

    public static void saveClasses(String dexPath, Map<String, String> modifiedClasses, java.util.function.BooleanSupplier isCancelled, ProgressCallback callback) throws Exception {
        if (!ExecutionLock.tryLock(ExecutionLock.State.SAVING_DEX, 5000)) {
            throw new Exception("Another operation is in progress. Please wait.");
        }
        try {
            // Ensure snapshot exists before starting save pipeline
            String contentKey = getSnapshotKey(dexPath);
            if (snapshotCache.get(contentKey) == null) {
                if (callback != null) callback.onProgress(0, 100, "Indexing DEX...");
                loadDex(dexPath);
            }

            if (dexPath.contains("!")) {
                String[] parts = dexPath.split("!", 2);
                File apkFile = new File(parts[0]);
                String entryName = parts[1];
                java.util.Map<String, java.util.Map<String, String>> batch = new java.util.HashMap<>();
                batch.put(entryName, modifiedClasses);
                saveMultipleDexInternal(apkFile, batch, isCancelled, callback);
            } else {
                File workDexFile = new File(dexPath);
                byte[] dexData = readAllBytes(new FileInputStream(workDexFile));
                File finalTempDex = applyAdaptivePatchingInternal(null, "single", dexData, modifiedClasses, Opcodes.getDefault(), workDexFile.getParentFile(), isCancelled);
                if (finalTempDex != null) {
                    try {
                        if (callback != null) callback.onProgress(90, 100, "Writing DEX...");
                        FileUtils.copyFile(finalTempDex, workDexFile);
                    } finally {
                        finalTempDex.delete();
                    }
                }
            }
            clearCaches();
        } finally {
            ExecutionLock.unlock();
        }
    }

    public static void saveMultipleDex(File apkFile, Map<String, Map<String, String>> dexUpdates, ProgressCallback callback) throws Exception {
        saveMultipleDex(apkFile, dexUpdates, () -> false, callback);
    }

    public static void saveMultipleDex(File apkFile, Map<String, Map<String, String>> dexUpdates, java.util.function.BooleanSupplier isCancelled, ProgressCallback callback) throws Exception {
        if (!ExecutionLock.tryLock(ExecutionLock.State.SAVING_DEX, 5000)) {
            throw new Exception("Another operation is in progress. Please wait.");
        }
        try {
            saveMultipleDexInternal(apkFile, dexUpdates, isCancelled, callback);
        } finally {
            ExecutionLock.unlock();
        }
    }

    private static void saveMultipleDexInternal(File apkFile, Map<String, Map<String, String>> dexUpdates, java.util.function.BooleanSupplier isCancelled, ProgressCallback callback) throws Exception {
        long savePipelineStart = System.currentTimeMillis();
        Opcodes opcodes = Opcodes.getDefault();
        File tempDir = apkFile.getParentFile();
        Map<String, File> newDexFiles = new java.util.HashMap<>();

        // Pre-verify and generate snapshots for all target DEX entries
        int count = 0;
        int total = dexUpdates.size();
        for (String entryName : dexUpdates.keySet()) {
            if (callback != null) callback.onProgress(count++, total, "Preparing " + entryName + "...");
            String fullPath = apkFile.getAbsolutePath() + "!" + entryName;
            String contentKey = getSnapshotKey(fullPath);
            if (snapshotCache.get(contentKey) == null) {
                loadDex(fullPath);
            }
        }

        // Use a temporary APK only if native injection fails or is not available.
        // For MT-Style speed, we should ideally inject in-place if the file system allows.
        // But for safety, we work on a single temporary APK copy if needed.
        
        try {
            count = 0;
            for (Map.Entry<String, Map<String, String>> entry : dexUpdates.entrySet()) {
                if (isCancelled.getAsBoolean()) throw new Exception("Operation cancelled");
                String entryName = entry.getKey();
                if (callback != null) callback.onProgress(count++, total, "Patching " + entryName + "...");
                Map<String, String> modifiedClasses = entry.getValue();
                byte[] dexData = extractDexData(apkFile, entryName);
                File finalDexFile = applyAdaptivePatchingInternal(apkFile, entryName, dexData, modifiedClasses, opcodes, tempDir, isCancelled);
                newDexFiles.put(entryName, finalDexFile);
            }

            if (callback != null) callback.onProgress(total, total, "Updating APK Package...");
            
            // PRO-OPTIMIZATION: updateZipEntries already handles streaming or native if available.
            // We NO LONGER copy the entire APK here manually. FileUtils will do it efficiently.
            if (!io.captain.tools.util.FileUtils.updateZipEntries(apkFile, newDexFiles)) {
                throw new java.io.IOException("Failed to update APK entries");
            }

            clearCaches();
            io.captain.tools.util.ZLog.i("DEX Save Pipeline completed successfully in " + (System.currentTimeMillis() - savePipelineStart) + "ms");
        } finally {
            for (File f : newDexFiles.values()) if (f != null && f.exists()) f.delete();
        }
    }

    public static byte[] extractDexData(File apkFile, String entryName) throws IOException {
        try (ZipFile zip = new ZipFile(apkFile)) {
            ZipEntry zipEntry = zip.getEntry(entryName);
            if (zipEntry == null) throw new IOException("Entry missing: " + entryName);
            long size = zipEntry.getSize();
            if (size > 0) {
                int len = (int) size;
                byte[] bytes = new byte[len];
                try (InputStream is = zip.getInputStream(zipEntry)) {
                    int offset = 0;
                    while (offset < len) {
                        int read = is.read(bytes, offset, len - offset);
                        if (read == -1) break;
                        offset += read;
                    }
                }
                return bytes;
            }
            try (InputStream is = zip.getInputStream(zipEntry)) {
                return readAllBytes(is);
            }
        }
    }

    private static File applyAdaptivePatchingInternal(File apkFile, String entryName, byte[] dexData, Map<String, String> modifiedClasses, Opcodes opcodes, File tempDir, java.util.function.BooleanSupplier isCancelled) throws Exception {
        PerformanceTracker tracker = new PerformanceTracker("Safe DEX Build (" + entryName + ")");
        
        // Use Rebuild directly for stability as requested by the user.
        File workDexFile = File.createTempFile("work_", ".dex", tempDir);
        try (FileOutputStream fos = new FileOutputStream(workDexFile)) {
            fos.write(dexData);
        }
        
        try {
            File rebuilt = rebuildDex(workDexFile, modifiedClasses, opcodes, tempDir);
            tracker.finish("FULL_REBUILD", "Built using dexlib2 for maximum stability.");
            return rebuilt;
        } finally {
            workDexFile.delete();
        }
    }

    private static void finalizeZipUpdate(File apkFile, Map<String, File> newDexFiles, long savePipelineStart) throws Exception {
        if (!FileUtils.updateZipEntries(apkFile, newDexFiles)) throw new IOException("Failed to update APK");
    }

    public static byte[] readAllBytes(InputStream is) throws IOException {
        if (is instanceof FileInputStream) {
            FileInputStream fis = (FileInputStream) is;
            java.nio.channels.FileChannel channel = fis.getChannel();
            long size = channel.size();
            if (size > 25 * 1024 * 1024) { // 25MB threshold for mmap
                io.captain.tools.util.ZLog.d("🚀 LARGE_FILE_DETECTED: Using Memory Mapping for performance.");
                java.nio.MappedByteBuffer buffer = channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, size);
                byte[] bytes = new byte[(int) size];
                buffer.get(bytes);
                return bytes;
            }
        }
        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[64 * 1024]; // 64KB buffer for standard read
        int len;
        while ((len = is.read(buffer)) > -1) baos.write(buffer, 0, len);
        return baos.toByteArray();
    }

    private static File rebuildDex(File originalDexFile, Map<String, String> modifiedClasses, Opcodes opcodes, File tempDir) throws Exception {
        io.captain.tools.util.ZLog.d("🔄 HIGH_SPEED_REBUILD_TRIGGERED (AdvancedDexEngine)");
        byte[] originalData = FileUtils.readBytes(originalDexFile);
        
        // Use AdvancedDexEngine for parallel rebuilding
        byte[] rebuiltData = AdvancedDexEngine.rebuildSingleDex(originalData, modifiedClasses, opcodes, null);
        
        File finalTempDex = File.createTempFile("rebuilt_", ".dex", tempDir);
        try (FileOutputStream fos = new FileOutputStream(finalTempDex)) {
            fos.write(rebuiltData);
        }
        return finalTempDex;
    }


    private static byte[] compileToRawClass(String descriptor, String smaliCode, Opcodes opcodes) {
        try {
            ClassDef classDef = Smali.assemble(smaliCode, new SmaliOptions(), opcodes.api);
            if (classDef == null) return null;
            return extractRawClassData(classDef, opcodes);
        } catch (Exception e) {
            io.captain.tools.util.ZLog.e("Failed to compile raw class: " + e.getMessage());
            return null;
        }
    }

    private static byte[] extractRawClassData(ClassDef classDef, Opcodes opcodes) {
        try {
            com.android.tools.smali.dexlib2.writer.pool.DexPool pool = new com.android.tools.smali.dexlib2.writer.pool.DexPool(opcodes);
            pool.internClass(classDef);
            com.android.tools.smali.dexlib2.writer.io.MemoryDataStore store = new com.android.tools.smali.dexlib2.writer.io.MemoryDataStore();
            pool.writeTo(store);
            // Phase 2: Instead of just returning class data, return the entire minimal DEX
            // This allows the native remapper to access the local String and Type pools
            return store.getData();
        } catch (Exception e) {
            io.captain.tools.util.ZLog.e("Failed to extract raw class data: " + e.getMessage());
        }
        return null;
    }
}
