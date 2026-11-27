package io.captain.tools;

import java.security.Security;
import io.captain.tools.util.SettingsManager;
import io.captain.tools.model.AppModel;
import io.captain.tools.util.FileUtils;
import io.captain.tools.ui.common.CrashActivity;
import io.captain.tools.ui.apps.AppsActivity;
import android.content.Intent;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import java.io.File;
import androidx.appcompat.app.AppCompatDelegate;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import io.captain.tools.core.system.TaskScheduler;
import io.captain.tools.core.NativeEngine;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Date;
import java.io.FileWriter;
import android.content.pm.ApplicationInfo;
import android.graphics.drawable.Drawable;
import com.bumptech.glide.Glide;
import dagger.hilt.android.HiltAndroidApp;
import io.captain.tools.util.AppIconModelLoader;

@HiltAndroidApp
public class ZApp extends Application {

    static {
        // Initialization
    }

    private static ZApp instance;
    private static io.captain.tools.ui.main.MainActivity mainActivity;

    public static void setMainActivity(io.captain.tools.ui.main.MainActivity activity) { mainActivity = activity; }
    public static io.captain.tools.ui.main.MainActivity getMainActivity() { return mainActivity; }

    private final ExecutorService backgroundExecutor = Executors.newFixedThreadPool(4);

    public ExecutorService getBackgroundExecutor() {
        return backgroundExecutor;
    }

    private static java.util.List<AppModel> cachedUserApps = null;
    private static java.util.List<AppModel> cachedSystemApps = null;
    private static boolean isPreloading = false;

    public static synchronized void preloadApps(android.content.Context context) {
        if (cachedUserApps != null || isPreloading) return;
        isPreloading = true;

        TaskScheduler.submit(new TaskScheduler.Task("Preload Apps", TaskScheduler.Priority.LOW) {
            @Override
            public void onExecute() throws Exception {
                try {
                    android.content.pm.PackageManager pm = context.getPackageManager();
                    // Get apps without heavy metadata first
                    java.util.List<android.content.pm.ApplicationInfo> all = pm.getInstalledApplications(0);

                    java.util.List<AppModel> uList = new java.util.ArrayList<>();
                    java.util.List<AppModel> sList = new java.util.ArrayList<>();

                    for (android.content.pm.ApplicationInfo info : all) {
                        try {
                            String label = info.loadLabel(pm).toString();
                            // Pre-calculate size in background
                            java.io.File file = new java.io.File(info.publicSourceDir);
                            long length = file.exists() ? file.length() : 0;
                            String size = FileUtils.formatSize(length);
                            
                            String ver = "V?";
                            android.content.pm.PackageInfo pi = null;
                            try {
                                pi = pm.getPackageInfo(info.packageName, 0);
                                if (pi != null) ver = "V" + pi.versionName;
                            } catch (Exception e) {
                                io.captain.tools.util.ZLog.e("Failed to get version for: " + info.packageName);
                            }
                            
                            AppModel m = new AppModel(label, info, size, ver);
                            m.rawSize = length;
                            if (pi != null) {
                                m.installTime = pi.firstInstallTime;
                                m.lastUpdated = pi.lastUpdateTime;
                            }
                            m.isSplit = (info.splitSourceDirs != null && info.splitSourceDirs.length > 0);
                            m.targetSdk = info.targetSdkVersion;
                            m.minSdk = info.minSdkVersion;
                            
                            // Detect architecture from nativeLibraryDir
                            if (info.nativeLibraryDir != null) {
                                if (info.nativeLibraryDir.contains("arm64")) m.architecture = "arm64-v8a";
                                else if (info.nativeLibraryDir.contains("arm")) m.architecture = "armeabi-v7a";
                                else if (info.nativeLibraryDir.contains("x86_64")) m.architecture = "x86_64";
                                else if (info.nativeLibraryDir.contains("x86")) m.architecture = "x86";
                            }

                            if ((info.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0) sList.add(m);
                            else uList.add(m);
                        } catch (Exception e) {
                            io.captain.tools.util.ZLog.e("Failed to load AppModel for: " + info.packageName);
                        }
                    }

                    java.util.Collections.sort(uList, (a, b) -> a.label.compareToIgnoreCase(b.label));
                    java.util.Collections.sort(sList, (a, b) -> a.label.compareToIgnoreCase(b.label));

                    cachedUserApps = uList;
                    cachedSystemApps = sList;
                } finally {
                    isPreloading = false;
                }
            }
        });
    }

    public static java.util.List<AppModel> getCachedUserApps() { return cachedUserApps; }
    public static java.util.List<AppModel> getCachedSystemApps() { return cachedSystemApps; }

    private void clearTemporaryFiles() {
        backgroundExecutor.execute(() -> {
            try {
                // Clear app cache directory safely
                File cacheDir = getCacheDir();
                if (cacheDir != null && cacheDir.exists()) {
                    deleteRecursive(cacheDir);
                }
                
                // Clear specific build artifacts in files directory if any
                java.io.File filesDir = getFilesDir();
                if (filesDir != null && filesDir.exists()) {
                    java.io.File[] files = filesDir.listFiles((dir, name) -> 
                        name.endsWith(".dex") || name.endsWith(".tmp") || name.startsWith("patched_"));
                    if (files != null) {
                        for (java.io.File f : files) f.delete();
                    }
                }
                
                io.captain.tools.util.ZLog.i("Auto-Cleanup: Temporary files cleared successfully.");
            } catch (Exception e) {
                io.captain.tools.util.ZLog.e("Auto-Cleanup failed: " + e.getMessage());
            }
        });
    }

    private void deleteRecursive(java.io.File fileOrDirectory) {
        if (fileOrDirectory.isDirectory()) {
            java.io.File[] children = fileOrDirectory.listFiles();
            if (children != null) {
                for (java.io.File child : children) {
                    deleteRecursive(child);
                }
            }
        }
        fileOrDirectory.delete();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        io.captain.tools.util.ZLog.e("🚀 [ZApp] FORCED BOOT LOG - TESTING LOGCAT ACCESS");
        io.captain.tools.util.ZLog.i("🌟 [ZApp] Application boot sequence started.");

        // Initialize Settings and apply Theme/Locale globally
        SettingsManager settingsManager = new SettingsManager(this);
        settingsManager.applyAppTheme();
        settingsManager.applyAppLocale();

        if (isMainProcess(this)) {
            io.captain.tools.util.ZLog.d("🌟 [ZApp] Main process identified. Loading pre-requisites...");
            preloadApps(this);
            clearTemporaryFiles();
            
            // Register custom Glide loader for App Icons
            Glide.get(this).getRegistry().append(ApplicationInfo.class, Drawable.class, new AppIconModelLoader.Factory(this));

            // Initialize Shizuku Manager
            io.captain.tools.core.system.shizuku.ShizukuManager.INSTANCE.init(this);
        }

        io.captain.tools.core.security.VaultSessionManager.init();

        // [Phase 1 & 2 Security Mesh] Camouflaged Session & Application Lifecycle Evaluation
        io.captain.tools.core.system.session.AppSessionManager.getIdentity(this);
        io.captain.tools.core.system.session.ApplicationLifecycleContext.evaluate(this);


        // [IRON SHIELD 3.0] Zero-Lag Startup. 
        // Security checks are now embedded in core engines and run lazily.
        io.captain.tools.util.ZLog.i("🌟 [ZApp] Boot sequence complete. Shield is in SLEEP mode.");

        // Global Crash Handler
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                // Try to stop critical engines
                try {
                    NativeEngine.nativeStopSearch();
                } catch (Throwable ignored) {}

                StringWriter sw = new StringWriter();
                throwable.printStackTrace(new PrintWriter(sw));
                String exceptionAsString = sw.toString();

                StringBuilder report = new StringBuilder();
                report.append("---------- CAPTAIN TOOLS CRASH REPORT ----------\n");
                report.append("Time: ").append(new Date().toString()).append("\n");
                report.append("Device: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append("\n");
                report.append("Android: ").append(Build.VERSION.RELEASE).append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
                report.append("CPU ABI: ").append(Build.SUPPORTED_ABIS[0]).append("\n");
                report.append("Thread: ").append(thread.getName()).append("\n\n");
                report.append("Stack Trace:\n").append(exceptionAsString).append("\n");
                report.append("------------------------------------------------");

                String finalReport = report.toString();

                // Save locally for persistence
                try {
                    File crashDir = new File(getExternalFilesDir(null), "logs");
                    if (!crashDir.exists()) crashDir.mkdirs();
                    File crashFile = new File(crashDir, "crash_" + System.currentTimeMillis() + ".txt");
                    try (FileWriter fw = new FileWriter(crashFile)) {
                        fw.write(finalReport);
                    }
                } catch (Throwable ignored) {}

                Intent intent = new Intent(instance, CrashActivity.class);
                intent.putExtra("error", finalReport);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                instance.startActivity(intent);
            } catch (Throwable e) {
                // Absolute fallback
                io.captain.tools.util.ZLog.e("Fatal error in crash handler", e);
            } finally {
                android.os.Process.killProcess(android.os.Process.myPid());
                System.exit(1);
            }
        });
    }

    public static ZApp getInstance() {
        return instance;
    }

    public static void showToast(String message) {
        if (instance != null) {
            TaskScheduler.runOnMain(() -> android.widget.Toast.makeText(instance, message, android.widget.Toast.LENGTH_LONG).show());
        }
    }

    public static Context getContext() {
        return instance;
    }

    private boolean isMainProcess(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return context.getPackageName().equals(Application.getProcessName());
        }
        int pid = android.os.Process.myPid();
        android.app.ActivityManager am = (android.app.ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            List<android.app.ActivityManager.RunningAppProcessInfo> processes = am.getRunningAppProcesses();
            if (processes != null) {
                for (android.app.ActivityManager.RunningAppProcessInfo process : processes) {
                    if (process.pid == pid) {
                        return context.getPackageName().equals(process.processName);
                    }
                }
            }
        }
        return true; // Fallback
    }
}
