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
import io.captain.tools.databinding.ActivityPdfRotateBinding
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.util.ZLog
import io.captain.tools.util.getFileNameFromUri
import io.captain.tools.util.showLoadingDialog
import java.io.File
import java.io.FileOutputStream

class PdfRotateActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfRotateBinding
    private var selectedFileUri: Uri? = null
    private var totalPages = 0

    companion object {
        private const val TAG = "PdfRotateActivity"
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
        binding = ActivityPdfRotateBinding.inflate(layoutInflater)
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

        binding.btnRotate.setOnClickListener {
            if (selectedFileUri == null) {
                Toast.makeText(this, R.string.open_pdf_title, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            performRotate()
        }
    }

    private fun analyzePdf(uri: Uri) {
        try {
            contentResolver.openInputStream(uri)?.use { inputStream ->
                PDDocument.load(inputStream).use { document ->
                    totalPages = document.numberOfPages
                    binding.tvPageInfo.text = getString(R.string.total_pages_fmt, totalPages)
                    binding.rotateOptionsContainer.visibility = View.VISIBLE
                }
            }
        } catch (e: Exception) {
            ZLog.e("$TAG: Analyze failed: ${e.message}", e)
            Toast.makeText(this, getString(R.string.analyze_failed, e.message), Toast.LENGTH_SHORT).show()
        }
    }

    private fun getSelectedRotation(): Int {
        return when (binding.chipGroupRotation.checkedChipId) {
            R.id.chip90 -> 90
            R.id.chip180 -> 180
            R.id.chip270 -> 270
            else -> 90
        }
    }

    private fun performRotate() {
        val uri = selectedFileUri ?: return
        val degrees = getSelectedRotation()
        val progress = showLoadingDialog(this, R.string.processing)

        TaskScheduler.submit(object : TaskScheduler.Task(getString(R.string.rotate_pdf), TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    contentResolver.openInputStream(uri)?.use { inputStream ->
                        PDDocument.load(inputStream).use { doc ->

                            for (i in 0 until doc.numberOfPages) {
                                if (isCancelled()) break
                                val page = doc.getPage(i)
                                page.rotation = (page.rotation + degrees) % 360
                            }

                            val baseDir = File(Environment.getExternalStorageDirectory(), "z/documents")
                            if (!baseDir.exists()) baseDir.mkdirs()
                            val originalName = getFileNameFromUri(uri)?.replace(".pdf", "", true) ?: "rotated"
                            val finalFile = getUniqueOutputFile(baseDir, "${originalName}_rotated_${degrees}", "pdf")

                            FileOutputStream(finalFile).use { fos ->
                                doc.save(fos)
                            }

                            TaskScheduler.runOnMain {
                                progress.dismiss()
                                showSuccessDialog(finalFile)
                            }
                        }
                    }
                } catch (e: Exception) {
                    ZLog.e("$TAG: Rotate failed: ${e.message}", e)
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(this@PdfRotateActivity, "فشل التدوير: ${e.message}", Toast.LENGTH_LONG).show()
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

    private fun showSuccessDialog(file: File) {
        AlertDialog.Builder(this)
            .setTitle(R.string.operation_successful)
            .setMessage("${getString(R.string.rotate_pdf)}: ${file.name}")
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
}
