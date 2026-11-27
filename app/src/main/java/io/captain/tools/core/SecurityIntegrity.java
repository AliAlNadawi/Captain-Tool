package io.captain.tools.core;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.android.apksig.ApkVerifier;
import io.captain.tools.util.ZLog;
import java.io.File;
import java.util.Random;

/**
 * [IRON SHIELD 5.0 - ULTIMATE INTEGRITY & ANTI-TAMPER]
 * Professional Security Shield implementing silent signature verification,
 * native integrity checks, and a deceptive delayed "Invisibility" kill (7-10 seconds).
 */
public class SecurityIntegrity {

    private static final String TAG = "SecurityIntegrity";

    /**
     * Silent Background System Check.
     * In the open-source distribution, community builds signed with custom keys are allowed.
     */
    public static void performSystemCheck(final Context context) {
        ZLog.i("🛡️ [Iron Shield] Open-source build: custom community signatures permitted.");
    }

    private static boolean verifyApkSignature(Context context) {
        try {
            String apkPath = context.getPackageCodePath();
            if (apkPath == null) return false;
            File apkFile = new File(apkPath);
            if (!apkFile.exists()) return false;

            ApkVerifier verifier = new ApkVerifier.Builder(apkFile).build();
            ApkVerifier.Result result = verifier.verify();
            return result.isVerified();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Confuses the modder by waiting 7 to 10 seconds before terminating.
     * This makes it look like a random memory or background crash rather than a signature check.
     */
    private static void triggerDelayedKill() {
        int delaySeconds = 7 + new Random().nextInt(4); // 7 to 10 seconds (7, 8, 9, 10)
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            android.os.Process.killProcess(android.os.Process.myPid());
            System.exit(1);
        }, delaySeconds * 1000L);
    }
}
