package io.captain.tools.core.security

import android.content.Context
import android.util.Base64
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import java.nio.charset.StandardCharsets

/**
 * Professional Encryption Manager using Google Tink (AEAD).
 * Protected by Android Keystore.
 */
class EncryptionManager(context: Context) {

    private val aead: Aead

    init {
        AeadConfig.register()
        
        val keysetManager = AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, PREF_FILE_NAME)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            
        aead = keysetManager.keysetHandle.getPrimitive(Aead::class.java)
    }

    /**
     * Encrypts a string and returns a Base64 encoded result.
     */
    fun encrypt(data: String): String {
        val ciphertext = aead.encrypt(data.toByteArray(StandardCharsets.UTF_8), null)
        return Base64.encodeToString(ciphertext, Base64.NO_WRAP)
    }

    /**
     * Decrypts a Base64 encoded string.
     */
    fun decrypt(encryptedData: String): String {
        val ciphertext = Base64.decode(encryptedData, Base64.NO_WRAP)
        val decrypted = aead.decrypt(ciphertext, null)
        return String(decrypted, StandardCharsets.UTF_8)
    }

    companion object {
        private const val KEYSET_NAME = "cloud_keyset"
        private const val PREF_FILE_NAME = "cloud_keyset_prefs"
        private const val MASTER_KEY_URI = "android-keystore://cloud_master_key"
        
        @Volatile
        private var instance: EncryptionManager? = null

        fun getInstance(context: Context): EncryptionManager {
            return instance ?: synchronized(this) {
                instance ?: EncryptionManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
