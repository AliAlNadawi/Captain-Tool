package io.captain.tools.ui.tools

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.MotionEvent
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
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivityPdfSignBinding
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.util.ZLog
import io.captain.tools.util.getFileNameFromUri
import io.captain.tools.util.showLoadingDialog
import java.io.File
import java.io.FileOutputStream

class PdfSignActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfSignBinding
    private lateinit var signaturePad: SignaturePadView
    private var selectedFileUri: Uri? = null
    private var totalPages = 0

    companion object {
        private const val TAG = "PdfSignActivity"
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
        binding = ActivityPdfSignBinding.inflate(layoutInflater)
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

        signaturePad = SignaturePadView(this)
        binding.signaturePadContainer.addView(signaturePad)

        binding.cardSelectFile.setOnClickListener {
            pickerLauncher.launch("application/pdf")
        }

        binding.btnClearSignature.setOnClickListener {
            signaturePad.clear()
        }

        binding.btnApplySignature.setOnClickListener {
            if (selectedFileUri == null) {
                Toast.makeText(this, R.string.open_pdf_title, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (signaturePad.isEmpty()) {
                Toast.makeText(this, R.string.draw_signature_hint, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            performSign()
        }
    }

    private fun analyzePdf(uri: Uri) {
        try {
            contentResolver.openInputStream(uri)?.use { inputStream ->
                PDDocument.load(inputStream).use { document ->
                    totalPages = document.numberOfPages
                    binding.tvPageInfo.text = getString(R.string.total_pages_fmt, totalPages)
                    binding.signatureOptionsContainer.visibility = View.VISIBLE
                }
            }
        } catch (e: Exception) {
            ZLog.e("$TAG: Analyze failed: ${e.message}", e)
            Toast.makeText(this, getString(R.string.analyze_failed, e.message), Toast.LENGTH_SHORT).show()
        }
    }

    private fun performSign() {
        val uri = selectedFileUri ?: return
        val signatureBitmap = signaturePad.getSignatureBitmap()
        val progress = showLoadingDialog(this, R.string.processing)

        TaskScheduler.submit(object : TaskScheduler.Task(getString(R.string.sign_pdf_pro), TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    contentResolver.openInputStream(uri)?.use { inputStream ->
                        PDDocument.load(inputStream, MemoryUsageSetting.setupTempFileOnly()).use { doc ->

                            val pdImage = LosslessFactory.createFromImage(doc, signatureBitmap)
                            signatureBitmap.recycle()

                            val imgWidth = 150f
                            val imgHeight = (pdImage.height * (imgWidth / pdImage.width))

                            val lastPageIndex = doc.numberOfPages - 1
                            val page = doc.getPage(lastPageIndex)
                            val mediaBox = page.mediaBox

                            val (x, y) = when (binding.chipGroupPosition.checkedChipId) {
                                R.id.chipBottomLeft -> Pair(40f, 40f)
                                R.id.chipCenter -> Pair((mediaBox.width - imgWidth) / 2f, (mediaBox.height - imgHeight) / 2f)
                                R.id.chipTopRight -> Pair(mediaBox.width - imgWidth - 40f, mediaBox.height - imgHeight - 40f)
                                else -> Pair(mediaBox.width - imgWidth - 40f, 40f) // Bottom Right (default)
                            }

                            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                                cs.drawImage(pdImage, x, y, imgWidth, imgHeight)
                            }

                            val baseDir = File(Environment.getExternalStorageDirectory(), "z/documents")
                            if (!baseDir.exists()) baseDir.mkdirs()
                            val originalName = getFileNameFromUri(uri)?.replace(".pdf", "", true) ?: "signed"
                            val finalFile = getUniqueOutputFile(baseDir, "${originalName}_signed", "pdf")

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
                    ZLog.e("$TAG: Sign failed: ${e.message}", e)
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(this@PdfSignActivity, getString(R.string.sign_failed, e.message), Toast.LENGTH_LONG).show()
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
            .setMessage(getString(R.string.signature_saved_success) + "\n\n${file.name}")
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

    class SignaturePadView(context: Context) : View(context) {
        private val path = Path()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 6f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        private var hasSignature = false

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawPath(path, paint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val x = event.x
            val y = event.y
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    path.moveTo(x, y)
                    hasSignature = true
                }
                MotionEvent.ACTION_MOVE -> path.lineTo(x, y)
            }
            invalidate()
            return true
        }

        fun clear() {
            path.reset()
            hasSignature = false
            invalidate()
        }

        fun isEmpty(): Boolean = !hasSignature

        fun getSignatureBitmap(): Bitmap {
            val w = width.coerceAtLeast(100)
            val h = height.coerceAtLeast(100)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            draw(canvas)
            return bitmap
        }
    }
}
