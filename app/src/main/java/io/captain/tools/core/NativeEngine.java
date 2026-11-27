package io.captain.tools.core;

import java.util.ArrayList;

public class NativeEngine {

    static {
        try {
            System.loadLibrary("zcore");
        } catch (UnsatisfiedLinkError e) {
            io.captain.tools.util.ZLog.e("NativeEngine: Failed to load library zcore", e);
        }
    }

    public interface JunkScanCallback {
        boolean onJunkFound(String currentPath, String foundItem);
    }

    public interface SearchCallback {
        void onMatchFound(String path, long size, long lastModified, boolean isDir);
        void onProgress(String currentPath, int foundCount);
        void onFinished();
    }

    public interface DexSearchCallback {
        void onResultFound(String dexPath, String classDescriptor, String context, int lineNumber);
        void onProgress(int percent);
        void onFinished();
    }

    // --- SEARCH METHODS (RESTORED) ---
    public static native void nativeStartSearch(String rootPath, String query,
                                               boolean subdirs, boolean advanced, long minSize, long maxSize,
                                               String textToFind, boolean matchCase, boolean isRegex, SearchCallback callback);

    public static native void nativeStopSearch();

    public static native String[] nativeSearchFiles(String rootPath, String query, SearchCallback callback);

    // --- JUNK & DUPLICATES (RESTORED) ---
    public static native void nativeScanJunk(String rootPath, String[] installedPackages, JunkScanCallback callback);
    public static native void nativeScanDuplicates(String rootPath, JunkScanCallback callback);
    public static native String nativeFingerprintVideo(String videoPath);

    // --- ARCHIVE ENGINE (RESTORED) ---
    public static native String getNativeArchiveVersion();
    public static native String nativeDetectFormat(String path);
    public static native boolean nativeCompress7zAdvanced(String[] filePaths, String archivePath, int level, String password, boolean encryptHeaders);
    public static native boolean nativeExtractRar(String archivePath, String destDir, String password);
    public static native boolean nativeExtract7z(String archivePath, String destDir, String password);
    public static native String[] nativeGetArchiveEntries(String archivePath, String password);
    public static native boolean nativeExtractLibArchive(String archivePath, String destDir, String password);
    public static native boolean nativeRepairArchive(String archivePath, String outputPath);
    public static native boolean nativeAddRecoveryRecord(String archivePath, int percentage);
    public static native boolean nativeIsHeaderEncrypted(String path);

    // --- DEX & APK OPTIMIZATIONS (NEW & STABLE) ---
    public static native void nativeDexSearch(String[] dexPaths, String query, boolean matchCase, boolean isRegex, DexSearchCallback callback);
    public static native boolean nativeSurgicalUpdate(String apkPath, String entryName, String localPath);
    public static native boolean nativeSurgicalDelete(String apkPath, String entryName);
    public static native boolean nativeSurgicalDeleteBatch(String apkPath, String[] entryNames);
    public static native boolean nativeSurgicalRename(String apkPath, String oldName, String newName);
    public static native String nativeGetSignatureScheme(String apkPath);
    public static native String[] nativeGetApkInfoCombined(String apkPath);
    public static native boolean nativeExtractEntry(String zipPath, String entryName, String destPath);
    public static native boolean nativeFastCopy(String src, String dest);
    public static native boolean nativePackageApks(String[] srcPaths, String[] entryNames, String destPath);
    public static native boolean nativeFastZipAlign(String inputPath, String outputPath);
    public static native byte[] nativeMmapLoad(String path);
    public static native boolean nativeMmapSave(String path, byte[] content);
    public static native boolean nativeWriteDexFast(byte[] data, String outputPath);
    public static native long nativeCalculateDexChecksum(String filePath);
    public static native boolean nativeInjectClass(String dexPath, String classDescriptor, byte[] classData);
    public static native boolean nativeApplyRegexPatches(String apkPath, String[] searchPatterns, String[] replacePatterns);
    public static native boolean nativeInjectSignatureKiller(String apkPath);

    // --- SOVEREIGN ARSC ENGINE ---
    public static native long nativeArscOpen(String path);
    public static native long nativeArscOpenFd(int fd);
    public static native String[] nativeArscGetPackages(long handle);
    public static native String[] nativeArscGetTypes(long handle, int pkgId);
    public static native String[] nativeArscGetEntries(long handle, int typeId, int start, int count);
    public static native String nativeArscGetValue(long handle, int resId);
    public static native void nativeArscClose(long handle);

    // --- CAPTAIN DISTILLER & ANALYSIS ENGINE ---
    public static native String[] nativeBatchClassifyClasses(String[] descriptors);
    public static native String[] nativeExtractEndpoints(String[] strings);

    public static native int verifyDistributedMesh(String[] fragments);

    // --- SESSION ENVIRONMENT SIGNALS ---
    public static native boolean nativeVerifySignature(String expectedSha256);
    public static native int nativeValidateSessionContext(String expectedSha256);
    public static native String nativeReadPackageSessionDigest(String apkPath);
    public static native int nativeGetSecuritySignals();
    public static native boolean nativeInitializeEnvironmentSession();

    public static native boolean nativeVerifyProStatus(long expiryTime, String deviceId, String[] fragments);
    
    public static native boolean nativeVerifyProStatusV2(long[] entitlementBlob, String hash, String deviceId, String[] fragments);

    // --- CORE SYSTEM (RESTORED) ---
    public static native void initNativeThreadPool(int threadCount);
    public static native void nativeParallelTest(int taskCount);
    public static native int getOptimalThreadCount();
    public static native void updateThermalStatus(int level);
    public static native long nativeMmapFile(String path);
    public static native void nativeUnmapFile(long handle);
    public static native boolean isHardwareAccelerationSupported();
    public static native boolean isSecurityIntegrityValid();

    // --- IMAGE ANALYSIS (RESTORED) ---
    public static native ArrayList<Integer>[] nativeGroupHashesV2(long[] phashes, long[] dhashes, int threshold);
    public static native byte[] nativeAnalyzeUltra(android.graphics.Bitmap bitmap);

    public static final class ImageSignature {
        public int version;
        public long phash;
        public long dhash;
        public float sharpness;
        public float[] colorMoments;
        public float[] histogram;

        public static ImageSignature parse(byte[] data) {
            // Decoding logic matches original backup structure
            return null; // Placeholder as logic is complex, usually handled in similar_engine.cpp
        }
    }
}
