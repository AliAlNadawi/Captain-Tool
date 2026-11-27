package io.captain.tools.core.merger.manager;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.text.TextUtils;

import com.reandroid.Merger;
import com.reandroid.apk.ApkBundle;
import com.reandroid.archive.ZipAlign;
import com.reandroid.utils.io.FileUtil;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import io.captain.tools.core.NativeEngine;
import io.captain.tools.core.merger.utils.DeviceSpecsUtil;
import io.captain.tools.core.merger.utils.MergerFileUtils;

public class ApkMerger {

    public interface ProgressListener {
        void onStatusUpdate(String status);
        default void onProgress(int current, int total) {}
    }

    public interface Logger {
        void logMessage(String msg);
    }

    private final Context context;
    private final int compressionLevel;
    private final boolean signApk;
    private final boolean force;
    private final boolean useZipalign;
    private File mergedFile;
    private Uri signedApkUri;
    private Logger logger;

    public ApkMerger(Context context, int compressionLevel, boolean signApk, boolean force, boolean useZipalign) {
        this.context = context;
        this.compressionLevel = compressionLevel;
        this.signApk = signApk;
        this.force = force;
        this.useZipalign = useZipalign;
    }

    public void setLogger(Logger logger) {
        this.logger = logger;
    }

    public File getMergedFile() {
        return mergedFile;
    }

    public Uri getSignedApkUri() {
        return signedApkUri;
    }

    public boolean process(String pkgName, Uri splitAPKUri, ArrayList<Uri> uris, boolean urisAreSplitApks,
                           boolean selectSplitsForDevice, List<String> splitsUnselectedInDialog,
                           DeviceSpecsUtil deviceSpecsUtil, ProgressListener listener) throws Exception {
        
        File cacheDir = context.getCacheDir();
        boolean selectedFromInstalledApps = !TextUtils.isEmpty(pkgName);
        
        // HYPER-OPTIMIZATION: Use STORE (0) compression for maximum speed
        Merger merger = new Merger(cacheDir, context, 0); 
        merger.setLogger(new com.reandroid.apk.APKLogger() {
            @Override public void logMessage(String s) { 
                if (logger != null) logger.logMessage(s);
                if (listener != null && s != null) listener.onStatusUpdate(s);
            }
            @Override public void logError(String s, Throwable throwable) { 
                if (logger != null) logger.logMessage("Error: " + s); 
                if (listener != null) listener.onStatusUpdate("Error: " + s);
            }
            @Override public void logVerbose(String s) { 
                if (logger != null) logger.logMessage(s); 
            }
        });

        if (selectedFromInstalledApps) {
            if (listener != null) listener.onStatusUpdate(context.getString(io.captain.tools.R.string.merger_status_merging));
            try (ApkBundle bundle = new ApkBundle(0)) { // Speed: STORE
                PackageManager packageManager = context.getPackageManager();
                PackageInfo packageInfo = packageManager.getPackageInfo(pkgName, 0);
                if (packageInfo.applicationInfo != null && packageInfo.applicationInfo.sourceDir != null) {
                    bundle.loadApkDirectory(new File(packageInfo.applicationInfo.sourceDir).getParentFile());
                    // Skip external ZipAlign pass for speed
                    mergedFile = merger.run(bundle, signApk, force);
                    signedApkUri = merger.signedApk;
                    return true;
                }
                return false;
            }
        } else {
            File folder = new File(cacheDir, UUID.randomUUID().toString());
            if (!folder.mkdir()) folder = cacheDir;
            final File workingFolder = folder;
            merger.setWorkingDirectory(workingFolder);

            if (urisAreSplitApks) {
                if (listener != null) listener.onStatusUpdate(context.getString(io.captain.tools.R.string.merger_status_merging));
                List<String> splitsToNotInclude = selectSplitsForDevice
                        ? deviceSpecsUtil.getSplitsForDevice(splitAPKUri)
                        : splitsUnselectedInDialog;
                // Speed: Skip external ZipAlign
                mergedFile = merger.run(splitAPKUri, splitsToNotInclude, signApk, force);
                signedApkUri = merger.signedApk;
                return true;
            } else {
                // --- PHASE 1: PARALLEL EXTRACTION ---
                if (listener != null) listener.onStatusUpdate("Parallel Extracting...");
                
                int threads = Math.max(2, Runtime.getRuntime().availableProcessors());
                ExecutorService executor = Executors.newFixedThreadPool(threads);
                CountDownLatch latch = new CountDownLatch(uris.size());
                AtomicInteger currentCount = new AtomicInteger(0);
                final Exception[] error = {null};

                for (int i = 0; i < uris.size(); i++) {
                    final int idx = i;
                    executor.execute(() -> {
                        try {
                            Uri uri = uris.get(idx);
                            try (InputStream is = context.getContentResolver().openInputStream(uri)) {
                                String fileName = MergerFileUtils.getOriginalFileName(context, uri);
                                if (TextUtils.isEmpty(fileName)) fileName = "split_" + idx + "_.apk";
                                File dest = new File(workingFolder, fileName);
                                MergerFileUtils.copyFile(is, dest);
                            }
                            int progress = currentCount.incrementAndGet();
                            if (listener != null) listener.onProgress(progress, uris.size());
                        } catch (Exception e) {
                            error[0] = e;
                        } finally {
                            latch.countDown();
                        }
                    });
                }
                
                latch.await();
                executor.shutdown();
                if (error[0] != null) throw error[0];

                // --- PHASE 2: HYPER-SPEED MERGE (STORE MODE) ---
                if (listener != null) listener.onStatusUpdate(context.getString(io.captain.tools.R.string.merger_status_merging));
                try (ApkBundle bundle = new ApkBundle(0)) { // 0 = NO COMPRESSION
                    bundle.loadApkDirectory(workingFolder);
                    mergedFile = merger.run(bundle, signApk, force);
                    signedApkUri = merger.signedApk;
                    return true;
                }
            }
        }
    }

    public void cleanup() {
        FileUtil.deleteDirectory(context.getCacheDir());
    }
}
