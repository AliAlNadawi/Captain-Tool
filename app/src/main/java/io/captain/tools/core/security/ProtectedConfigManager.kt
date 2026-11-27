package io.captain.tools.core.security

import android.content.Context
import io.captain.tools.util.ZLog
import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/**
 * Demonstrates Cryptographic Coupling: Encrypts and decrypts non-critical
 * internal configuration payload using keys derived from SignatureKeyDeriver.
 *
 * If signature changes, derived key changes -> decryption fails silently -> safe default configuration used.
 */
object ProtectedConfigManager {

    private const val TAG = "ProtectedConfigManager"
    private const val GCM_TAG_LENGTH = 128
    private const val GCM_IV_LENGTH = 12

    // Sample payload representing internal configuration settings
    private const val DEFAULT_CONFIG_PAYLOAD = "{\"editor_auto_save\":true,\"theme\":\"dark\",\"high_perf_mesh\":true}"

    @Volatile
    private var activeConfigPayload: String? = null

    /**
     * Attempts to encrypt and decrypt non-critical configuration payload using the signature-derived key.
     */
    @JvmStatic
    fun initializeProtectedConfig(context: Context): Boolean {
        return try {
            val secretKey = SignatureKeyDeriver.deriveKey(context)
            if (secretKey == null) {
                ZLog.w("[$TAG] Secret key derivation returned null. Using safe defaults.")
                activeConfigPayload = DEFAULT_CONFIG_PAYLOAD
                return false
            }

            val encryptedBytes = encryptPayload(secretKey, DEFAULT_CONFIG_PAYLOAD)
            val decryptedPayload = decryptPayload(secretKey, encryptedBytes)

            if (decryptedPayload != null) {
                activeConfigPayload = decryptedPayload
                ZLog.i("[$TAG] Cryptographic coupling verified successfully.")
                true
            } else {
                ZLog.w("[$TAG] Decryption failed (signature mismatch). Falling back to safe defaults.")
                activeConfigPayload = DEFAULT_CONFIG_PAYLOAD
                false
            }
        } catch (e: Throwable) {
            ZLog.e("[$TAG] Exception in protected config manager", e)
            activeConfigPayload = DEFAULT_CONFIG_PAYLOAD
            false
        }
    }

    private fun encryptPayload(key: javax.crypto.spec.SecretKeySpec, payload: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv = ByteArray(GCM_IV_LENGTH) { (it + 1).toByte() }
        val spec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
        cipher.init(Cipher.ENCRYPT_MODE, key, spec)

        val cipherBytes = cipher.doFinal(payload.toByteArray(StandardCharsets.UTF_8))
        return iv + cipherBytes
    }

    private fun decryptPayload(key: javax.crypto.spec.SecretKeySpec, encrypted: ByteArray): String? {
        return try {
            if (encrypted.size <= GCM_IV_LENGTH) return null
            val iv = encrypted.copyOfRange(0, GCM_IV_LENGTH)
            val cipherBytes = encrypted.copyOfRange(GCM_IV_LENGTH, encrypted.size)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val spec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
            cipher.init(Cipher.DECRYPT_MODE, key, spec)

            val decryptedBytes = cipher.doFinal(cipherBytes)
            String(decryptedBytes, StandardCharsets.UTF_8)
        } catch (e: Throwable) {
            null
        }
    }
}
