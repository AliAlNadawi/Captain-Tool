package io.captain.tools.compat;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.List;

public final class PackageManagerCompat {
    public static final int MATCH_DISABLED_COMPONENTS = 0x00000200;
    public static final int MATCH_UNINSTALLED_PACKAGES = 0x00002000;
    public static final int GET_SIGNING_CERTIFICATES = 0x08000000;
    public static final int MATCH_STATIC_SHARED_AND_SDK_LIBRARIES = 0x04000000;

    public static PackageInfo getPackageInfo(@NonNull String packageName, int flags, int userId) throws PackageManager.NameNotFoundException {
        // userId ignored for simplicity, use current user
        return io.captain.tools.ZApp.getContext().getPackageManager().getPackageInfo(packageName, flags);
    }

    public static int getComponentEnabledSetting(ComponentName componentName, int userId) {
        return io.captain.tools.ZApp.getContext().getPackageManager().getComponentEnabledSetting(componentName);
    }

    public static Intent getLaunchIntentForPackage(@NonNull String packageName, int userId) {
        return io.captain.tools.ZApp.getContext().getPackageManager().getLaunchIntentForPackage(packageName);
    }
    
    public static List<ApplicationInfo> getInstalledApplications(int flags, int userId) {
        return io.captain.tools.ZApp.getContext().getPackageManager().getInstalledApplications(flags);
    }
}
