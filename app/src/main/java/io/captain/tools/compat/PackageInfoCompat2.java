package io.captain.tools.compat;

import android.content.pm.PackageInfo;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public final class PackageInfoCompat2 {
    @Nullable
    public static String getOverlayTarget(@NonNull PackageInfo packageInfo) { return null; }
    public static int getOverlayPriority(@NonNull PackageInfo packageInfo) { return 0; }
}
