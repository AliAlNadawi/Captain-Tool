package io.captain.tools.core.security

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.security.SecureRandom
import android.util.Base64

/**
 * Utility for handling Vault Password hashing and security storage.
 * Updated to use EncryptedSharedPreferences for better security.
 */
object VaultSecurityUtils {

    private const val PREF_VAULT = "vault_prefs_secure"
    private const val KEY_PASSWORD_HASH = "vault_password_hash"
    private const val KEY_SALT = "vault_salt"
    private const val KEY_BIOMETRIC_ENABLED = "vault_biometric_enabled"
    private const val KEY_LAST_LOGIN = "vault_last_login"
    private const val KEY_FAILED_ATTEMPTS = "vault_failed_attempts"
    private const val KEY_LAST_FAILED_LOGIN = "vault_last_failed_login"
    private const val KEY_QUICK_BIOMETRIC = "vault_quick_biometric"

    private fun getEncryptedPrefs(context: Context) = EncryptedSharedPreferences.create(
        context,
        PREF_VAULT,
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    /**
     * Hashes the password with a salt using SHA-512.
     * Note: In a production app, PBKDF2 or Argon2 would be even better.
     */
    fun hashPassword(password: String, salt: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-512")
        md.update(salt)
        val bytes = md.digest(password.toByteArray())
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun generateSalt(): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(16)
        random.nextBytes(salt)
        return salt
    }

    fun setupVault(context: Context, password: String): Boolean {
        val prefs = getEncryptedPrefs(context)
        val salt = generateSalt()
        val hash = hashPassword(password, salt)

        return prefs.edit()
            .putString(KEY_PASSWORD_HASH, hash)
            .putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .commit()
    }

    fun verifyPassword(context: Context, password: String): Boolean {
        val prefs = getEncryptedPrefs(context)
        val storedHash = prefs.getString(KEY_PASSWORD_HASH, null) ?: return false
        val saltBase64 = prefs.getString(KEY_SALT, null) ?: return false
        val salt = Base64.decode(saltBase64, Base64.NO_WRAP)

        val hash = hashPassword(password, salt)
        return hash == storedHash
    }

    fun isVaultInitialized(context: Context): Boolean {
        val prefs = getEncryptedPrefs(context)
        return prefs.contains(KEY_PASSWORD_HASH)
    }

    fun setBiometricEnabled(context: Context, enabled: Boolean) {
        getEncryptedPrefs(context)
            .edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply()
    }

    fun isBiometricEnabled(context: Context): Boolean {
        return getEncryptedPrefs(context)
            .getBoolean(KEY_BIOMETRIC_ENABLED, false)
    }

    /**
     * Records a successful login.
     */
    fun recordLogin(context: Context) {
        getEncryptedPrefs(context).edit()
            .putLong(KEY_LAST_LOGIN, System.currentTimeMillis())
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .apply()
    }

    /**
     * Records a failed login attempt.
     */
    fun recordFailedAttempt(context: Context) {
        val prefs = getEncryptedPrefs(context)
        val attempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, attempts)
            .putLong(KEY_LAST_FAILED_LOGIN, System.currentTimeMillis())
            .apply()
    }

    fun getLastLogin(context: Context): Long {
        return getEncryptedPrefs(context).getLong(KEY_LAST_LOGIN, 0)
    }

    fun getFailedAttempts(context: Context): Int {
        return getEncryptedPrefs(context).getInt(KEY_FAILED_ATTEMPTS, 0)
    }

    /**
     * Simple password strength analysis.
     * Returns a score from 0 to 100.
     */
    fun calculatePasswordStrength(password: String): Int {
        if (password.isEmpty()) return 0
        var score = 0
        
        // Length
        score += (password.length * 4).coerceAtMost(40)
        
        // Diversity
        if (password.any { it.isUpperCase() }) score += 15
        if (password.any { it.isLowerCase() }) score += 15
        if (password.any { it.isDigit() }) score += 15
        if (password.any { !it.isLetterOrDigit() }) score += 15
        
        return score.coerceAtMost(100)
    }

    fun isQuickBiometricEnabled(context: Context): Boolean {
        return getEncryptedPrefs(context).getBoolean(KEY_QUICK_BIOMETRIC, false)
    }

    fun setQuickBiometricEnabled(context: Context, enabled: Boolean) {
        getEncryptedPrefs(context).edit().putBoolean(KEY_QUICK_BIOMETRIC, enabled).apply()
    }
}
