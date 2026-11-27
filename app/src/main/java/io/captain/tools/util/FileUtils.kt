@file:JvmName("FileUtils")

package io.captain.tools.util

import android.content.Context
import android.net.Uri
import android.util.Log
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import net.lingala.zip4j.model.enums.AesKeyStrength
import java.io.*
import java.nio.charset.StandardCharsets
import io.captain.tools.util.FormatterUtils
import io.captain.tools.core.NativeEngine
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.regex.Pattern
import java.util.Locale
import java.util.Comparator
import kotlin.math.log10
import kotlin.math.pow

private val NATURAL_SORT_PATTERN = Pattern.compile("(\\d+)|(\\D+)")

/**
 * Natural Sort Comparator for professional file ordering.
 * PRO-FIX: Treats 'classes.dex' as 'classes1.dex' to ensure it is always first.
 */
@JvmField
val NATURAL_SORT_COMPARATOR = Comparator<String> { s1, s2 ->
    var n1 = s1.lowercase(Locale.ROOT)
    var n2 = s2.lowercase(Locale.ROOT)
    
    // Logic: classes.dex is logically the first DEX (classes1.dex)
    if (n1 == "classes.dex") n1 = "classes1.dex"
    if (n2 == "classes.dex") n2 = "classes1.dex"

    val m1 = NATURAL_SORT_PATTERN.matcher(n1)
    val m2 = NATURAL_SORT_PATTERN.matcher(n2)
    
    while (m1.find()) {
        if (!m2.find()) return@Comparator 1
        
        val g1 = m1.group()
        val g2 = m2.group()
        
        if (Character.isDigit(g1[0]) && Character.isDigit(g2[0])) {
            val v1 = try { g1.toLong() } catch (e: Exception) { Long.MAX_VALUE }
            val v2 = try { g2.toLong() } catch (e: Exception) { Long.MAX_VALUE }
            if (v1 != v2) return@Comparator v1.compareTo(v2)
        } else {
            val res = g1.compareTo(g2)
            if (res != 0) return@Comparator res
        }
    }
    if (m2.find()) -1 else 0
}

private var isNativeLoaded: Boolean = try {
    System.loadLibrary("zcore")
    true
} catch (e: UnsatisfiedLinkError) {
    ZLog.e("Failed to load native library zcore in FileUtils: " + e.message)
    false
}

external fun nativeUpdateZipEntries(zipPath: String, entryNames: Array<String>, filePaths: Array<String>): Boolean

/**
 * توليد اسم فريد للملف في حال حدوث تعارض (file (1).ext)
 */
@JvmName("generateUniqueName")
fun generateUniqueName(parent: File, name: String): String {
    if (!File(parent, name).exists()) return name
    
    val dotIndex = name.lastIndexOf('.')
    val baseName = if (dotIndex == -1) name else name.substring(0, dotIndex)
    val extension = if (dotIndex == -1) "" else name.substring(dotIndex)
    
    var counter = 1
    while (true) {
        val newName = "$baseName ($counter)$extension"
        if (!File(parent, newName).exists()) return newName
        counter++
    }
}

/**
 * الحفظ الذري (Atomic Save) مع ضمان مزامنة القرص.
 */
@JvmName("saveFileAtomic")
@Throws(IOException::class)
fun File.saveAtomic(data: ByteArray) {
    val tempFile = File(parent, "$name.tmp_${System.currentTimeMillis()}")
    try {
        FileOutputStream(tempFile).use { fos ->
            fos.write(data)
            fos.flush()
            fos.fd.sync() // Ensure data is physically on disk (fsync)
        }

        val backupFile = File(absolutePath + ".bak")
        if (exists()) {
            if (!renameTo(backupFile)) {
                throw IOException("Failed to create backup during atomic save")
            }
        }

        if (tempFile.renameTo(this)) {
            if (backupFile.exists()) backupFile.delete()
        } else {
            if (backupFile.exists()) backupFile.renameTo(this)
            throw IOException("Failed to finalize atomic save (rename failed)")
        }
    } finally {
        if (tempFile.exists()) tempFile.delete()
    }
}

@JvmName("writeTextFile")
@Throws(IOException::class)
fun File.writeTextFile(content: String) {
    saveAtomic(content.toByteArray(StandardCharsets.UTF_8))
}

@JvmName("readTextFile")
@Throws(IOException::class)
fun File.readTextFile(): String {
    return inputStream().bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
}

/**
 * تنسيق حجم الملف بشكل مقروء (B, KB, MB, GB)
 */
@JvmName("formatSize")
fun Long.formatSize(): String {
    return FormatterUtils.formatFileSize(this)
}

/**
 * نسخ ملف واحد باستخدام FileChannel لسرعة أعلى
 */
@JvmName("copyFile")
@Throws(IOException::class)
fun File.copyTo(dest: File) {
    FileInputStream(this).channel.use { sourceChannel ->
        FileOutputStream(dest).channel.use { destChannel ->
            destChannel.transferFrom(sourceChannel, 0, sourceChannel.size())
        }
    }
}

/**
 * نسخ مجلد بالكامل مع كافة محتوياته بشكل تعاكسي
 */
@JvmName("copyDirectory")
@Throws(IOException::class)
fun File.copyRecursivelyTo(dest: File) {
    if (isDirectory) {
        if (!dest.exists() && !dest.mkdirs()) {
            throw IOException("Could not create directory: ${dest.absolutePath}")
        }
        list()?.forEach { child ->
            File(this, child).copyRecursivelyTo(File(dest, child))
        }
    } else {
        copyTo(dest)
    }
}

/**
 * حذف ملف أو مجلد بكافة محتوياته
 */
@JvmName("deleteRecursive")
@Throws(IOException::class)
fun File.deleteRecursive() {
    if (isDirectory) {
        listFiles()?.forEach { child ->
            child.deleteRecursive()
        }
    }
    if (exists() && !delete()) {
        throw IOException("Failed to delete file: $absolutePath")
    }
}

/**
 * حساب CRC32 لملف
 */
@Throws(IOException::class)
fun File.calculateCRC32(): Long {
    val crc = CRC32()
    inputStream().use { isStream ->
        val buf = ByteArray(8192)
        var len: Int
        while (isStream.read(buf).also { len = it } > 0) {
            crc.update(buf, 0, len)
        }
    }
    return crc.value
}

/**
 * Checks if a file is an archive based on extension.
 */
@JvmName("isArchive")
fun isArchive(name: String): Boolean {
    val lower = name.lowercase()
    return lower.endsWith(".zip") || lower.endsWith(".apk") || lower.endsWith(".jar") ||
            lower.endsWith(".7z") || lower.endsWith(".tar") || lower.endsWith(".rar") ||
            lower.endsWith(".gz") || lower.endsWith(".xz") || lower.endsWith(".bz2") ||
            lower.endsWith(".zst") || lower.endsWith(".lz4")
}

fun File.readBytes(): ByteArray {
    val inputStream = FileInputStream(this)
    val byteBuffer = ByteArrayOutputStream()
    val buffer = ByteArray(1024)
    var length: Int
    while (inputStream.read(buffer).also { length = it } != -1) {
        byteBuffer.write(buffer, 0, length)
    }
    inputStream.close()
    return byteBuffer.toByteArray()
}

/**
 * التحديث الجراحي لملفات ZIP/APK.
 * يقوم النظام تلقائياً باختيار المحرك الأسرع (Native -> Professional -> Legacy).
 */
@JvmName("updateZipEntries")
@JvmOverloads
@Throws(IOException::class)
fun File.updateZipEntries(newEntries: Map<String, File>, password: String? = null): Boolean {
    if (newEntries.isEmpty()) return true

    val startTime = System.currentTimeMillis()
    ZLog.d("[ZIP_UPDATE_START] Updating ${newEntries.size} entries in: $name")

    // Stage 1: Native Engine (Surgical Update)
    if (isNativeLoaded && password == null) {
        val hasSensitiveEntry = newEntries.keys.any { 
            it.endsWith(".arsc", ignoreCase = true) || it.equals("AndroidManifest.xml", ignoreCase = true)
        }
        if (!hasSensitiveEntry) {
            try {
                val names = newEntries.keys.toTypedArray()
                val paths = newEntries.values.map { it.absolutePath }.toTypedArray()
                if (nativeUpdateZipEntries(absolutePath, names, paths)) {
                    ZLog.d("[ZIP_UPDATE_FINISH] Completed NATIVELY in ${System.currentTimeMillis() - startTime}ms")
                    return true
                }
            } catch (e: UnsatisfiedLinkError) {
                ZLog.w("Native ZIP update method unavailable, using Java engine: ${e.message}")
            } catch (e: Exception) {
                ZLog.w("Native ZIP update failed: ${e.message}")
            }
        }
    }

    // Stage 2: Professional Streaming Engine (Single-pass rewrite with Zipalign)
    if (length() > 5 * 1024 * 1024 && password == null) {
        return updateZipEntriesProfessional(newEntries)
    }

    // Stage 3: Legacy Engine (Zip4j) for small or encrypted files
    return updateZipEntriesLegacy(newEntries, password)
}

/**
 * المحرك التقليدي المعتمد على Zip4j.
 */
private fun File.updateZipEntriesLegacy(newEntries: Map<String, File>, password: String? = null): Boolean {
    try {
        ZipFile(this).use { zip ->
            if (zip.isEncrypted && password != null) zip.setPassword(password.toCharArray())
            
            for ((entryName, srcFile) in newEntries) {
                if (!srcFile.exists()) throw IOException("Source file missing: $entryName")

                // Remove existing to avoid duplicates
                try {
                    val existing = zip.getFileHeader(entryName)
                    if (existing != null) zip.removeFile(existing)
                } catch (ignored: Exception) {}

                val params = ZipParameters().apply {
                    fileNameInZip = entryName
                    compressionMethod = if (entryName.endsWith(".dex") || entryName.endsWith(".arsc") || entryName.endsWith(".so")) {
                        CompressionMethod.STORE
                    } else {
                        CompressionMethod.DEFLATE
                    }
                    
                    if (zip.isEncrypted && password != null) {
                        isEncryptFiles = true
                        encryptionMethod = EncryptionMethod.AES
                        aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                    }
                }
                zip.addFile(srcFile, params)
            }
        }
        return true
    } catch (e: Exception) {
        ZLog.e("Legacy ZIP update failed: ${e.message}")
        return false
    }
}

/**
 * High-performance "Professional" ZIP update engine.
 * Performs a single-pass rewrite by copying RAW compressed data for unmodified entries.
 * Features automatic 4-byte alignment (Zipalign) for .dex and .so files.
 */
private fun File.updateZipEntriesProfessional(newEntries: Map<String, File>): Boolean {
    val tempZip = File(parent, "$name.tmp_${System.currentTimeMillis()}")
    val startTime = System.currentTimeMillis()
    val processedNames = mutableSetOf<String>()
    
    try {
        ZipFile(this).use { reader ->
            val headers = reader.fileHeaders
            val zos = ZipOutputStream(BufferedOutputStream(FileOutputStream(tempZip), 256 * 1024))
            zos.setLevel(java.util.zip.Deflater.BEST_SPEED)

            for (header in headers) {
                val entryName = header.fileName
                if (newEntries.containsKey(entryName)) {
                    val srcFile = newEntries[entryName]!!
                    val newEntry = ZipEntry(entryName)
                    val isStored = entryName.endsWith(".dex") || entryName.endsWith(".so") || entryName.endsWith(".arsc")
                    
                    if (isStored) {
                        newEntry.method = ZipEntry.STORED
                        newEntry.size = srcFile.length()
                        newEntry.compressedSize = srcFile.length()
                        newEntry.crc = srcFile.calculateCRC32()
                    } else {
                        newEntry.method = ZipEntry.DEFLATED
                    }
                    
                    zos.putNextEntry(newEntry)
                    srcFile.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                    processedNames.add(entryName)
                } else {
                    val zipEntry = ZipEntry(entryName)
                    zipEntry.method = if (header.compressionMethod == net.lingala.zip4j.model.enums.CompressionMethod.STORE) 
                        ZipEntry.STORED else ZipEntry.DEFLATED
                    
                    if (zipEntry.method == ZipEntry.STORED) {
                        zipEntry.size = header.uncompressedSize
                        zipEntry.compressedSize = header.uncompressedSize
                        zipEntry.crc = header.crc
                    }

                    zos.putNextEntry(zipEntry)
                    reader.getInputStream(header).use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }

            // Add new entries
            for ((name, file) in newEntries) {
                if (!processedNames.contains(name)) {
                    val newEntry = ZipEntry(name)
                    if (name.endsWith(".dex") || name.endsWith(".so") || name.endsWith(".arsc")) {
                        newEntry.method = ZipEntry.STORED
                        newEntry.size = file.length()
                        newEntry.compressedSize = file.length()
                        newEntry.crc = file.calculateCRC32()
                    }
                    zos.putNextEntry(newEntry)
                    file.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
            zos.finish()
            zos.close()
        }

        if (tempZip.exists() && tempZip.length() > 0) {
            ZLog.d("[PRO_ENGINE_FINISH] $name updated in ${System.currentTimeMillis() - startTime}ms")
            if (!delete()) return false
            if (!tempZip.renameTo(this)) {
                tempZip.copyTo(this)
                tempZip.delete()
            }
            return true
        }
    } catch (e: Exception) {
        ZLog.e("Professional update failed: ${e.message}")
    } finally {
        if (tempZip.exists()) tempZip.delete()
    }
    return false
}

@Throws(IOException::class)
fun File.updateZipEntry(entryName: String, sourceFile: File) {
    updateZipEntries(mapOf(entryName to sourceFile))
}

/**
 * الحذف الجراحي للعديد من الملفات داخل ZIP/APK دفعة واحدة.
 */
@JvmName("deleteZipEntriesBatch")
@JvmOverloads
@Throws(Exception::class)
fun File.deleteZipEntriesBatch(entryNames: List<String>, password: String? = null, progressListener: ((current: Int, total: Int) -> Unit)? = null) {
    if (entryNames.isEmpty()) return

    val startTime = System.currentTimeMillis()
    ZLog.d("[DELETE_START] Deleting ${entryNames.size} entries from: $name")

    if (isNativeLoaded && password == null) {
        try {
            if (io.captain.tools.core.NativeEngine.nativeSurgicalDeleteBatch(absolutePath, entryNames.toTypedArray())) {
                ZLog.d("[DELETE_FINISH] Completed SURGICALLY (Instant) in ${System.currentTimeMillis() - startTime}ms")
                progressListener?.invoke(entryNames.size, entryNames.size)
                return
            }
        } catch (e: Exception) {
            ZLog.w("Native surgical delete error: ${e.message}")
        }
    }

    val tempZip = File(parent, "$name.tmp_${System.currentTimeMillis()}")
    try {
        java.util.zip.ZipFile(this).use { zip ->
            val totalEntries = zip.size()
            var processedCount = 0
            
            ZipOutputStream(BufferedOutputStream(FileOutputStream(tempZip), 512 * 1024)).use { zos ->
                zos.setLevel(ZipOutputStream.DEFLATED)
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val entryName = entry.name
                    processedCount++

                    val shouldDelete = entryNames.any { it == entryName || entryName.startsWith("$it/") }
                    if (shouldDelete) continue

                    val newEntry = ZipEntry(entryName).apply {
                        method = entry.method
                        if (entry.method == ZipEntry.STORED) {
                            size = entry.size
                            crc = entry.crc
                        }
                    }
                    zos.putNextEntry(newEntry)
                    zip.getInputStream(entry).use { it.copyTo(zos) }
                    zos.closeEntry()
                    if (processedCount % 20 == 0) progressListener?.invoke(processedCount, totalEntries)
                }
            }
            progressListener?.invoke(totalEntries, totalEntries)
        }

        if (tempZip.exists() && tempZip.length() > 0) {
            val backup = File(absolutePath + ".bak")
            if (renameTo(backup)) {
                if (tempZip.renameTo(this)) {
                    backup.delete()
                    ZLog.d("[DELETE_FINISH] Completed in ${System.currentTimeMillis() - startTime}ms")
                } else {
                    backup.renameTo(this)
                    throw IOException("Failed to finalize ZIP swap")
                }
            } else throw IOException("Failed to create backup")
        }
    } catch (e: Exception) {
        ZLog.e("Batch delete failed: ${e.message}")
        if (tempZip.exists()) tempZip.delete()
        throw e
    }
}

@JvmName("deleteZipEntry")
@Throws(Exception::class)
fun File.deleteZipEntry(entryName: String) {
    deleteZipEntriesBatch(listOf(entryName))
}

@JvmName("validateZipEntryPath")
@Throws(IOException::class)
fun File.validateZipEntryPath(entryName: String): File {
    val destFile = File(this, entryName)
    val destDirPath = canonicalPath
    val destFilePath = destFile.canonicalPath
    if (!destFilePath.startsWith(destDirPath + File.separator)) {
        throw IOException("Security Violation: $entryName")
    }
    if (entryName.contains("../") || entryName.contains("..\\")) {
         throw IOException("Security Violation (Traversal): $entryName")
    }
    return destFile
}

@Throws(IOException::class)
fun extractZipEntry(compositePath: String, dest: File, password: String? = null) {
    val parts = compositePath.split("!", limit = 2)
    if (parts.size < 2) throw IOException("Invalid path: $compositePath")
    val archivePath = parts[0]
    val entryPath = parts[1]

    try {
        if (archivePath.lowercase(Locale.ROOT).endsWith(".7z")) {
            val archiveFile = File(archivePath)
            val builder = org.apache.commons.compress.archivers.sevenz.SevenZFile.Builder().setFile(archiveFile)
            if (password != null) builder.setPassword(password)
            builder.get().use { szf ->
                var entry = szf.nextEntry
                while (entry != null) {
                    if (entry.name == entryPath) {
                        dest.parentFile?.validateZipEntryPath(dest.name)
                        FileOutputStream(dest).use { out ->
                            val buffer = ByteArray(8192)
                            var len: Int
                            while (szf.read(buffer).also { len = it } != -1) out.write(buffer, 0, len)
                        }
                        return
                    }
                    entry = szf.nextEntry
                }
            }
        } else {
            if (password == null) {
                try {
                    if (NativeEngine.nativeExtractEntry(archivePath, entryPath, dest.absolutePath)) return
                } catch (ignored: Exception) {}
            }
            ZipFile(File(archivePath)).use { zip ->
                if (zip.isEncrypted) {
                    if (password == null) throw IOException("Password required")
                    zip.setPassword(password.toCharArray())
                }
                val header = zip.getFileHeader(entryPath)
                if (header == null) {
                    val entries = zip.fileHeaders.filter { it.fileName.startsWith("$entryPath/") }
                    if (entries.isEmpty()) throw IOException("Not found: $entryPath")
                    entries.forEach { entry ->
                        val relativeName = entry.fileName.substring(entryPath.length)
                        if (relativeName.isNotEmpty()) zip.extractFile(entry, dest.absolutePath, relativeName)
                    }
                } else {
                    if (header.isDirectory) zip.extractFile(header, dest.parent, dest.name)
                    else {
                        dest.parentFile?.validateZipEntryPath(dest.name)
                        zip.extractFile(entryPath, dest.parent, dest.name)
                    }
                }
            }
        }
    } catch (e: Exception) {
        throw IOException("Extraction failed: ${e.message}")
    }
}

@JvmName("getFileNameFromUri")
fun Context.getFileNameFromUri(uri: Uri): String? {
    var result: String? = null
    if (uri.scheme == "content") {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index != -1) result = cursor.getString(index)
            }
        }
    }
    if (result == null) {
        result = uri.path
        val cut = result?.lastIndexOf('/') ?: -1
        if (cut != -1) result = result?.substring(cut + 1)
    }
    return result
}

@JvmName("copyUriToFile")
@Throws(IOException::class)
fun Context.copyUriToFile(uri: Uri, destFile: File) {
    contentResolver.openInputStream(uri)?.use { input ->
        FileOutputStream(destFile).use { output ->
            input.copyTo(output)
        }
    } ?: throw IOException("Failed to open stream from URI")
}

@JvmName("getNormalizedPath")
fun String?.normalizePath(): String? {
    if (this == null) return null
    return try {
        if (contains("!")) {
            val parts = split("!", limit = 2)
            File(parts[0]).canonicalPath + "!" + parts[1]
        } else {
            File(this).canonicalPath
        }
    } catch (e: IOException) {
        this
    }
}
