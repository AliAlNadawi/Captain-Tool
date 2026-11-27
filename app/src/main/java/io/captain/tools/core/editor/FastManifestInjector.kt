package io.captain.tools.core.editor

import io.captain.tools.util.ZLog
import java.io.*
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * محرك حقن الملفات السريع والمستقر.
 * يدعم تحديث AndroidManifest.xml و resources.arsc بأسلوب البث السريع.
 */
object FastManifestInjector {
    private const val MANIFEST_NAME = "AndroidManifest.xml"
    private const val ARSC_NAME = "resources.arsc"

    @Throws(IOException::class)
    fun inject(apkFile: File, newManifestBytes: ByteArray): Boolean {
        val map = mapOf(MANIFEST_NAME to newManifestBytes)
        return injectMultiple(apkFile, map)
    }

    @Throws(IOException::class)
    fun injectMultiple(apkFile: File, updates: Map<String, ByteArray>): Boolean {
        val startTime = System.currentTimeMillis()
        val tempApk = File(apkFile.parent, apkFile.name + ".tmp_" + System.currentTimeMillis())
        
        ZLog.d("Starting fast injection for ${updates.keys} into ${apkFile.name}")

        try {
            ZipFile(apkFile).use { reader ->
                val fos = FileOutputStream(tempApk)
                val bos = BufferedOutputStream(fos, 512 * 1024)
                ZipOutputStream(bos).use { zos ->
                    zos.setLevel(1) 

                    val entries = reader.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        
                        // Check if this entry is in the update map
                        val updateBytes = updates[entry.name] ?: updates["/" + entry.name]
                        
                        if (updateBytes != null) {
                            val newEntry = ZipEntry(entry.name).apply {
                                method = ZipEntry.STORED
                                size = updateBytes.size.toLong()
                                compressedSize = updateBytes.size.toLong()
                                crc = calculateCRC(updateBytes)
                                time = System.currentTimeMillis()
                            }
                            zos.putNextEntry(newEntry)
                            zos.write(updateBytes)
                            zos.closeEntry()
                            ZLog.d("File ${entry.name} injected (STORED, size: ${updateBytes.size})")
                        } else {
                            val newEntry = ZipEntry(entry.name).apply {
                                method = entry.method
                                if (entry.method == ZipEntry.STORED) {
                                    size = entry.size
                                    compressedSize = entry.compressedSize
                                    crc = entry.crc
                                }
                                extra = entry.extra
                                comment = entry.comment
                                time = entry.time
                            }
                            zos.putNextEntry(newEntry)
                            reader.getInputStream(entry).use { it.copyTo(zos) }
                            zos.closeEntry()
                        }
                    }
                    
                    // Handle cases where a file might be NEW (not in original zip)
                    for ((name, bytes) in updates) {
                        val exists = reader.getEntry(name) != null || reader.getEntry("/$name") != null
                        if (!exists) {
                            val newEntry = ZipEntry(name).apply {
                                method = ZipEntry.STORED
                                size = bytes.size.toLong()
                                compressedSize = bytes.size.toLong()
                                crc = calculateCRC(bytes)
                                time = System.currentTimeMillis()
                            }
                            zos.putNextEntry(newEntry)
                            zos.write(bytes)
                            zos.closeEntry()
                            ZLog.d("New file $name added via injection")
                        }
                    }
                }
            }

            if (tempApk.exists() && tempApk.length() > 0) {
                if (apkFile.delete()) {
                    if (tempApk.renameTo(apkFile)) {
                        ZLog.d("Injection successful in ${System.currentTimeMillis() - startTime}ms")
                        return true
                    } else {
                        tempApk.copyTo(apkFile)
                        tempApk.delete()
                        return true
                    }
                }
            }
        } catch (e: Exception) {
            ZLog.e("Fast injection failed: ${e.message}", e)
            if (tempApk.exists()) tempApk.delete()
            throw e
        }
        return false
    }

    private fun calculateCRC(data: ByteArray): Long {
        val crc = CRC32()
        crc.update(data)
        return crc.value
    }
}
