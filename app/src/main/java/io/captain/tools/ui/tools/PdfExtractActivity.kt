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
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivityPdfExtractBinding
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.util.MediaSyncManager
import io.captain.tools.util.ZLog
import io.captain.tools.util.getFileNameFromUri
import io.captain.tools.util.showLoadingDialog
import java.io.File
import java.io.FileOutputStream

class PdfExtractActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfExtractBinding
    private var selectedFileUri: Uri? = null
    private var totalPages = 0

    companion object {
        private const val TAG = "PdfExtractActivity"
    }

    private val pickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            selectedFileUri = it
            val fileName = getFileNameFromUri(it) ?: getString(R.string.open_pdf_title)
            binding.tvSelectedFileName.text = fileName
            analyzePdf(it)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityPdfExtractBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.appBarLayout) { view, insets ->
            val statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            view.updatePadding(top = statusBars.top)
            insets
        }

        setupUI()

        val uri = intent.data ?: intent.getParcelableExtra<Uri>("uri")
        if (uri != null) {
            selectedFileUri = uri
            val fileName = getFileNameFromUri(uri) ?: getString(R.string.open_pdf_title)
            binding.tvSelectedFileName.text = fileName
            analyzePdf(uri)
        }
    }

    private fun setupUI() {
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.cardSelectFile.setOnClickListener {
            pickerLauncher.launch("application/pdf")
        }

        binding.chipGroupExtractMode.setOnCheckedStateChangeListener { _, checkedIds ->
            val isImages = checkedIds.contains(R.id.chipExtractImages)
            binding.btnExtract.setText(if (isImages) R.string.extract_images_pdf else R.string.extract_text_pdf)
        }

        binding.btnExtract.setOnClickListener {
            if (selectedFileUri == null) {
                Toast.makeText(this, R.string.open_pdf_title, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (binding.chipExtractImages.isChecked) {
                performExtractImages()
            } else {
                performExtractText()
            }
        }
    }

    private fun analyzePdf(uri: Uri) {
        try {
            contentResolver.openInputStream(uri)?.use { inputStream ->
                PDDocument.load(inputStream).use { document ->
                    totalPages = document.numberOfPages
                    binding.tvPageInfo.text = getString(R.string.total_pages_fmt, totalPages)
                    binding.extractOptionsContainer.visibility = View.VISIBLE
                }
            }
        } catch (e: Exception) {
            ZLog.e("$TAG: analyzePdf failed", e)
            Toast.makeText(this, getString(R.string.analyze_failed, e.message), Toast.LENGTH_SHORT).show()
        }
    }

    private fun performExtractImages() {
        val uri = selectedFileUri ?: return
        val progress = showLoadingDialog(this, R.string.processing)

        TaskScheduler.submit(object : TaskScheduler.Task("Extract PDF Images", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    contentResolver.openInputStream(uri)?.use { inputStream ->
                        PDDocument.load(inputStream).use { doc ->
                            val originalName = getFileNameFromUri(uri)?.replace(".pdf", "", true) ?: "extracted"
                            val rootDir = File(Environment.getExternalStorageDirectory(), "z/exported_images")
                            if (!rootDir.exists()) rootDir.mkdirs()

                            val targetDir = getUniqueDirectory(rootDir, "${originalName}_images")
                            if (!targetDir.exists()) targetDir.mkdirs()

                            var extractedCount = 0

                            for (pageIndex in 0 until doc.numberOfPages) {
                                if (isCancelled()) break
                                val page = doc.getPage(pageIndex)
                                val resources = page.resources ?: continue

                                for (xObjectName in resources.xObjectNames) {
                                    if (isCancelled()) break
                                    try {
                                        val xObject = resources.getXObject(xObjectName)
                                        if (xObject is PDImageXObject) {
                                            var bmp: Bitmap? = null
                                            try {
                                                bmp = xObject.image
                                                if (bmp != null) {
                                                    extractedCount++
                                                    val imgFile = File(targetDir, String.format("img_page_%03d_%d.jpg", pageIndex + 1, extractedCount))
                                                    FileOutputStream(imgFile).use { fos ->
                                                        bmp.compress(Bitmap.CompressFormat.JPEG, 95, fos)
                                                    }
                                                    MediaSyncManager.scanFile(this@PdfExtractActivity, imgFile.absolutePath)
                                                }
                                            } catch (oom: OutOfMemoryError) {
                                                ZLog.w("$TAG: OOM extracting image on page $pageIndex")
                                                System.gc()
                                            } finally {
                                                try { bmp?.recycle() } catch (_: Exception) {}
                                            }
                                        }
                                    } catch (imgErr: Exception) {
                                        ZLog.w("$TAG: Skipped image on page $pageIndex: ${imgErr.message}")
                                    }
                                }

                                TaskScheduler.runOnMain {
                                    progress.setMessage(getString(R.string.extracting_page_progress, pageIndex + 1, doc.numberOfPages))
                                }
                            }

                            TaskScheduler.runOnMain {
                                progress.dismiss()
                                if (extractedCount == 0) {
                                    Toast.makeText(this@PdfExtractActivity, R.string.no_images_found_in_pdf, Toast.LENGTH_LONG).show()
                                } else {
                                    showImagesSuccessDialog(targetDir, extractedCount)
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    ZLog.e("$TAG: extractImages failed", e)
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(this@PdfExtractActivity, getString(R.string.error_prefix, e.message), Toast.LENGTH_LONG).show()
                    }
                }
            }
        })
    }

    private fun performExtractText() {
        val uri = selectedFileUri ?: return
        val progress = showLoadingDialog(this, R.string.processing)

        TaskScheduler.submit(object : TaskScheduler.Task("Extract PDF Text", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    contentResolver.openInputStream(uri)?.use { inputStream ->
                        PDDocument.load(inputStream).use { doc ->
                            val stripper = PDFTextStripper()
                            val fullText = stripper.getText(doc)

                            val baseDir = File(Environment.getExternalStorageDirectory(), "z/documents")
                            if (!baseDir.exists()) baseDir.mkdirs()
                            val originalName = getFileNameFromUri(uri)?.replace(".pdf", "", true) ?: "text"
                            val targetFile = getUniqueOutputFile(baseDir, "${originalName}_extracted_text", "txt")

                            targetFile.writeText(fullText, Charsets.UTF_8)
                            MediaSyncManager.scanFile(this@PdfExtractActivity, targetFile.absolutePath)

                            TaskScheduler.runOnMain {
                                progress.dismiss()
                                showTextSuccessDialog(targetFile)
                            }
                        }
                    }
                } catch (e: Exception) {
                    ZLog.e("$TAG: extractText failed", e)
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(this@PdfExtractActivity, getString(R.string.error_prefix, e.message), Toast.LENGTH_LONG).show()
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

    private fun getUniqueDirectory(parentDir: File, baseName: String): File {
        var dir = File(parentDir, baseName)
        var count = 1
        while (dir.exists()) {
            dir = File(parentDir, "${baseName}_$count")
            count++
        }
        return dir
    }

    private fun showImagesSuccessDialog(dir: File, count: Int) {
        AlertDialog.Builder(this)
            .setTitle(R.string.operation_successful)
            .setMessage("${getString(R.string.images_extracted_success, count)}\n${dir.name}")
            .setPositiveButton(R.string.go_to_folder) { _, _ ->
                val intent = Intent(this@PdfExtractActivity, MainActivity::class.java).apply {
                    putExtra("initialPath", dir.absolutePath)
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(intent)
                finish()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun showTextSuccessDialog(file: File) {
        AlertDialog.Builder(this)
            .setTitle(R.string.operation_successful)
            .setMessage(getString(R.string.text_extracted_success, file.name))
            .setPositiveButton(R.string.open) { _, _ ->
                val intent = Intent(this@PdfExtractActivity, io.captain.tools.ui.dex.DexEliteEditorActivity::class.java).apply {
                    putExtra("file_path", file.absolutePath)
                }
                startActivity(intent)
                finish()
            }
            .setNeutralButton(R.string.go_to_folder) { _, _ ->
                val intent = Intent(this@PdfExtractActivity, MainActivity::class.java).apply {
                    putExtra("initialPath", file.parent)
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(intent)
                finish()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }
}
