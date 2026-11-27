package io.captain.tools.ui.tools

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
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
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivityPdfWatermarkBinding
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.util.ZLog
import io.captain.tools.util.getFileNameFromUri
import io.captain.tools.util.showLoadingDialog
import java.io.File
import java.io.FileOutputStream

class PdfWatermarkActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfWatermarkBinding
    private var selectedFileUri: Uri? = null
    private var totalPages = 0

    companion object {
        private const val TAG = "PdfWatermarkActivity"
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
        binding = ActivityPdfWatermarkBinding.inflate(layoutInflater)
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

        binding.btnApplyWatermark.setOnClickListener {
            if (selectedFileUri == null) {
                Toast.makeText(this, R.string.open_pdf_title, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val text = binding.etWatermarkText.text.toString().trim()
            if (text.isEmpty()) {
                Toast.makeText(this, "يرجى إدخال نص العلامة المائية", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            performWatermark(text)
        }
    }

    private fun analyzePdf(uri: Uri) {
        try {
            contentResolver.openInputStream(uri)?.use { inputStream ->
                PDDocument.load(inputStream).use { document ->
                    totalPages = document.numberOfPages
                    binding.tvPageInfo.text = getString(R.string.total_pages_fmt, totalPages)
                    binding.watermarkOptionsContainer.visibility = View.VISIBLE
                }
            }
        } catch (e: Exception) {
            ZLog.e("$TAG: Analyze failed: ${e.message}", e)
            Toast.makeText(this, getString(R.string.analyze_failed, e.message), Toast.LENGTH_SHORT).show()
        }
    }

    private fun getSelectedAngle(): Double {
        return when (binding.chipGroupAngle.checkedChipId) {
            R.id.chipAngle45 -> 45.0
            R.id.chipAngle0 -> 0.0
            R.id.chipAngle90 -> 90.0
            else -> 45.0
        }
    }

    private fun createArabicTextBitmap(text: String): Bitmap {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textSize = 60f
            style = Paint.Style.FILL
        }
        val bounds = Rect()
        paint.getTextBounds(text, 0, text.length, bounds)

        val width = (bounds.width() + 40).coerceAtLeast(100)
        val height = (bounds.height() + 40).coerceAtLeast(60)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawText(text, 20f, height - 20f, paint)
        return bitmap
    }

    private fun performWatermark(watermarkText: String) {
        val uri = selectedFileUri ?: return
        val alpha = binding.sliderAlpha.value
        val angleDeg = getSelectedAngle()
        val isNonAscii = watermarkText.any { it.code > 127 }
        val progress = showLoadingDialog(this, R.string.processing)

        TaskScheduler.submit(object : TaskScheduler.Task(getString(R.string.watermark_pdf), TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    contentResolver.openInputStream(uri)?.use { inputStream ->
                        PDDocument.load(inputStream).use { doc ->
                            val radians = Math.toRadians(angleDeg)

                            if (isNonAscii) {
                                // Draw non-ASCII / Arabic text natively via Canvas Bitmap
                                val textBitmap = createArabicTextBitmap(watermarkText)
                                val pdImage = LosslessFactory.createFromImage(doc, textBitmap)
                                textBitmap.recycle()

                                val imgWidth = pdImage.width.toFloat()
                                val imgHeight = pdImage.height.toFloat()

                                for (i in 0 until doc.numberOfPages) {
                                    if (isCancelled()) break
                                    val page = doc.getPage(i)
                                    val mediaBox = page.mediaBox
                                    val centerX = mediaBox.width / 2f
                                    val centerY = mediaBox.height / 2f

                                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                                        val graphicsState = PDExtendedGraphicsState().apply {
                                            nonStrokingAlphaConstant = alpha
                                        }
                                        cs.setGraphicsStateParameters(graphicsState)

                                        val matrix = Matrix.getRotateInstance(radians, centerX, centerY)
                                        cs.transform(matrix)
                                        cs.drawImage(pdImage, -imgWidth / 2f, -imgHeight / 2f, imgWidth, imgHeight)
                                    }
                                }
                            } else {
                                // Standard ASCII text via Helvetica
                                val font = PDType1Font.HELVETICA_BOLD
                                val fontSize = 48f
                                val stringWidth = font.getStringWidth(watermarkText) / 1000 * fontSize

                                for (i in 0 until doc.numberOfPages) {
                                    if (isCancelled()) break
                                    val page = doc.getPage(i)
                                    val mediaBox = page.mediaBox
                                    val centerX = mediaBox.width / 2f
                                    val centerY = mediaBox.height / 2f

                                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                                        val graphicsState = PDExtendedGraphicsState().apply {
                                            nonStrokingAlphaConstant = alpha
                                        }
                                        cs.setGraphicsStateParameters(graphicsState)

                                        cs.setNonStrokingColor(128, 128, 128)
                                        cs.beginText()
                                        cs.setFont(font, fontSize)

                                        val matrix = Matrix.getRotateInstance(radians, centerX, centerY)
                                        cs.setTextMatrix(matrix)
                                        cs.newLineAtOffset(-stringWidth / 2f, 0f)
                                        cs.showText(watermarkText)
                                        cs.endText()
                                    }
                                }
                            }

                            val baseDir = File(Environment.getExternalStorageDirectory(), "z/documents")
                            if (!baseDir.exists()) baseDir.mkdirs()
                            val originalName = getFileNameFromUri(uri)?.replace(".pdf", "", true) ?: "watermarked"
                            val finalFile = getUniqueOutputFile(baseDir, "${originalName}_watermark", "pdf")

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
                    ZLog.e("$TAG: Watermark failed: ${e.message}", e)
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(this@PdfWatermarkActivity, "فشل إضافة العلامة المائية: ${e.message}", Toast.LENGTH_LONG).show()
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
            .setMessage("${getString(R.string.watermark_pdf)}: ${file.name}")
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
