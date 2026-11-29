package io.captain.tools.core.security

import android.content.Context
import androidx.security.crypto.EncryptedFile
import androidx.security.crypto.MasterKey
import io.captain.tools.util.ZLog
import io.captain.tools.util.Config
import org.json.JSONArray
import org.json.JSONObject
import net.lingala.zip4j.ZipFile
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID

/**
 * Professional Vault Manager using AES-256 GCM and Android KeyStore.
 */
class VaultManager(private val context: Context) {

    private val masterKey: MasterKey by lazy {
        val builder = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        
        // [IRON SHIELD 2.0] Attempt to use StrongBox for hardware-backed security
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                builder.setRequestStrongBoxBacked(true)
            }
        } catch (e: Exception) {
            // StrongBox not supported on this device, fallback to default Keystore
        }
        
        builder.build()
    }

    /**
     * Professional Logic: Key Locking based on security state.
     * Prevents access to the vault keys if tampering is detected.
     */
    private fun ensureSecurityAccess() {
        ZLog.d("🔍 [Vault] Security handshake before sensitive key access...")
        // [IRON SHIELD 3.0] Trigger lazy integrity check
        io.captain.tools.core.security.IntegrityCore.ensureIntegrity()
        
        if (io.captain.tools.core.security.SecurityState.isTampered()) {
            ZLog.e("🚫 [Vault] ACCESS DENIED: Integrity Failure.")
            throw SecurityException("Security Integrity compromised. Vault access locked.")
        }
    }

    private val vaultDir: File by lazy {
        val dir = File(context.filesDir, "vault_storage")
        if (!dir.exists()) dir.mkdirs()
        dir
    }

    private val tempDir: File by lazy {
        val dir = File(context.cacheDir, "vault_temp")
        if (!dir.exists()) dir.mkdirs()
        dir
    }

    private val indexFile: File by lazy { File(vaultDir, "vault_index.dat") }

    /**
     * Data class for Vault Item metadata
     */
    data class VaultItem(
        val id: String,
        val originalName: String,
        val originalPath: String,
        val encryptedName: String,
        val size: Long,
        val timestamp: Long,
        val isFolder: Boolean = false,
        val parentFolderId: String? = null // For virtual folder hierarchy
    )

    /**
     * Encrypts and moves a file or folder to the vault.
     * Logic is now atomic: failure leaves source untouched.
     */
    fun lock(source: File): Result<VaultItem> {
        ZLog.i("🔐 [Vault] Attempting to lock: ${source.name}")
        ensureSecurityAccess()
        var tempEncryptedFile: File? = null
        var tempZipFile: File? = null
        
        return try {
            if (!source.exists()) return Result.failure(Exception("Source not found"))

            val id = UUID.randomUUID().toString()
            val isFolder = source.isDirectory
            val encryptedFileName = "$id.zdat"
            val encryptedFile = File(vaultDir, encryptedFileName)
            tempEncryptedFile = encryptedFile

            val fileToEncrypt = if (isFolder) {
                // Zip folder first to a temp location
                val zipFile = File(tempDir, "$id.zip")
                tempZipFile = zipFile
                ZipFile(zipFile).addFolder(source)
                zipFile
            } else {
                source
            }

            val secureFile = EncryptedFile.Builder(
                context,
                encryptedFile,
                masterKey,
                EncryptedFile.FileEncryptionScheme.AES256_GCM_HKDF_4KB
            ).build()

            // Perform Encryption - using a temporary buffer for stability
            FileInputStream(fileToEncrypt).use { input ->
                secureFile.openFileOutput().use { output ->
                    input.copyTo(output)
                }
            }

            // Verify the encrypted file was actually created and has content
            if (!encryptedFile.exists() || encryptedFile.length() == 0L) {
                throw Exception("Encryption verification failed")
            }

            val item = VaultItem(
                id = id,
                originalName = source.name,
                originalPath = source.absolutePath,
                encryptedName = encryptedFileName,
                size = source.length(),
                timestamp = System.currentTimeMillis(),
                isFolder = isFolder
            )

            addToIndex(item)

            // ONLY NOW perform deletion of source (Atomic final step)
            if (isFolder) {
                tempZipFile?.delete() 
                source.deleteRecursively()
            } else {
                source.delete()
                io.captain.tools.util.MediaSyncManager.removeFromFileSystem(context, source.absolutePath)
            }

            Result.success(item)
        } catch (e: Exception) {
            ZLog.e("VaultManager: Encryption failed - reverting", e)
            // Cleanup any partial files on failure to maintain integrity
            tempEncryptedFile?.let { if (it.exists()) it.delete() }
            tempZipFile?.let { if (it.exists()) it.delete() }
            Result.failure(e)
        }
    }

    /**
     * Returns an InputStream for a decrypted vault item.
     * This allows reading the file without writing it to disk.
     */
    fun getDecryptedInputStream(item: VaultItem): InputStream {
        ensureSecurityAccess()
        val encryptedFile = File(vaultDir, item.encryptedName)
        val secureFile = EncryptedFile.Builder(
            context,
            encryptedFile,
            masterKey,
            EncryptedFile.FileEncryptionScheme.AES256_GCM_HKDF_4KB
        ).build()
        return secureFile.openFileInput()
    }

    /**
     * Decrypts and restores a file or folder to a target location.
     * If targetPath is null, it uses the originalPath.
     */
    fun unlock(item: VaultItem, targetPath: String? = null): Result<File> {
        ZLog.i("🔓 [Vault] Attempting to unlock: ${item.originalName}")
        ensureSecurityAccess()
        return try {
            val encryptedFile = File(vaultDir, item.encryptedName)
            val target = File(targetPath ?: item.originalPath)

            val secureFile = EncryptedFile.Builder(
                context,
                encryptedFile,
                masterKey,
                EncryptedFile.FileEncryptionScheme.AES256_GCM_HKDF_4KB
            ).build()

            if (item.isFolder) {
                val tempZip = File(tempDir, "${item.id}.zip")
                secureFile.openFileInput().use { input ->
                    FileOutputStream(tempZip).use { output ->
                        input.copyTo(output)
                    }
                }
                
                // Extract zip to parent and rename if necessary
                ZipFile(tempZip).extractAll(target.parent)
                val extractedFolder = File(target.parent, item.originalName)
                if (extractedFolder.exists() && extractedFolder.absolutePath != target.absolutePath) {
                    extractedFolder.renameTo(target)
                }
                tempZip.delete()
            } else {
                target.parentFile?.mkdirs()
                secureFile.openFileInput().use { input ->
                    FileOutputStream(target).use { output ->
                        input.copyTo(output)
                    }
                }
            }

            removeFromIndex(item.id)
            encryptedFile.delete()
            
            io.captain.tools.util.MediaSyncManager.scanFile(context, target.absolutePath)

            Result.success(target)
        } catch (e: Exception) {
            ZLog.e("VaultManager: Decryption failed", e)
            Result.failure(e)
        }
    }

    fun createVirtualFolder(name: String, parentId: String? = null): VaultItem {
        val id = UUID.randomUUID().toString()
        val item = VaultItem(
            id = id,
            originalName = name,
            originalPath = "", // Virtual folder has no real path
            encryptedName = "",
            size = 0,
            timestamp = System.currentTimeMillis(),
            isFolder = true,
            parentFolderId = parentId
        )
        addToIndex(item)
        return item
    }

    fun moveItem(itemId: String, newParentId: String?) {
        val items = getVaultItems().toMutableList()
        val index = items.indexOfFirst { it.id == itemId }
        if (index != -1) {
            val updated = items[index].copy(parentFolderId = newParentId)
            items[index] = updated
            saveIndex(items)
        }
    }

    /**
     * Permanently deletes an item from the vault without restoring it.
     */
    fun deletePermanently(item: VaultItem): Boolean {
        return try {
            val encryptedFile = File(vaultDir, item.encryptedName)
            if (encryptedFile.exists()) encryptedFile.delete()
            removeFromIndex(item.id)
            true
        } catch (e: Exception) {
            ZLog.e("VaultManager: Deletion failed", e)
            false
        }
    }

    /**
     * Gets all items currently in the vault.
     * Auto-migrates legacy plaintext index files to encrypted storage if found.
     */
    fun getVaultItems(): List<VaultItem> {
        val items = mutableListOf<VaultItem>()
        try {
            if (!indexFile.exists()) return items

            var jsonContent: String? = null
            var isLegacyPlaintext = false

            try {
                val secureFile = EncryptedFile.Builder(
                    context,
                    indexFile,
                    masterKey,
                    EncryptedFile.FileEncryptionScheme.AES256_GCM_HKDF_4KB
                ).build()
                jsonContent = secureFile.openFileInput().use { it.bufferedReader().readText() }
            } catch (e: Exception) {
                // Fallback: Check if file is legacy plaintext JSON and migrate
                try {
                    val rawText = indexFile.readText().trim()
                    if (rawText.startsWith("[")) {
                        jsonContent = rawText
                        isLegacyPlaintext = true
                        ZLog.i("VaultManager: Migrating legacy plaintext vault index to AES-256 GCM...")
                    }
                } catch (ignored: Exception) {}
                if (jsonContent == null) {
                    ZLog.e("VaultManager: Failed to read index with encryption", e)
                    return items
                }
            }

            val jsonArray = JSONArray(jsonContent)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                items.add(
                    VaultItem(
                        id = obj.getString("id"),
                        originalName = obj.getString("originalName"),
                        originalPath = obj.getString("originalPath"),
                        encryptedName = obj.getString("encryptedName"),
                        size = obj.getLong("size"),
                        timestamp = obj.getLong("timestamp"),
                        isFolder = obj.optBoolean("isFolder", false),
                        parentFolderId = obj.optString("parentId", null).takeIf { it != "null" && it.isNotEmpty() }
                    )
                )
            }

            // Auto-migrate legacy plaintext index to encrypted storage
            if (isLegacyPlaintext && items.isNotEmpty()) {
                saveIndex(items)
                ZLog.i("VaultManager: Legacy vault index successfully migrated and encrypted.")
            }
        } catch (e: Exception) {
            ZLog.e("VaultManager: Failed to parse index items", e)
        }
        return items
    }

    private fun addToIndex(item: VaultItem) {
        val currentItems = getVaultItems().toMutableList()
        currentItems.add(item)
        saveIndex(currentItems)
    }

    private fun removeFromIndex(id: String) {
        val currentItems = getVaultItems().filter { it.id != id }
        saveIndex(currentItems)
    }

    private fun saveIndex(items: List<VaultItem>) {
        try {
            val jsonArray = JSONArray()
            items.forEach { item ->
                val obj = JSONObject()
                obj.put("id", item.id)
                obj.put("originalName", item.originalName)
                obj.put("originalPath", item.originalPath)
                obj.put("encryptedName", item.encryptedName)
                obj.put("size", item.size)
                obj.put("timestamp", item.timestamp)
                obj.put("isFolder", item.isFolder)
                obj.put("parentId", item.parentFolderId ?: "")
                jsonArray.put(obj)
            }

            // Create or Overwrite Encrypted Index
            if (indexFile.exists()) indexFile.delete()

            val secureFile = EncryptedFile.Builder(
                context,
                indexFile,
                masterKey,
                EncryptedFile.FileEncryptionScheme.AES256_GCM_HKDF_4KB
            ).build()

            secureFile.openFileOutput().use { output ->
                output.write(jsonArray.toString().toByteArray())
            }
        } catch (e: Exception) {
            ZLog.e("VaultManager: Failed to save index", e)
        }
    }
}
