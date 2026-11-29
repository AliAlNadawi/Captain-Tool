package io.captain.tools.core.archive

import io.captain.tools.core.NativeEngine
import io.captain.tools.core.system.TaskScheduler
import android.util.Log
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.ArchiveEntry
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.tukaani.xz.LZMA2Options
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipParameters
import org.apache.commons.compress.compressors.lz4.FramedLZ4CompressorInputStream
import org.apache.commons.compress.compressors.lz4.FramedLZ4CompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import org.apache.commons.compress.compressors.zstandard.ZstdCompressorInputStream
import org.apache.commons.compress.compressors.brotli.BrotliCompressorInputStream
import java.io.*
import java.util.ArrayList
import java.util.Locale
import io.captain.tools.util.updateZipEntries

/**
 * Professional Grade Archive Engine for Captain.
 * Handles multiple formats, encryption, and provides granular progress reporting.
 * Optimized with Native Engine for heavy operations.
 */
object ArchiveEngine {
    private const val TAG = "ArchiveEngine"
    private const val BUFFER_SIZE = 128 * 1024 // 128KB for high-speed I/O

    interface ProgressListener {
        fun onProgress(current: Long, total: Long, fileName: String)
    }

    /**
     * Attempts to repair an archive using Native Engine.
     */
    fun repairArchive(archiveFile: File, outputFile: File): Boolean {
        return NativeEngine.nativeRepairArchive(archiveFile.absolutePath, outputFile.absolutePath)
    }

    /**
     * Adds recovery data to an archive.
     */
    fun addRecoveryRecord(archiveFile: File, percentage: Int): Boolean {
        return NativeEngine.nativeAddRecoveryRecord(archiveFile.absolutePath, percentage)
    }

    /**
     * Checks if the archive has encrypted headers (names).
     */
    fun isHeaderEncrypted(file: File): Boolean {
        return NativeEngine.nativeIsHeaderEncrypted(file.absolutePath)
    }

    /**
     * Extracts an archive with auto-format detection and Native priority.
     */
    @Throws(Exception::class)
    fun extract(
        archiveFile: File,
        destDir: File,
        password: String? = null,
        listener: ProgressListener? = null
    ) {
        if (!destDir.exists() && !destDir.mkdirs()) {
            throw IOException("Failed to create destination directory: ${destDir.absolutePath}")
        }

        val name = archiveFile.name.lowercase(Locale.ROOT)
        val format = NativeEngine.nativeDetectFormat(archiveFile.absolutePath)

        when {
            format == "RAR" || name.endsWith(".rar") -> {
                val success = NativeEngine.nativeExtractRar(archiveFile.absolutePath, destDir.absolutePath, password ?: "")
                if (!success) throw IOException("Native RAR extraction failed")
            }
            format == "7Z" || name.endsWith(".7z") -> {
                extract7zJavaFallback(archiveFile, destDir, password, listener)
            }
            format == "ISO" || format == "WIM" || name.endsWith(".dmg") || name.endsWith(".iso") || name.endsWith(".wim") -> {
                val success = NativeEngine.nativeExtractLibArchive(archiveFile.absolutePath, destDir.absolutePath, password ?: "")
                if (!success) throw IOException("Native LibArchive extraction failed")
            }
            format == "ZIP" || name.endsWith(".zip") || name.endsWith(".apk") || name.endsWith(".jar") || name.endsWith(".zapk") -> {
                extractZip(archiveFile, destDir, password, listener)
            }
            name.endsWith(".tar.gz") || name.endsWith(".tgz") -> extractTarGz(archiveFile, destDir, listener)
            name.endsWith(".tar.xz") || name.endsWith(".txz") -> extractTarXz(archiveFile, destDir, listener)
            name.endsWith(".tar.bz2") || name.endsWith(".tbz2") -> extractTarBz2(archiveFile, destDir, listener)
            name.endsWith(".tar.zst") -> extractTarZstd(archiveFile, destDir, listener)
            name.endsWith(".tar.br") -> extractTarBrotli(archiveFile, destDir, listener)
            name.endsWith(".tar.lz4") -> extractTarLz4(archiveFile, destDir, listener)
            name.endsWith(".tar") -> extractTar(archiveFile, destDir, listener)
            else -> {
                try {
                    extractZip(archiveFile, destDir, password, listener)
                } catch (e: Exception) {
                    throw IOException("Unsupported or corrupted archive format: $name")
                }
            }
        }
    }

    /**
     * Compresses items into an archive with high control over format and security.
     */
    @Throws(Exception::class)
    fun compress(
        items: List<File>,
        targetArchive: File,
        format: String,
        level: Int, // 0-5
        method: Int = 0, // 0: LZMA2, 1: PPMd
        password: String? = null,
        encryptionType: String? = null,
        splitSize: Long = 0L,
        encryptHeaders: Boolean = false,
        addRecovery: Boolean = false,
        listener: ProgressListener? = null
    ) {
        val lowerFormat = format.lowercase(Locale.ROOT)
        when (lowerFormat) {
            "7z" -> {
                compress7zPro(items, targetArchive, level, password, encryptionType, encryptHeaders, listener)
                if (addRecovery) addRecoveryRecord(targetArchive, 5)
            }
            "zip" -> compressZip(items, targetArchive, level, password, encryptionType, splitSize, encryptHeaders, listener)
            "tar" -> compressTar(items, targetArchive, listener)
            "tar.gz", "tgz" -> compressTarGz(items, targetArchive, level, listener)
            "tar.xz", "txz" -> compressTarXz(items, targetArchive, level, listener)
            "tar.zst" -> compressTarZstd(items, targetArchive, level, listener)
            "tar.bz2", "tbz2" -> compressTarBz2(items, targetArchive, listener)
            "tar.lz4" -> compressTarLz4(items, targetArchive, listener)
            "tar.br" -> compressTarBrotli(items, targetArchive, listener)
            else -> throw IOException("Compression format not yet supported: $format")
        }
    }

    /**
     * Triggers a background warm-up of archive index.
     */
    fun warmUp(file: File) {
        if (!file.exists()) return
        TaskScheduler.submit(object : TaskScheduler.Task("Index Warm-up", TaskScheduler.Priority.LOW) {
            override fun onExecute() {
                try {
                    getArchiveEntries(file, null)
                } catch (ignored: Exception) {}
            }
        })
    }

    /**
     * Lists all entries in an archive with unified model.
     */
    @Throws(Exception::class)
    fun getArchiveEntries(archiveFile: File, password: String? = null): List<io.captain.tools.viewmodel.FilePaneViewModel.ArchiveEntryModel> {
        val entries = mutableListOf<io.captain.tools.viewmodel.FilePaneViewModel.ArchiveEntryModel>()
        val name = archiveFile.name.lowercase(Locale.ROOT)
        val format = NativeEngine.nativeDetectFormat(archiveFile.absolutePath)

        // Try Native High-Speed Parser for ZIP/APK/ZAPK first
        if (format == "ZIP" || name.endsWith(".zip") || name.endsWith(".apk") || name.endsWith(".jar") || name.endsWith(".zapk")) {
            val nativeEntries = NativeEngine.nativeGetArchiveEntries(archiveFile.absolutePath, password)
            if (nativeEntries != null && nativeEntries.isNotEmpty()) {
                nativeEntries.forEach { entryLine ->
                    val parts = entryLine.split("|")
                    if (parts.size >= 3) {
                        entries.add(io.captain.tools.viewmodel.FilePaneViewModel.ArchiveEntryModel(
                            parts[0], 
                            parts[2].toBoolean(), 
                            parts[1].toLong(), 
                            if (parts.size >= 4) parts[3].toLong() else 0L
                        ))
                    }
                }
                return entries
            }
        }

        // Native for other formats (RAR, 7Z, etc)
        when {
            format == "RAR" || format == "7Z" || format == "WIM" || format == "ISO" || format == "DMG" || 
            name.endsWith(".rar") || name.endsWith(".wim") || name.endsWith(".dmg") -> {
                val nativeEntries = NativeEngine.nativeGetArchiveEntries(archiveFile.absolutePath, password)
                nativeEntries?.forEach { entryLine ->
                    val parts = entryLine.split("|")
                    if (parts.size >= 3) {
                        entries.add(io.captain.tools.viewmodel.FilePaneViewModel.ArchiveEntryModel(
                            parts[0], 
                            parts[2].toBoolean(), 
                            parts[1].toLong(), 
                            0L
                        ))
                    }
                }
                if (entries.isNotEmpty()) return entries
            }
        }

        // Fallback to Java engines
        when {
            name.endsWith(".7z") -> {
                val builder = org.apache.commons.compress.archivers.sevenz.SevenZFile.Builder().setFile(archiveFile)
                if (password != null) builder.setPassword(password)
                builder.get().use { szf ->
                    var entry = szf.nextEntry
                    while (entry != null) {
                        entries.add(io.captain.tools.viewmodel.FilePaneViewModel.ArchiveEntryModel(entry.name, entry.isDirectory, entry.size, 0L))
                        entry = szf.nextEntry
                    }
                }
            }
            name.endsWith(".zip") || name.endsWith(".apk") || name.endsWith(".jar") || name.endsWith(".zapk") -> {
                ZipFile(archiveFile).use { zip ->
                    if (zip.isEncrypted) {
                        if (password == null) throw Exception("Password required for encrypted ZIP")
                        zip.setPassword(password.toCharArray())
                    }
                    zip.fileHeaders.forEach {
                        entries.add(io.captain.tools.viewmodel.FilePaneViewModel.ArchiveEntryModel(it.fileName, it.isDirectory, it.uncompressedSize, it.compressedSize))
                    }
                }
            }
            else -> {
                try {
                    val fis = FileInputStream(archiveFile)
                    val bis = BufferedInputStream(fis)
                    val stream: InputStream = when {
                        name.endsWith(".tar.gz") || name.endsWith(".tgz") -> GzipCompressorInputStream(bis)
                        name.endsWith(".tar.xz") || name.endsWith(".txz") -> XZCompressorInputStream(bis)
                        name.endsWith(".tar.bz2") || name.endsWith(".tbz2") -> BZip2CompressorInputStream(bis)
                        name.endsWith(".tar.zst") -> ZstdCompressorInputStream(bis)
                        name.endsWith(".tar.br") -> BrotliCompressorInputStream(bis)
                        else -> bis
                    }
                    
                    TarArchiveInputStream(stream).use { tis ->
                        var entry = tis.nextTarEntry
                        while (entry != null) {
                            entries.add(io.captain.tools.viewmodel.FilePaneViewModel.ArchiveEntryModel(entry.name, entry.isDirectory, entry.size, 0L))
                            entry = tis.nextTarEntry
                        }
                    }
                } catch (ignored: Exception) {}
            }
        }
        return entries
    }

    private fun compressZip(
        items: List<File>,
        targetArchive: File,
        level: Int,
        password: String?,
        encryptionType: String?,
        splitSize: Long,
        encryptHeaders: Boolean,
        listener: ProgressListener?
    ) {
        val params = ZipParameters().apply {
            compressionLevel = when (level) {
                0 -> CompressionLevel.NO_COMPRESSION
                1 -> CompressionLevel.FASTEST
                2 -> CompressionLevel.FAST
                3 -> CompressionLevel.NORMAL
                4 -> CompressionLevel.MAXIMUM
                5 -> CompressionLevel.ULTRA
                else -> CompressionLevel.NORMAL
            }
            if (!password.isNullOrEmpty()) {
                isEncryptFiles = true
                encryptionMethod = if (encryptionType?.contains("AES", ignoreCase = true) == true) {
                    EncryptionMethod.AES
                } else {
                    EncryptionMethod.ZIP_STANDARD
                }
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
        }

        val zipFile = ZipFile(targetArchive, password?.toCharArray())
        if (splitSize > 0) {
            val totalBytes = items.sumOf { if (it.isDirectory) 0L else it.length() }
            listener?.onProgress(0, totalBytes, "Starting Split Archive...")
            zipFile.createSplitZipFile(items, params, true, splitSize)
            listener?.onProgress(totalBytes, totalBytes, "Split Archive Complete")
        } else {
            val totalFiles = countFilesRecursive(items)
            var currentProcessed = 0L
            items.forEach { file ->
                if (file.isDirectory) zipFile.addFolder(file, params)
                else zipFile.addFile(file, params)
                currentProcessed++
                listener?.onProgress(currentProcessed, totalFiles, file.name)
            }
        }
    }

    private fun compress7zPro(
        items: List<File>,
        targetArchive: File,
        level: Int,
        password: String?,
        encryptionType: String?,
        encryptHeaders: Boolean,
        listener: ProgressListener?
    ) {
        val totalSourceSize = items.sumOf { countTotalSize(it) }
        val out = if (!password.isNullOrEmpty()) {
            SevenZOutputFile(targetArchive, password.toCharArray())
        } else {
            SevenZOutputFile(targetArchive)
        }
        
        out.use { out ->
            val lzma2Options = LZMA2Options()
            lzma2Options.dictSize = when (level) {
                0 -> 1024 * 1024; 1 -> 2 * 1024 * 1024; 2 -> 4 * 1024 * 1024
                3 -> 8 * 1024 * 1024; 4 -> 16 * 1024 * 1024; 5 -> 32 * 1024 * 1024
                else -> 8 * 1024 * 1024
            }
            lzma2Options.matchFinder = if (level <= 2) LZMA2Options.MF_HC4 else LZMA2Options.MF_BT4
            val methodConfig = org.apache.commons.compress.archivers.sevenz.SevenZMethodConfiguration(SevenZMethod.LZMA2, lzma2Options)
            out.setContentMethods(listOf(methodConfig))

            val totalFiles = countFilesRecursive(items)
            var filesCount = 0L

            fun addRecursive(file: File, internalPath: String) {
                val entryName = if (internalPath.isEmpty()) file.name else "$internalPath/${file.name}"
                val sanitizedName = entryName.replace("\\", "/").trimStart('/')
                if (sanitizedName.contains("..")) return 

                val entry = out.createArchiveEntry(file, sanitizedName)
                out.putArchiveEntry(entry)
                
                if (file.isFile) {
                    FileInputStream(file).use { fis ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        var len: Int
                        var totalRead = 0L
                        val fileSize = file.length()
                        while (fis.read(buffer).also { len = it } > 0) {
                            out.write(buffer, 0, len)
                            totalRead += len
                            if (fileSize > 10 * 1024 * 1024) { 
                                listener?.onProgress(filesCount, totalFiles, "${file.name} (${(totalRead * 100 / fileSize).toInt()}%)")
                            }
                        }
                    }
                }
                out.closeArchiveEntry()
                if (file.isDirectory) file.listFiles()?.forEach { addRecursive(it, sanitizedName) }
                filesCount++
                listener?.onProgress(filesCount, totalFiles, file.name)
            }
            items.forEach { addRecursive(it, "") }
        }
    }

    private fun compressTar(items: List<File>, targetArchive: File, listener: ProgressListener?) {
        val tos = TarArchiveOutputStream(BufferedOutputStream(FileOutputStream(targetArchive), BUFFER_SIZE))
        tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
        compressToStream(items, tos, listener)
    }

    private fun compressTarGz(items: List<File>, targetArchive: File, level: Int, listener: ProgressListener?) {
        val gzipLevel = when(level) { 0 -> 0; 1 -> 1; 2 -> 3; 3 -> 6; 4 -> 8; 5 -> 9; else -> 6 }
        val parameters = GzipParameters().apply { compressionLevel = gzipLevel }
        val gzos = GzipCompressorOutputStream(BufferedOutputStream(FileOutputStream(targetArchive), BUFFER_SIZE), parameters)
        val tos = TarArchiveOutputStream(gzos)
        tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
        compressToStream(items, tos, listener)
    }

    private fun compressTarXz(items: List<File>, targetArchive: File, level: Int, listener: ProgressListener?) {
        val xzLevel = when(level) { 0 -> 0; 1 -> 1; 2 -> 3; 3 -> 6; 4 -> 8; 5 -> 9; else -> 6 }
        val xzos = XZCompressorOutputStream(BufferedOutputStream(FileOutputStream(targetArchive), BUFFER_SIZE), xzLevel)
        val tos = TarArchiveOutputStream(xzos)
        tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
        compressToStream(items, tos, listener)
    }

    private fun compressTarZstd(items: List<File>, targetArchive: File, level: Int, listener: ProgressListener?) {
        val zstdLevel = when(level) { 0 -> 1; 1 -> 3; 2 -> 7; 3 -> 11; 4 -> 15; 5 -> 19; else -> 3 }
        val zstdOut = com.github.luben.zstd.ZstdOutputStream(BufferedOutputStream(FileOutputStream(targetArchive), BUFFER_SIZE), zstdLevel)
        zstdOut.setWorkers(NativeEngine.getOptimalThreadCount())
        val tos = TarArchiveOutputStream(zstdOut)
        tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
        compressToStream(items, tos, listener)
    }

    private fun compressTarBz2(items: List<File>, targetArchive: File, listener: ProgressListener?) {
        val bzos = BZip2CompressorOutputStream(BufferedOutputStream(FileOutputStream(targetArchive), BUFFER_SIZE))
        val tos = TarArchiveOutputStream(bzos)
        tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
        compressToStream(items, tos, listener)
    }

    private fun compressTarLz4(items: List<File>, targetArchive: File, listener: ProgressListener?) {
        val lz4os = FramedLZ4CompressorOutputStream(BufferedOutputStream(FileOutputStream(targetArchive), BUFFER_SIZE))
        val tos = TarArchiveOutputStream(lz4os)
        tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
        compressToStream(items, tos, listener)
    }

    private fun compressTarBrotli(items: List<File>, targetArchive: File, listener: ProgressListener?) {
        throw IOException("Brotli compression is currently read-only.")
    }

    private fun compressToStream(items: List<File>, aos: TarArchiveOutputStream, listener: ProgressListener?) {
        aos.use { out ->
            val totalFiles = countFilesRecursive(items)
            var filesCount = 0L
            fun addRecursive(file: File, internalPath: String) {
                val entryPath = if (internalPath.isEmpty()) file.name else "$internalPath/${file.name}"
                val entry = out.createArchiveEntry(file, entryPath)
                out.putArchiveEntry(entry)
                if (file.isFile) {
                    FileInputStream(file).use { fis ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        var len: Int
                        while (fis.read(buffer).also { len = it } > 0) out.write(buffer, 0, len)
                    }
                }
                out.closeArchiveEntry()
                if (file.isDirectory) file.listFiles()?.forEach { addRecursive(it, entryPath) }
                filesCount++
                listener?.onProgress(filesCount, totalFiles, file.name)
            }
            items.forEach { addRecursive(it, "") }
        }
    }

    private fun countFilesRecursive(items: List<File>): Long {
        var count = 0L
        fun walk(file: File) {
            count++
            if (file.isDirectory) file.listFiles()?.forEach { walk(it) }
        }
        items.forEach { walk(it) }
        return count
    }

    private fun countTotalSize(file: File): Long {
        if (file.isFile) return file.length()
        var size = 0L
        file.listFiles()?.forEach { size += countTotalSize(it) }
        return size
    }

    private fun extractZip(archiveFile: File, destDir: File, password: String?, listener: ProgressListener?) {
        ZipFile(archiveFile).use { zip ->
            if (zip.isEncrypted && password != null) zip.setPassword(password.toCharArray())
            val totalSize = archiveFile.length() 
            var processedBytes = 0L
            val destCanonical = destDir.canonicalPath
            zip.fileHeaders.forEach { header ->
                val sanitizedName = header.fileName.replace("\\", "/")
                val destFile = File(destDir, sanitizedName)
                if (!destFile.canonicalPath.startsWith(destCanonical)) {
                    Log.w(TAG, "Zip Slip attack detected in entry: ${header.fileName}, skipping")
                    return@forEach
                }
                if (header.isDirectory) destFile.mkdirs()
                else {
                    destFile.parentFile?.mkdirs()
                    zip.extractFile(header, destDir.absolutePath)
                }
                processedBytes += header.compressedSize
                listener?.onProgress(processedBytes, totalSize, header.fileName)
            }
        }
    }

    private fun extract7zJavaFallback(archiveFile: File, destDir: File, password: String?, listener: ProgressListener?) {
        val builder = SevenZFile.Builder().setFile(archiveFile)
        if (!password.isNullOrEmpty()) builder.setPassword(password)
        val destCanonical = destDir.canonicalPath
        builder.get().use { sevenZFile ->
            val totalSize = archiveFile.length()
            var processedBytes = 0L
            var entry = sevenZFile.nextEntry
            while (entry != null) {
                val entryName = entry.name.replace("\\", "/")
                val curFile = File(destDir, entryName)
                if (!curFile.canonicalPath.startsWith(destCanonical)) {
                    Log.w(TAG, "Zip Slip attack detected in entry: $entryName, skipping")
                    entry = sevenZFile.nextEntry
                    continue
                }
                if (entry.isDirectory) {
                    if (curFile.exists() && !curFile.isDirectory) curFile.delete()
                    curFile.mkdirs()
                } else {
                    if (curFile.exists() && curFile.isDirectory) curFile.deleteRecursively()
                    curFile.parentFile?.mkdirs()
                    FileOutputStream(curFile).use { out ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        var len: Int
                        while (sevenZFile.read(buffer).also { len = it } != -1) {
                            out.write(buffer, 0, len)
                            processedBytes += len
                        }
                    }
                }
                listener?.onProgress(processedBytes, totalSize, entry.name)
                entry = sevenZFile.nextEntry
            }
        }
    }

    private fun extractTarGz(archiveFile: File, destDir: File, listener: ProgressListener?) {
        val tis = TarArchiveInputStream(GzipCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile), BUFFER_SIZE)))
        extractStream(tis, archiveFile.length(), destDir, listener)
    }

    private fun extractTarXz(archiveFile: File, destDir: File, listener: ProgressListener?) {
        val tis = TarArchiveInputStream(XZCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile), BUFFER_SIZE)))
        extractStream(tis, archiveFile.length(), destDir, listener)
    }

    private fun extractTarBz2(archiveFile: File, destDir: File, listener: ProgressListener?) {
        val tis = TarArchiveInputStream(BZip2CompressorInputStream(BufferedInputStream(FileInputStream(archiveFile), BUFFER_SIZE)))
        extractStream(tis, archiveFile.length(), destDir, listener)
    }

    private fun extractTarZstd(archiveFile: File, destDir: File, listener: ProgressListener?) {
        val tis = TarArchiveInputStream(ZstdCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile), BUFFER_SIZE)))
        extractStream(tis, archiveFile.length(), destDir, listener)
    }

    private fun extractTarBrotli(archiveFile: File, destDir: File, listener: ProgressListener?) {
        val tis = TarArchiveInputStream(BrotliCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile), BUFFER_SIZE)))
        extractStream(tis, archiveFile.length(), destDir, listener)
    }

    private fun extractTarLz4(archiveFile: File, destDir: File, listener: ProgressListener?) {
        val tis = TarArchiveInputStream(FramedLZ4CompressorInputStream(BufferedInputStream(FileInputStream(archiveFile), BUFFER_SIZE)))
        extractStream(tis, archiveFile.length(), destDir, listener)
    }

    private fun extractTar(archiveFile: File, destDir: File, listener: ProgressListener?) {
        val tis = TarArchiveInputStream(BufferedInputStream(FileInputStream(archiveFile), BUFFER_SIZE))
        extractStream(tis, archiveFile.length(), destDir, listener)
    }

    private fun extractStream(ais: ArchiveInputStream<out ArchiveEntry>, totalSize: Long, destDir: File, listener: ProgressListener?) {
        val destCanonical = destDir.canonicalPath
        ais.use { stream ->
            var processedBytes = 0L
            var entry = stream.nextEntry
            while (entry != null) {
                val entryName = entry.name.replace("\\", "/")
                val curFile = File(destDir, entryName)
                if (!curFile.canonicalPath.startsWith(destCanonical)) {
                    Log.w(TAG, "Zip Slip attack detected in entry: $entryName, skipping")
                    entry = stream.nextEntry
                    continue
                }
                if (entry.isDirectory) {
                    if (curFile.exists() && !curFile.isDirectory) curFile.delete()
                    curFile.mkdirs()
                } else {
                    if (curFile.exists() && curFile.isDirectory) curFile.deleteRecursively()
                    curFile.parentFile?.mkdirs()
                    FileOutputStream(curFile).use { out ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        var len: Int
                        while (stream.read(buffer).also { len = it } != -1) {
                            out.write(buffer, 0, len)
                            processedBytes += len
                        }
                    }
                }
                listener?.onProgress(processedBytes, totalSize, entry.name)
                entry = stream.nextEntry
            }
        }
    }

    @Throws(Exception::class)
    fun rebuildArchive(archiveFile: File, updates: Map<String, File>, password: String? = null, listener: ProgressListener? = null) {
        val name = archiveFile.name.lowercase(Locale.ROOT)
        if (name.endsWith(".7z")) rebuild7z(archiveFile, updates, password, listener)
        else archiveFile.updateZipEntries(updates, password)
    }

    private fun rebuild7z(archiveFile: File, updates: Map<String, File>, password: String?, listener: ProgressListener?) {
        val tempDir = File(archiveFile.parentFile, ".rebuild_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            extract7zJavaFallback(archiveFile, tempDir, password, object : ProgressListener {
                override fun onProgress(current: Long, total: Long, fileName: String) {
                    listener?.onProgress(current / 2, total, "Extracting: $fileName")
                }
            })
            for ((entryName, srcFile) in updates) {
                val target = File(tempDir, entryName).apply { parentFile?.mkdirs() }
                srcFile.copyTo(target, overwrite = true)
            }
            val tempArchive = File(archiveFile.parentFile, archiveFile.name + ".tmp")
            compress7zPro(tempDir.listFiles()?.toList() ?: emptyList(), tempArchive, 3, password, null, false, object : ProgressListener {
                override fun onProgress(current: Long, total: Long, fileName: String) {
                    listener?.onProgress((total / 2) + (current / 2), total, "Compressing: $fileName")
                }
            })
            if (tempArchive.exists() && tempArchive.length() > 0) {
                if (archiveFile.delete()) {
                    if (!tempArchive.renameTo(archiveFile)) {
                        tempArchive.copyTo(archiveFile)
                        tempArchive.delete()
                    }
                }
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Throws(Exception::class)
    fun updateEntry(archiveFile: File, entryName: String, newContent: ByteArray, password: String? = null) {
        val name = archiveFile.name.lowercase(Locale.ROOT)
        when {
            name.endsWith(".zip") || name.endsWith(".apk") || name.endsWith(".jar") || name.endsWith(".zapk") -> {
                ZipFile(archiveFile).use { zip ->
                    if (zip.isEncrypted) {
                        if (password == null) throw Exception("Password required for encrypted ZIP")
                        zip.setPassword(password.toCharArray())
                    }
                    val parameters = ZipParameters().apply { fileNameInZip = entryName }
                    zip.addStream(ByteArrayInputStream(newContent), parameters)
                }
            }
            name.endsWith(".7z") -> update7zEntry(archiveFile, entryName, newContent, password)
            else -> throw Exception("Update not supported for this format: $name")
        }
    }

    private fun update7zEntry(archiveFile: File, entryName: String, newContent: ByteArray, password: String?) {
        val tempArchive = File(archiveFile.parent, archiveFile.name + ".tmp_" + System.currentTimeMillis())
        try {
            val builder = SevenZFile.Builder().setFile(archiveFile)
            if (password != null) builder.setPassword(password)
            SevenZOutputFile(tempArchive).use { out ->
                builder.get().use { szf ->
                    var entry = szf.nextEntry
                    while (entry != null) {
                        if (entry.name == entryName) {
                            out.putArchiveEntry(out.createArchiveEntry(File("dummy"), entryName))
                            out.write(newContent)
                            out.closeArchiveEntry()
                        } else {
                            out.putArchiveEntry(out.createArchiveEntry(File("dummy"), entry.name))
                            val buffer = ByteArray(BUFFER_SIZE)
                            var len: Int
                            while (szf.read(buffer).also { len = it } != -1) out.write(buffer, 0, len)
                            out.closeArchiveEntry()
                        }
                        entry = szf.nextEntry
                    }
                }
            }
            if (archiveFile.delete() && !tempArchive.renameTo(archiveFile)) throw Exception("Rename failed")
        } finally {
            if (tempArchive.exists()) tempArchive.delete()
        }
    }

    @Throws(Exception::class)
    fun deleteEntry(archiveFile: File, entryName: String, password: String? = null) {
        val name = archiveFile.name.lowercase(Locale.ROOT)
        if (name.endsWith(".zip") || name.endsWith(".apk") || name.endsWith(".jar")) {
            ZipFile(archiveFile).use { zip ->
                if (zip.isEncrypted) {
                    if (password == null) throw Exception("Password required")
                    zip.setPassword(password.toCharArray())
                }
                zip.removeFile(entryName)
            }
        } else throw Exception("Operation not supported")
    }

    @Throws(Exception::class)
    fun renameEntry(archiveFile: File, oldName: String, newName: String, password: String? = null) {
        val name = archiveFile.name.lowercase(Locale.ROOT)
        if (name.endsWith(".zip") || name.endsWith(".apk") || name.endsWith(".jar")) {
            ZipFile(archiveFile).use { zip ->
                if (zip.isEncrypted) {
                    if (password == null) throw Exception("Password required")
                    zip.setPassword(password.toCharArray())
                }
                zip.renameFile(oldName, newName)
            }
        } else throw Exception("Operation not supported")
    }

    @Throws(Exception::class)
    fun addFilesToArchive(archiveFile: File, files: List<File>, targetPath: String, password: String? = null) {
        val name = archiveFile.name.lowercase(Locale.ROOT)
        if (name.endsWith(".zip") || name.endsWith(".apk") || name.endsWith(".jar")) {
            ZipFile(archiveFile).use { zip ->
                if (zip.isEncrypted) {
                    if (password == null) throw Exception("Password required")
                    zip.setPassword(password.toCharArray())
                }
                val parameters = ZipParameters()
                if (targetPath.isNotEmpty()) parameters.rootFolderNameInZip = targetPath
                zip.addFiles(files, parameters)
            }
        } else throw Exception("Operation not supported")
    }
}
