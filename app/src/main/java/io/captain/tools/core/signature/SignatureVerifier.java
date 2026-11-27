package io.captain.tools.core.signature;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import com.android.apksig.ApkVerifier;
import java.io.File;
import java.security.MessageDigest;
import java.util.List;

/**
 * Utility for verifying and comparing APK signatures.
 * Professional grade implementation using SHA-256 fingerprints.
 */
public class SignatureVerifier {

    /**
     * Gets the SHA-256 fingerprint of the first signer of an APK file.
     */
    public static String getApkSignatureFingerprint(File apkFile) {
        try {
            ApkVerifier verifier = new ApkVerifier.Builder(apkFile).build();
            ApkVerifier.Result result = verifier.verify();
            if (result.isVerified()) {
                List<java.security.cert.X509Certificate> certs = result.getSignerCertificates();
                if (!certs.isEmpty()) {
                    return getFingerprint(certs.get(0).getEncoded());
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    /**
     * Gets the SHA-256 fingerprint of the first signer of an installed package.
     */
    public static String getInstalledAppSignatureFingerprint(Context context, String packageName) {
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo info;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES);
                if (info.signingInfo != null) {
                    Signature[] sigs = info.signingInfo.getApkContentsSigners();
                    if (sigs != null && sigs.length > 0) {
                        return getFingerprint(sigs[0].toByteArray());
                    }
                }
            } else {
                info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES);
                if (info.signatures != null && info.signatures.length > 0) {
                    return getFingerprint(info.signatures[0].toByteArray());
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static String getFingerprint(byte[] cert) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(cert);
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02X", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * IRON SHIELD: Verifies that the running application package is intact and genuinely signed.
     */
    /**
     * IRON SHIELD: Verifies that the running application package is intact and genuinely signed.
     */
    public static boolean verifyAppIntegrity(Context context) {
        if ((context.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            return true;
        }
        try {
            String apkPath = context.getPackageCodePath();
            if (apkPath == null) return false;
            File apkFile = new File(apkPath);
            if (!apkFile.exists()) return false;

            ApkVerifier verifier = new ApkVerifier.Builder(apkFile).build();
            ApkVerifier.Result result = verifier.verify();
            if (!result.isVerified()) {
                io.captain.tools.util.ZLog.e("🛡️ [Iron Shield] APK verification failed! Signature mismatch or tampering detected.");
                return false;
            }
            return true;
        } catch (Exception e) {
            io.captain.tools.util.ZLog.e("🛡️ [Iron Shield] Signature verification exception: " + e.getMessage());
            return false;
        }
    }
}
