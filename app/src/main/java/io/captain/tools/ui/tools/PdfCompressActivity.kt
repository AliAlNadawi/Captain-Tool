package io.captain.tools.ui.tools

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivityPdfCompressBinding
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.util.ZLog
import io.captain.tools.util.getFileNameFromUri
import io.captain.tools.util.showLoadingDialog
import java.io.File
import java.io.FileOutputStream

class PdfCompressActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfCompressBinding
    private var selectedFileUri: Uri? = null
    private var originalSizeBytes: Long = 0

    companion object {
        private const val TAG = "PdfCompressActivity"
    }

    private val pickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            selectedFileUri = it
            val fileName = getFileNameFromUri(it) ?: getString(R.string.open_pdf_title)
            binding.tvSelectedFileName.text = fileName
            analyzeFile(it)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityPdfCompressBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.appBarLayout) { view, insets ->
            val statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            view.updatePadding(top = statusBars.top)
            insets
        }

        setupUI()
    }

    private fun setupUI() {
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.cardSelectFile.setOnClickListener {
            pickerLauncher.launch("application/pdf")
        }

        binding.btnCompress.setOnClickListener {
            if (selectedFileUri == null) {
                Toast.makeText(this, R.string.open_pdf_title, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            performCompress()
        }
    }

    private fun analyzeFile(uri: Uri) {
        try {
            contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                originalSizeBytes = afd.length
            }
            val sizeStr = formatFileSize(originalSizeBytes)
            binding.tvFileInfo.text = "حجم الملف الأصلي: $sizeStr"
            binding.compressOptionsContainer.visibility = View.VISIBLE
        } catch (e: Exception) {
            ZLog.e("$TAG: Analyze failed: ${e.message}", e)
            Toast.makeText(this, getString(R.string.analyze_failed, e.message), Toast.LENGTH_SHORT).show()
        }
    }

    private fun getCompressionQuality(): Float {
        return when (binding.chipGroupQuality.checkedChipId) {
            R.id.chipLow -> 0.80f     // Light compression — high quality
            R.id.chipMedium -> 0.50f  // Medium compression
            R.id.chipHigh -> 0.25f    // Heavy compression — smaller size
            else -> 0.80f
        }
    }

    private fun performCompress() {
        val uri = selectedFileUri ?: return
        val quality = getCompressionQuality()
        val progress = showLoadingDialog(this, R.string.processing)

        TaskScheduler.submit(object : TaskScheduler.Task(getString(R.string.compress_pdf), TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    contentResolver.openInputStream(uri)?.use { inputStream ->
                        PDDocument.load(inputStream).use { doc ->
                            var imagesCompressed = 0

                            for (pageIndex in 0 until doc.numberOfPages) {
                                if (isCancelled()) break
                                val page = doc.getPage(pageIndex)
                                val resources = page.resources ?: continue

                                for (xObjectName in resources.xObjectNames) {
                                    try {
                                        val xObject = resources.getXObject(xObjectName)
                                        if (xObject is PDImageXObject) {
                                            var image: Bitmap? = null
                                            try {
                                                image = xObject.image
                                                if (image != null) {
                                                    // Re-compress image as JPEG
                                                    val compressedImage = JPEGFactory.createFromImage(doc, image, quality)
                                                    resources.put(xObjectName, compressedImage)
                                                    imagesCompressed++
                                                }
                                            } catch (oom: OutOfMemoryError) {
                                                ZLog.w("$TAG: OOM compressing image on page $pageIndex — skipping image")
                                                System.gc()
                                            } finally {
                                                try { image?.recycle() } catch (_: Exception) {}
                                            }
                                        }
                                    } catch (imgErr: Exception) {
                                        ZLog.w("$TAG: Skipped image on page $pageIndex: ${imgErr.message}")
                                    }
                                }
                            }

                            val baseDir = File(Environment.getExternalStorageDirectory(), "z/documents")
                            if (!baseDir.exists()) baseDir.mkdirs()
                            val originalName = getFileNameFromUri(uri)?.replace(".pdf", "", true) ?: "compressed"
                            val finalFile = getUniqueOutputFile(baseDir, "${originalName}_compressed", "pdf")

                            FileOutputStream(finalFile).use { fos ->
                                doc.save(fos)
                            }

                            val newSizeBytes = finalFile.length()
                            val savedPercent = if (originalSizeBytes > 0) {
                                (((originalSizeBytes - newSizeBytes) * 100) / originalSizeBytes).toInt().coerceAtLeast(0)
                            } else 0

                            TaskScheduler.runOnMain {
                                progress.dismiss()
                                showSuccessDialog(finalFile, imagesCompressed, savedPercent)
                            }
                        }
                    }
                } catch (e: Exception) {
                    ZLog.e("$TAG: Compress failed: ${e.message}", e)
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(this@PdfCompressActivity, "فشل الضغط: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        })
    }

    private fun getUniqueOutputFile(dir: File, baseName: String, extension: String): File {
        var file = File(dir, "$baseName.$extension")
        var count = 1
        while (file.exists()) {
            file = File(dir, "${baseName}_$count.$extension")
            count++
        }
        return file
    }

    private fun showSuccessDialog(file: File, imagesCompressed: Int, savedPercent: Int) {
        val newSize = formatFileSize(file.length())
        val originalSize = formatFileSize(originalSizeBytes)

        AlertDialog.Builder(this)
            .setTitle(R.string.operation_successful)
            .setMessage(
                "تم ضغط الملف بنجاح!\n\n" +
                "الحجم الأصلي: $originalSize\n" +
                "الحجم الجديد: $newSize\n" +
                "نسبة التوفير: $savedPercent%\n" +
                "صور مضغوطة: $imagesCompressed"
            )
            .setPositiveButton(R.string.open) { _, _ ->
                val intent = Intent(this, io.captain.tools.ui.common.PdfViewerActivity::class.java).apply {
                    putExtra("filePath", file.absolutePath)
                }
                startActivity(intent)
                finish()
            }
            .setNeutralButton(R.string.go_to_folder) { _, _ ->
                val intent = Intent(this, MainActivity::class.java).apply {
                    putExtra("initialPath", file.parent)
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(intent)
                finish()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun formatFileSize(bytes: Long): String {
        return when {
            bytes >= 1_000_000 -> String.format("%.1f MB", bytes / 1_000_000.0)
            bytes >= 1_000 -> String.format("%.1f KB", bytes / 1_000.0)
            else -> "$bytes B"
        }
    }
}
