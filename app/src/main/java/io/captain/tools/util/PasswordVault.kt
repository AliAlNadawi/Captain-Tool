package io.captain.tools.util

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * PasswordVault — Securely stores and manages archive passwords.
 * Uses AES-256 encrypted storage via Android Security Crypto.
 */
class PasswordVault(context: Context) {

    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val sharedPreferences = EncryptedSharedPreferences.create(
        context,
        "secure_vault",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    /**
     * Saves a password to the vault.
     */
    fun savePassword(password: String) {
        if (password.isBlank()) return
        val current = getPasswords().toMutableSet()
        current.add(password)
        sharedPreferences.edit().putStringSet(KEY_PASSWORDS, current).apply()
    }

    /**
     * Returns all saved passwords.
     */
    fun getPasswords(): Set<String> {
        return sharedPreferences.getStringSet(KEY_PASSWORDS, emptySet()) ?: emptySet()
    }

    /**
     * Clears all passwords from the vault.
     */
    fun clearVault() {
        sharedPreferences.edit().remove(KEY_PASSWORDS).apply()
    }

    companion object {
        private const val KEY_PASSWORDS = "archive_passwords"
    }
}
