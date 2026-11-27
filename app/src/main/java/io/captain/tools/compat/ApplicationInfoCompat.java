package io.captain.tools.compat;

import android.content.pm.ApplicationInfo;
import android.os.Build;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.io.File;

public final class ApplicationInfoCompat {
    public static final int HIDDEN_API_ENFORCEMENT_DISABLED = 0;
    public static final int HIDDEN_API_ENFORCEMENT_ENABLED = 2;

    public static int getPrivateFlags(@NonNull ApplicationInfo info) { return 0; }
    public static String getSeInfo(@NonNull ApplicationInfo info) { return "unknown"; }
    public static String getPrimaryCpuAbi(@NonNull ApplicationInfo info) { return "unknown"; }
    public static String getZygotePreloadName(@NonNull ApplicationInfo info) { return null; }
    public static int getHiddenApiEnforcementPolicy(@NonNull ApplicationInfo info) { return HIDDEN_API_ENFORCEMENT_DISABLED; }
    public static boolean isSystemApp(@NonNull ApplicationInfo info) { return (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0; }
    public static boolean isStopped(@NonNull ApplicationInfo info) { return (info.flags & ApplicationInfo.FLAG_STOPPED) != 0; }
    public static boolean isInstalled(@NonNull ApplicationInfo info) { return info.publicSourceDir != null && new File(info.publicSourceDir).exists(); }
    public static boolean isTestOnly(@NonNull ApplicationInfo info) { return (info.flags & ApplicationInfo.FLAG_TEST_ONLY) != 0; }
    public static boolean isSuspended(@NonNull ApplicationInfo info) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) return (info.flags & ApplicationInfo.FLAG_SUSPENDED) != 0;
        return false;
    }
    public static boolean isHidden(@NonNull ApplicationInfo info) { return false; }
    public static boolean isStaticSharedLibrary(@NonNull ApplicationInfo info) { return false; }
}
