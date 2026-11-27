package io.captain.tools.core.security

import android.content.Context
import io.captain.tools.util.ZLog
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Key Derivation Function (KDF) that derives a 256-bit AES secret key
 * from the application's SignatureIdentity certificate SHA-256 fingerprint.
 */
object SignatureKeyDeriver {

    private const val TAG = "SignatureKeyDeriver"
    private const val ITERATION_COUNT = 1000
    private const val KEY_LENGTH = 256

    // Context salt unique to Captain Tools
    private val CONTEXT_SALT = "CaptainTools_SecMesh_Salt_2026_@Core".toByteArray(Charsets.UTF_8)

    /**
     * Derives a 256-bit AES SecretKeySpec using the signature identity fingerprint.
     */
    @JvmStatic
    fun deriveKey(context: Context): SecretKeySpec? {
        return try {
            val identity = io.captain.tools.core.system.session.AppSessionManager.getIdentity(context)
            val pass = identity.certificateSha256.ifEmpty { "FALLBACK_SEED_CAPTAIN_2026" }

            val spec = PBEKeySpec(pass.toCharArray(), CONTEXT_SALT, ITERATION_COUNT, KEY_LENGTH)
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val keyBytes = factory.generateSecret(spec).encoded
            SecretKeySpec(keyBytes, "AES")
        } catch (e: Throwable) {
            ZLog.e("[$TAG] Failed to derive key from signature identity", e)
            null
        }
    }
}
