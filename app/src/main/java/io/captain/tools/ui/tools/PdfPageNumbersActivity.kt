package io.captain.tools.ui.tools

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivityPdfPageNumbersBinding
import io.captain.tools.util.ZLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

class PdfPageNumbersActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfPageNumbersBinding
    private var selectedPdfUri: Uri? = null
    private var inputPdfFile: File? = null

    private val selectPdfLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                selectedPdfUri = uri
                prepareSelectedPdf(uri)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityPdfPageNumbersBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        PDFBoxResourceLoader.init(applicationContext)

        setupToolbar()
        setupSpinners()
        setupListeners()
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupSpinners() {
        // Format Text
        val formats = arrayOf("أدخل رقم الصفحة فقط", "صفحة {n}", "صفحة {n} من {total}")
        binding.spinnerFormatText.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, formats)

        // Font Family
        val fonts = arrayOf("Arial Unicode MS", "Adobe Arabic", "Montserrat", "Poppins")
        binding.spinnerFontFamily.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, fonts)

        // Font Style
        val styles = arrayOf("Regular", "Bold", "Italic")
        binding.spinnerFontStyle.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, styles)

        // Vertical Pos
        val vPos = arrayOf("الأسفل", "الأعلى")
        binding.spinnerVerticalPos.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, vPos)

        // Horizontal Pos
        val hPos = arrayOf("المنتصف", "اليمين", "اليسار")
        binding.spinnerHorizontalPos.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, hPos)
    }

    private fun setupListeners() {
        binding.btnSelectPdf.setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/pdf"
            }
            selectPdfLauncher.launch(intent)
        }

        binding.btnAddPageNumbers.setOnClickListener {
            addPageNumbersToPdf()
        }
    }

    private fun prepareSelectedPdf(uri: Uri) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val tempFile = File(cacheDir, "page_num_input_${System.currentTimeMillis()}.pdf")
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        input.copyTo(output)
                    }
                }
                inputPdfFile = tempFile

                TaskScheduler.runOnMain {
                    binding.tvSelectedFileName.text = tempFile.name
                    Toast.makeText(this@PdfPageNumbersActivity, "تم اختيار المستند بنجاح", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                ZLog.e("PdfPageNumbersActivity: Failed to open PDF", e)
            }
        }
    }

    private fun addPageNumbersToPdf() {
        val srcFile = inputPdfFile
        if (srcFile == null) {
            Toast.makeText(this, "يرجى اختيار ملف PDF أولاً", Toast.LENGTH_SHORT).show()
            return
        }

        val fontSize = binding.etFontSize.text.toString().toFloatOrNull() ?: 14f
        val vOffset = binding.etVerticalOffset.text.toString().toFloatOrNull() ?: 0f
        val hOffset = binding.etHorizontalOffset.text.toString().toFloatOrNull() ?: 0f
        val startNumber = binding.etFirstNumber.text.toString().toIntOrNull() ?: 1
        val fromPage = (binding.etFromPage.text.toString().toIntOrNull() ?: 1) - 1
        val toPageInput = binding.etToPage.text.toString().toIntOrNull() ?: 1000
        val skipCover = binding.switchCoverPage.isChecked
        val formatIndex = binding.spinnerFormatText.selectedItemPosition
        val isTop = binding.spinnerVerticalPos.selectedItemPosition == 1
        val hPosIndex = binding.spinnerHorizontalPos.selectedItemPosition // 0 = Center, 1 = Right, 2 = Left

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val outputDir = File(getExternalFilesDir(null), "documents")
                if (!outputDir.exists()) outputDir.mkdirs()
                val outputFile = File(outputDir, "file_numbered_${System.currentTimeMillis()}.pdf")

                val doc = PDDocument.load(srcFile, MemoryUsageSetting.setupTempFileOnly())
                val totalPages = doc.numberOfPages
                val font = PDType1Font.HELVETICA_BOLD

                val endPage = toPageInput.coerceAtMost(totalPages) - 1
                var pageNumCounter = startNumber

                for (i in 0 until totalPages) {
                    if (skipCover && i == 0) continue
                    if (i !in fromPage..endPage) continue

                    val page = doc.getPage(i)
                    val mediaBox = page.mediaBox

                    val textStr = when (formatIndex) {
                        1 -> "$pageNumCounter"
                        2 -> "$pageNumCounter / $totalPages"
                        else -> "$pageNumCounter"
                    }

                    val textWidth = font.getStringWidth(textStr) / 1000f * fontSize
                    val xPos = when (hPosIndex) {
                        1 -> mediaBox.width - textWidth - 36f + hOffset // Right
                        2 -> 36f + hOffset                              // Left
                        else -> (mediaBox.width - textWidth) / 2f + hOffset // Center
                    }

                    val yPos = if (isTop) {
                        mediaBox.height - 36f - vOffset
                    } else {
                        36f + vOffset
                    }

                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.beginText()
                        cs.setFont(font, fontSize)
                        cs.setNonStrokingColor(0, 0, 0)
                        cs.newLineAtOffset(xPos, yPos)
                        cs.showText(textStr)
                        cs.endText()
                    }

                    pageNumCounter++
                }

                doc.save(outputFile)
                doc.close()

                TaskScheduler.runOnMain {
                    Toast.makeText(this@PdfPageNumbersActivity, "تم إضافة أرقام الصفحات بنجاح: ${outputFile.name}", Toast.LENGTH_LONG).show()
                    finish()
                }
            } catch (e: Exception) {
                ZLog.e("PdfPageNumbersActivity: Failed to add page numbers", e)
                TaskScheduler.runOnMain {
                    Toast.makeText(this@PdfPageNumbersActivity, "فشل إضافة أرقام الصفحات: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
