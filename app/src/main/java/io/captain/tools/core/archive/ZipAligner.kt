package io.captain.tools.core.archive

import io.captain.tools.util.ZLog
import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Industrial ZipAligner (Kotlin Modernized).
 * Ensures APK entries are aligned for memory-mapped access.
 * Specific support for 16KB page alignment (Android 15+ requirement for native libs).
 */
object ZipAligner {

    private const val ALIGNMENT = 4
    private const val PAGE_ALIGNMENT = 16384 // 16KB for Android 15+

    fun interface ProgressListener {
        fun onProgress(current: Int, total: Int, name: String)
    }

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun align(input: File, output: File, listener: ProgressListener? = null) {
        alignJava(input, output, listener)
    }

    /**
     * Checks if a ZIP file is already aligned (simplified heuristic).
     */
    @JvmStatic
    fun isAligned(file: File): Boolean {
        return try {
            ZipFile(file).use { zipFile ->
                val entries = zipFile.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.method == ZipEntry.STORED) {
                        val extra = entry.extra ?: return false
                        
                        // Look for 0xD9D9 alignment tag
                        var found = false
                        for (i in 0 until extra.size - 1) {
                            if ((extra[i].toInt() and 0xFF) == 0xD9 && (extra[i + 1].toInt() and 0xFF) == 0xD9) {
                                found = true
                                break
                            }
                        }
                        if (!found) return false
                    }
                }
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun alignJava(input: File, output: File, listener: ProgressListener?) {
        val startTime = System.currentTimeMillis()
        ZipFile(input).use { zipFile ->
            val total = zipFile.size()
            var current = 0
            
            FileOutputStream(output).use { fos ->
                val cos = CountingOutputStream(fos)
                ZipOutputStream(cos).use { zos ->
                    // Preservation mode: use original method for entries
                    zos.setLevel(ZipOutputStream.STORED) 
                    
                    val entries = zipFile.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        val name = entry.name
                        current++
                        
                        listener?.onProgress(current, total, name)
                        
                        val newEntry = ZipEntry(name).apply {
                            method = entry.method
                            comment = entry.comment
                            time = entry.time
                        }

                        if (entry.method == ZipEntry.STORED) {
                            newEntry.size = entry.size
                            newEntry.crc = entry.crc
                            
                            val currentPos = cos.count
                            val nameLength = name.toByteArray(Charsets.UTF_8).size
                            
                            // 16KB for native libs, 4KB for arsc/manifest
                            val alignment = if (name.endsWith(".so") || name.contains("lib/")) PAGE_ALIGNMENT else ALIGNMENT
                            
                            // Align data start: currentPos + Header(30) + NameLength + ExtraLength
                            val offset = currentPos + 30 + nameLength
                            var padding = ((alignment - (offset % alignment)) % alignment).toInt()
                            
                            if (padding > 0) {
                                // Account for 4-byte extra field header (0xD9D9 + size)
                                padding = ((alignment - ((offset + 4) % alignment)) % alignment).toInt()
                                
                                val bb = ByteBuffer.allocate(padding + 4).apply {
                                    order(ByteOrder.LITTLE_ENDIAN)
                                    putShort(0xD9D9.toShort())
                                    putShort(padding.toShort())
                                    for (i in 0 until padding) put(0.toByte())
                                }
                                newEntry.extra = bb.array()
                            }
                        }

                        zos.putNextEntry(newEntry)
                        zipFile.getInputStream(entry).use { inputStream ->
                            inputStream.copyTo(zos, bufferSize = 128 * 1024)
                        }
                        zos.closeEntry()
                    }
                }
            }
        }
        ZLog.i("Industrial ZipAlign completed in ${System.currentTimeMillis() - startTime}ms")
    }

    private class CountingOutputStream(private val out: OutputStream) : OutputStream() {
        var count: Long = 0
            private set

        override fun write(b: Int) {
            out.write(b)
            count++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            count += len.toLong()
        }

        override fun close() = out.close()
        override fun flush() = out.flush()
    }
}
