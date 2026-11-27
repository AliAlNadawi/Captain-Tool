package io.captain.tools.ui.tools

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivityPdfToJpgBinding
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.util.ZLog
import io.captain.tools.util.getFileNameFromUri
import io.captain.tools.util.showLoadingDialog
import java.io.File
import java.io.FileOutputStream

/**
 * Phase 5: Export PDF pages as JPG images.
 */
class PdfToJpgActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfToJpgBinding
    private var selectedUri: Uri? = null
    private var totalPages = 0

    companion object {
        private const val TAG = "PdfToJpgActivity"
    }

    private val pickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            selectedUri = it
            binding.tvSelectedFileName.text = getFileNameFromUri(it) ?: getString(R.string.open_pdf_title)
            analyzePdf(it)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityPdfToJpgBinding.inflate(layoutInflater)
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

        binding.btnExport.setOnClickListener {
            performExport()
        }
    }

    private fun analyzePdf(uri: Uri) {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            pfd = contentResolver.openFileDescriptor(uri, "r") ?: return
            renderer = PdfRenderer(pfd)
            totalPages = renderer.pageCount
            binding.tvPageInfo.text = getString(R.string.total_pages_fmt, totalPages)
            binding.exportOptionsContainer.visibility = View.VISIBLE
        } catch (e: Exception) {
            ZLog.e("$TAG: Analyze failed: ${e.message}", e)
            Toast.makeText(this, getString(R.string.analyze_failed, e.message), Toast.LENGTH_SHORT).show()
        } finally {
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
        }
    }

    private fun performExport() {
        val uri = selectedUri ?: return
        val progress = showLoadingDialog(this, R.string.processing)

        TaskScheduler.submit(object : TaskScheduler.Task(getString(R.string.pdf_to_jpg_pro), TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                var pfd: ParcelFileDescriptor? = null
                var renderer: PdfRenderer? = null
                try {
                    pfd = contentResolver.openFileDescriptor(uri, "r") ?: throw Exception("Cannot open file")
                    renderer = PdfRenderer(pfd)

                    val originalName = getFileNameFromUri(uri)?.replace(".pdf", "", true) ?: "exported"
                    val rootDir = File(Environment.getExternalStorageDirectory(), "z/exported_images")
                    if (!rootDir.exists()) rootDir.mkdirs()

                    val baseDir = getUniqueDirectory(rootDir, originalName)
                    if (!baseDir.exists()) baseDir.mkdirs()

                    val maxDimension = 2048.0f

                    for (i in 0 until renderer.pageCount) {
                        if (isCancelled()) break
                        val page = renderer.openPage(i)

                        // Safe downsampling to prevent OOM
                        val scale = (maxDimension / Math.max(page.width, page.height)).coerceAtMost(2.0f)
                        val targetWidth = (page.width * scale).toInt().coerceAtLeast(1)
                        val targetHeight = (page.height * scale).toInt().coerceAtLeast(1)

                        val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                        val imageFile = File(baseDir, "page_${i + 1}.jpg")
                        FileOutputStream(imageFile).use { fos ->
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
                        }

                        bitmap.recycle()
                        page.close()

                        TaskScheduler.runOnMain {
                            progress.setMessage(getString(R.string.exporting_page, i + 1, renderer.pageCount))
                        }
                    }

                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        showSuccessDialog(baseDir)
                    }
                } catch (e: Exception) {
                    ZLog.e("$TAG: Export failed: ${e.message}", e)
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(this@PdfToJpgActivity, getString(R.string.export_failed_msg, e.message), Toast.LENGTH_LONG).show()
                    }
                } finally {
                    try { renderer?.close() } catch (_: Exception) {}
                    try { pfd?.close() } catch (_: Exception) {}
                }
            }
        })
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

    private fun showSuccessDialog(dir: File) {
        AlertDialog.Builder(this)
            .setTitle(R.string.export_successful)
            .setMessage("${getString(R.string.pdf_to_jpg)}: ${dir.name}")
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
