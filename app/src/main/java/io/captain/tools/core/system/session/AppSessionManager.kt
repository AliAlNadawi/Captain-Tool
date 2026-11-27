package io.captain.tools.core.system.session

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import io.captain.tools.core.security.SignatureIdentity
import io.captain.tools.core.security.SignatureVariant
import io.captain.tools.util.ZLog
import java.security.MessageDigest
import java.util.Locale

/**
 * AppSessionManager: System Session Environment & Identity Manager.
 * Zero-DEX-Key architecture with camouflaged naming.
 */
object AppSessionManager {

    private const val TAG = "AppSessionManager"

    @Volatile
    private var cachedIdentity: SignatureIdentity? = null

    /**
     * Extracts and calculates the SignatureIdentity for the current app instance.
     */
    @JvmStatic
    fun getIdentity(context: Context): SignatureIdentity {
        cachedIdentity?.let { return it }

        val appContext = context.applicationContext
        val sha256 = extractSignatureSha256(appContext)
        val variant = categorizeVariant(appContext, sha256)
        val isKnown = variant != SignatureVariant.UNKNOWN

        val identity = SignatureIdentity(
            certificateSha256 = sha256,
            isKnown = isKnown,
            variant = variant
        )

        cachedIdentity = identity
        ZLog.i("[$TAG] Session Environment initialized | Variant: $variant | Known: $isKnown")
        return identity
    }

    /**
     * Safely extracts the SHA-256 fingerprint of the app certificate across API 24 to API 35+.
     */
    private fun extractSignatureSha256(context: Context): String {
        return try {
            val pm = context.packageManager
            val packageName = context.packageName

            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val packageInfo = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = packageInfo.signingInfo ?: return ""
                if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
            } else {
                @Suppress("DEPRECATION")
                val packageInfo = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                packageInfo.signatures
            }

            if (signatures.isNullOrEmpty()) return ""

            val sig = signatures[0] ?: return ""
            val md = MessageDigest.getInstance("SHA-256")
            md.update(sig.toByteArray())
            val digest = md.digest()

            val sb = StringBuilder()
            for (b in digest) {
                sb.append(String.format(Locale.US, "%02X", b))
            }
            sb.toString()
        } catch (e: Throwable) {
            ZLog.e("[$TAG] Failed to extract session certificate digest", e)
            ""
        }
    }

    private fun categorizeVariant(context: Context, sha256: String): SignatureVariant {
        if (sha256.isEmpty()) return SignatureVariant.UNKNOWN

        val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (isDebuggable) {
            return SignatureVariant.DEBUG
        }

        return SignatureVariant.PRODUCTION
    }
}
