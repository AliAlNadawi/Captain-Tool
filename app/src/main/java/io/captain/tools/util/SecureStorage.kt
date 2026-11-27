package io.captain.tools.util

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.IOException
import java.security.GeneralSecurityException

/**
 * مخزن بيانات مشفر ومؤمن باستخدام Android Keystore.
 */
class SecureStorage(context: Context) {

    private val sharedPreferences: SharedPreferences = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        EncryptedSharedPreferences.create(
            context,
            SECURE_PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        when (e) {
            is GeneralSecurityException, is IOException -> {
                io.captain.tools.util.ZLog.e("SecureStorage: Fallback to standard prefs due to security/IO failure", e)
                // Fallback to standard prefs if hardware-backed fails
                context.getSharedPreferences("${SECURE_PREFS_NAME}_fallback", Context.MODE_PRIVATE)
            }
            else -> throw e
        }
    }

    @JvmName("putString")
    fun putString(key: String, value: String?) {
        sharedPreferences.edit().putString(key, value).apply()
    }

    @JvmName("getString")
    fun getString(key: String, defaultValue: String?): String? {
        return sharedPreferences.getString(key, defaultValue)
    }

    @JvmName("remove")
    fun remove(key: String) {
        sharedPreferences.edit().remove(key).apply()
    }

    companion object {
        private const val SECURE_PREFS_NAME = "secure_signing_prefs"
    }
}
