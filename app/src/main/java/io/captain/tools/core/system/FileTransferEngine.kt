package io.captain.tools.core.system

import io.captain.tools.model.FileModel
import io.captain.tools.util.ZLog
import io.captain.tools.util.formatSize
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * FileTransferEngine — محرك نقل ونسخ الملفات فائق السرعة والدقة.
 * يماثل محركات MT Manager و MiXplorer و Solid Explorer:
 * - فحص وحساب الحجم الإجمالي مسبقاً (Pre-calculated Total Bytes & Files)
 * - نقل تدفقي بـ Buffer عالي الأداء (128 KB)
 * - عداد سرعة ناعم (Smoothed Speedometer MB/s)
 * - حساب دقيق للوقت المتبقي (ETA)
 * - إيقاف وإلغاء فوري بدون بقاء ملفات جزئية تالفة (Clean on Cancel)
 * - الحفاظ على طوابع الوقت للملفات (Preserves lastModified)
 */
object FileTransferEngine {

    private const val TAG = "FileTransferEngine"
    private const val BUFFER_SIZE = 128 * 1024 // 128 KB Buffer for maximum flash throughput

    data class TransferStats(
        val totalBytes: Long,
        val totalFiles: Int
    )

    data class ProgressInfo(
        val bytesTransferred: Long,
        val totalBytes: Long,
        val currentFileName: String,
        val currentFileBytes: Long,
        val currentFileTotal: Long,
        val speedBytesPerSec: Long,
        val etaSeconds: Long,
        val filesCompleted: Int,
        val totalFiles: Int
    ) {
        val totalPercent: Int
            get() = if (totalBytes > 0) ((bytesTransferred * 100) / totalBytes).coerceIn(0, 100).toInt() else 0

        val currentFilePercent: Int
            get() = if (currentFileTotal > 0) ((currentFileBytes * 100) / currentFileTotal).coerceIn(0, 100).toInt() else 0

        val formattedSpeed: String
            get() = "${speedBytesPerSec.formatSize()}/s"

        val formattedEta: String
            get() {
                if (etaSeconds <= 0 || etaSeconds > 86400) return "--:--"
                val mins = etaSeconds / 60
                val secs = etaSeconds % 60
                return if (mins > 60) {
                    val hours = mins / 60
                    val remMins = mins % 60
                    String.format("%02d:%02d:%02d", hours, remMins, secs)
                } else {
                    String.format("%02d:%02d", mins, secs)
                }
            }
    }

    interface TransferListener {
        fun onProgress(info: ProgressInfo)
        fun isCancelled(): Boolean
    }

    /**
     * حساب الحجم الإجمالي وعدد الملفات لجميع العناصر المختارة قبل بدء النقل.
     */
    fun calculateStats(sources: List<FileModel>, isCancelled: () -> Boolean = { false }): TransferStats {
        var totalBytes = 0L
        var totalFiles = 0

        for (item in sources) {
            if (isCancelled()) break
            val file = item.realFile ?: File(item.path)
            if (!file.exists()) continue
            if (file.isDirectory) {
                val sub = calculateDirStats(file, isCancelled)
                totalBytes += sub.totalBytes
                totalFiles += sub.totalFiles
            } else {
                totalBytes += file.length()
                totalFiles++
            }
        }

        return TransferStats(totalBytes = totalBytes, totalFiles = totalFiles.coerceAtLeast(1))
    }

    private fun calculateDirStats(dir: File, isCancelled: () -> Boolean): TransferStats {
        var bytes = 0L
        var files = 0
        val children = dir.listFiles() ?: return TransferStats(0, 0)

        for (child in children) {
            if (isCancelled()) break
            if (child.isDirectory) {
                val sub = calculateDirStats(child, isCancelled)
                bytes += sub.totalBytes
                files += sub.totalFiles
            } else {
                bytes += child.length()
                files++
            }
        }
        return TransferStats(bytes, files)
    }

    /**
     * نسخ ملف أو مجلد مع إرسال التقدم وحساب السرعة والوقت المتبقي.
     */
    fun copy(
        source: File,
        target: File,
        stats: TransferStats,
        transferredBytesTracker: LongArray, // single-element array to track across recursion
        completedFilesTracker: IntArray,
        listener: TransferListener
    ) {
        if (listener.isCancelled()) return

        if (source.isDirectory) {
            if (!target.exists() && !target.mkdirs()) {
                throw IOException("Failed to create target directory: ${target.absolutePath}")
            }
            val children = source.listFiles() ?: return
            for (child in children) {
                if (listener.isCancelled()) break
                val destChild = File(target, child.name)
                copy(child, destChild, stats, transferredBytesTracker, completedFilesTracker, listener)
            }
            target.setLastModified(source.lastModified())
        } else {
            copySingleFile(source, target, stats, transferredBytesTracker, completedFilesTracker, listener)
        }
    }

    /**
     * نسخ ملف مفرد عبر Buffer 128KB مع الحساب الفوري للسرعة وحذف الملف في حال الإلغاء.
     */
    private fun copySingleFile(
        source: File,
        target: File,
        stats: TransferStats,
        transferredBytesTracker: LongArray,
        completedFilesTracker: IntArray,
        listener: TransferListener
    ) {
        val fileSize = source.length()
        var fileBytesRead = 0L
        var lastSpeedCalcTime = System.currentTimeMillis()
        var bytesSinceLastCalc = 0L
        var currentSpeed = 0L

        // التأكد من وجود المجلد الأب
        target.parentFile?.let {
            if (!it.exists()) it.mkdirs()
        }

        var success = false
        try {
            FileInputStream(source).use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var bytesRead: Int

                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        if (listener.isCancelled()) {
                            ZLog.d("$TAG: Copy cancelled by user while writing ${target.name}")
                            break
                        }

                        output.write(buffer, 0, bytesRead)
                        fileBytesRead += bytesRead
                        transferredBytesTracker[0] += bytesRead.toLong()
                        bytesSinceLastCalc += bytesRead

                        val now = System.currentTimeMillis()
                        val elapsed = now - lastSpeedCalcTime

                        // تحديث السرعة والـ ETA كل 350 ميلي ثانية لتجنب التذبذب
                        if (elapsed >= 350) {
                            currentSpeed = (bytesSinceLastCalc * 1000) / elapsed
                            lastSpeedCalcTime = now
                            bytesSinceLastCalc = 0L

                            val remainingBytes = (stats.totalBytes - transferredBytesTracker[0]).coerceAtLeast(0)
                            val eta = if (currentSpeed > 0) remainingBytes / currentSpeed else 0L

                            listener.onProgress(
                                ProgressInfo(
                                    bytesTransferred = transferredBytesTracker[0],
                                    totalBytes = stats.totalBytes,
                                    currentFileName = source.name,
                                    currentFileBytes = fileBytesRead,
                                    currentFileTotal = fileSize,
                                    speedBytesPerSec = currentSpeed,
                                    etaSeconds = eta,
                                    filesCompleted = completedFilesTracker[0],
                                    totalFiles = stats.totalFiles
                                )
                            )
                        }
                    }
                }
            }

            if (!listener.isCancelled()) {
                target.setLastModified(source.lastModified())
                completedFilesTracker[0]++
                success = true

                // تحديث نهائي للملف
                val remainingBytes = (stats.totalBytes - transferredBytesTracker[0]).coerceAtLeast(0)
                val eta = if (currentSpeed > 0) remainingBytes / currentSpeed else 0L
                listener.onProgress(
                    ProgressInfo(
                        bytesTransferred = transferredBytesTracker[0],
                        totalBytes = stats.totalBytes,
                        currentFileName = source.name,
                        currentFileBytes = fileSize,
                        currentFileTotal = fileSize,
                        speedBytesPerSec = currentSpeed,
                        etaSeconds = eta,
                        filesCompleted = completedFilesTracker[0],
                        totalFiles = stats.totalFiles
                    )
                )
            }
        } finally {
            // تنظيف الملف غير المكتمل إذا أُلغيت العملية أو حدث خطأ
            if (!success && target.exists()) {
                try {
                    target.delete()
                    ZLog.d("$TAG: Deleted partial corrupted file: ${target.absolutePath}")
                } catch (delEx: Exception) {
                    ZLog.w("$TAG: Failed to clean partial file: ${delEx.message}")
                }
            }
        }
    }

    /**
     * نقل ملف أو مجلد (Move):
     * يحاول أولاً renameTo الفوري (0 ميلي ثانية) إذا كان داخل نفس وحدة التخزين.
     * إذا فشل (Cross-device move)، ينسخ تدفقياً ثم يحذف المصدر بأمان بعد التحقق.
     */
    fun move(
        source: File,
        target: File,
        stats: TransferStats,
        transferredBytesTracker: LongArray,
        completedFilesTracker: IntArray,
        listener: TransferListener
    ) {
        if (listener.isCancelled()) return

        // المحاولة 1: النقل الذري الفوري (Atomic Rename)
        if (source.renameTo(target)) {
            val size = if (source.isDirectory) 0L else target.length()
            transferredBytesTracker[0] += size
            completedFilesTracker[0]++
            listener.onProgress(
                ProgressInfo(
                    bytesTransferred = transferredBytesTracker[0],
                    totalBytes = stats.totalBytes,
                    currentFileName = source.name,
                    currentFileBytes = size,
                    currentFileTotal = size,
                    speedBytesPerSec = 0,
                    etaSeconds = 0,
                    filesCompleted = completedFilesTracker[0],
                    totalFiles = stats.totalFiles
                )
            )
            return
        }

        // المحاولة 2: النسخ التدقيقي مع شريط التقدم ثم حذف المصدر
        copy(source, target, stats, transferredBytesTracker, completedFilesTracker, listener)

        if (!listener.isCancelled() && target.exists()) {
            if (source.isDirectory) {
                deleteDirRecursive(source, listener)
            } else {
                source.delete()
            }
        }
    }

    private fun deleteDirRecursive(dir: File, listener: TransferListener) {
        if (listener.isCancelled()) return
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) deleteDirRecursive(child, listener)
            else child.delete()
        }
        dir.delete()
    }
}
