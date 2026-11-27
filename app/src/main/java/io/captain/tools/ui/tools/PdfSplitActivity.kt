package io.captain.tools.ui.tools

import android.content.Intent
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
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivityPdfSplitBinding
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.util.MediaSyncManager
import io.captain.tools.util.ZLog
import io.captain.tools.util.getFileNameFromUri
import io.captain.tools.util.showLoadingDialog
import java.io.File
import java.io.FileOutputStream

class PdfSplitActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfSplitBinding
    private var selectedFileUri: Uri? = null
    private var totalPages = 0

    companion object {
        private const val TAG = "PdfSplitActivity"

        /**
         * Pure function to parse multi-range strings like "1-3, 5, 8-10" or Arabic "1-3، 5، 8-10".
         * Returns 1-based unique page numbers in ascending order.
         */
        fun parsePageRanges(rangeStr: String, totalPages: Int): List<Int> {
            val result = linkedSetOf<Int>()
            val tokens = rangeStr.split(",", "،", ";")
            for (rawToken in tokens) {
                val token = rawToken.trim()
                if (token.isEmpty()) continue
                if (token.contains("-")) {
                    val dashParts = token.split("-")
                    if (dashParts.size == 2) {
                        val start = dashParts[0].trim().toIntOrNull() ?: continue
                        val end = dashParts[1].trim().toIntOrNull() ?: continue
                        val min = Math.min(start, end)
                        val max = Math.max(start, end)
                        for (p in min..max) {
                            if (p in 1..totalPages) {
                                result.add(p)
                            }
                        }
                    }
                } else {
                    val p = token.toIntOrNull()
                    if (p != null && p in 1..totalPages) {
                        result.add(p)
                    }
                }
            }
            return result.toList()
        }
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
        binding = ActivityPdfSplitBinding.inflate(layoutInflater)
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

        binding.chipGroupMode.setOnCheckedStateChangeListener { _, checkedIds ->
            val isCustom = checkedIds.contains(R.id.chipCustomRange)
            binding.layoutRange.visibility = if (isCustom) View.VISIBLE else View.GONE
        }

        binding.btnSplit.setOnClickListener {
            if (binding.chipExtractAll.isChecked) {
                performSplitAll()
            } else {
                val range = binding.etRange.text.toString().trim()
                if (range.isEmpty()) {
                    Toast.makeText(this, R.string.enter_page_range, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                performSplitRange(range)
            }
        }
    }

    private fun analyzePdf(uri: Uri) {
        try {
            contentResolver.openInputStream(uri)?.use { inputStream ->
                PDDocument.load(inputStream).use { document ->
                    totalPages = document.numberOfPages
                    binding.tvPageInfo.text = getString(R.string.total_pages_fmt, totalPages)
                    binding.splitOptionsContainer.visibility = View.VISIBLE
                }
            }
        } catch (e: Exception) {
            ZLog.e("$TAG: analyzePdf failed", e)
            Toast.makeText(this, getString(R.string.analyze_failed, e.message), Toast.LENGTH_SHORT).show()
        }
    }

    private fun performSplitRange(rangeStr: String) {
        val uri = selectedFileUri ?: return
        val pagesToExtract = parsePageRanges(rangeStr, totalPages)

        if (pagesToExtract.isEmpty()) {
            Toast.makeText(this, getString(R.string.invalid_range_format), Toast.LENGTH_SHORT).show()
            return
        }

        val progress = showLoadingDialog(this, R.string.processing)

        TaskScheduler.submit(object : TaskScheduler.Task(getString(R.string.split_pdf_pro), TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    contentResolver.openInputStream(uri)?.use { inputStream ->
                        PDDocument.load(inputStream).use { originalDoc ->
                            PDDocument().use { newDoc ->
                                for (pageNum in pagesToExtract) {
                                    if (isCancelled()) break
                                    newDoc.importPage(originalDoc.getPage(pageNum - 1))
                                }

                                val baseDir = File(Environment.getExternalStorageDirectory(), "z/documents")
                                if (!baseDir.exists()) baseDir.mkdirs()
                                val originalName = getFileNameFromUri(uri)?.replace(".pdf", "", true) ?: "split"
                                val finalFile = getUniqueOutputFile(baseDir, "${originalName}_split", "pdf")

                                FileOutputStream(finalFile).use { fos ->
                                    newDoc.save(fos)
                                }

                                MediaSyncManager.scanFile(this@PdfSplitActivity, finalFile.absolutePath)

                                TaskScheduler.runOnMain {
                                    progress.dismiss()
                                    showSuccessDialog(finalFile)
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    ZLog.e("$TAG: performSplitRange failed", e)
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(this@PdfSplitActivity, getString(R.string.split_failed, e.message), Toast.LENGTH_LONG).show()
                    }
                }
            }
        })
    }

    private fun performSplitAll() {
        val uri = selectedFileUri ?: return
        val progress = showLoadingDialog(this, R.string.processing)

        TaskScheduler.submit(object : TaskScheduler.Task("Extract All Pages", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    contentResolver.openInputStream(uri)?.use { inputStream ->
                        PDDocument.load(inputStream).use { originalDoc ->
                            val originalName = getFileNameFromUri(uri)?.replace(".pdf", "", true) ?: "pages"
                            val rootDir = File(Environment.getExternalStorageDirectory(), "z/documents")
                            if (!rootDir.exists()) rootDir.mkdirs()

                            val targetDir = getUniqueDirectory(rootDir, "${originalName}_pages")
                            if (!targetDir.exists()) targetDir.mkdirs()

                            val total = originalDoc.numberOfPages
                            for (i in 0 until total) {
                                if (isCancelled()) break
                                PDDocument().use { singlePageDoc ->
                                    singlePageDoc.importPage(originalDoc.getPage(i))
                                    val pageFile = File(targetDir, String.format("page_%03d.pdf", i + 1))
                                    FileOutputStream(pageFile).use { fos ->
                                        singlePageDoc.save(fos)
                                    }
                                    MediaSyncManager.scanFile(this@PdfSplitActivity, pageFile.absolutePath)
                                }

                                TaskScheduler.runOnMain {
                                    progress.setMessage(getString(R.string.extracting_page_progress, i + 1, total))
                                }
                            }

                            TaskScheduler.runOnMain {
                                progress.dismiss()
                                showDirectorySuccessDialog(targetDir, total)
                            }
                        }
                    }
                } catch (e: Exception) {
                    ZLog.e("$TAG: performSplitAll failed", e)
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(this@PdfSplitActivity, getString(R.string.split_failed, e.message), Toast.LENGTH_LONG).show()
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

    private fun showSuccessDialog(file: File) {
        AlertDialog.Builder(this)
            .setTitle(R.string.split_successful)
            .setMessage("${getString(R.string.split_pdf)}: ${file.name}")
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

    private fun showDirectorySuccessDialog(dir: File, count: Int) {
        AlertDialog.Builder(this)
            .setTitle(R.string.split_successful)
            .setMessage("${getString(R.string.pages_extracted_count, count)}\n${dir.name}")
            .setPositiveButton(R.string.go_to_folder) { _, _ ->
                val intent = Intent(this, MainActivity::class.java).apply {
                    putExtra("initialPath", dir.absolutePath)
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(intent)
                finish()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }
}
