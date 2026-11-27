package io.captain.tools.util.security;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

public final class SigUtils {
    private SigUtils() {}

    public static List<String> getSignatures(Context context, String packageName) {
        List<String> results = new ArrayList<>();
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo pi;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pi = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES);
            } else {
                pi = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES);
            }

            Signature[] signatures = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                if (pi.signingInfo != null) {
                    if (pi.signingInfo.hasMultipleSigners()) {
                        signatures = pi.signingInfo.getApkContentsSigners();
                    } else {
                        signatures = pi.signingInfo.getSigningCertificateHistory();
                    }
                }
            } else {
                signatures = pi.signatures;
            }

            if (signatures != null) {
                for (Signature sig : signatures) {
                    results.add(getCertificateInfo(sig));
                }
            }
        } catch (Exception e) {
            io.captain.tools.util.ZLog.e("SigUtils: Failed to get certificate signatures", e);
        }
        return results;
    }

    private static String getCertificateInfo(Signature signature) {
        try {
            byte[] certBytes = signature.toByteArray();
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            X509Certificate cert = (X509Certificate) cf.generateCertificate(new ByteArrayInputStream(certBytes));

            StringBuilder sb = new StringBuilder();
            sb.append("Subject: ").append(cert.getSubjectX500Principal().getName()).append("\n");
            sb.append("Issuer: ").append(cert.getIssuerX500Principal().getName()).append("\n");
            sb.append("Serial: ").append(cert.getSerialNumber().toString(16).toUpperCase()).append("\n");
            sb.append("SHA-256: ").append(getHash(certBytes, "SHA-256")).append("\n");
            sb.append("MD5: ").append(getHash(certBytes, "MD5"));
            
            return sb.toString();
        } catch (Exception e) {
            return "Error parsing certificate: " + e.getMessage();
        }
    }

    private static String getHash(byte[] data, String algo) {
        try {
            MessageDigest md = MessageDigest.getInstance(algo);
            byte[] digest = md.digest(data);
            return HexUtils.encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            return "N/A";
        }
    }
}