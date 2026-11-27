package io.captain.tools.ui.tools

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Layout
import android.view.View
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import io.captain.tools.R
import io.captain.tools.core.PdfCreatorEngine
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivityPdfCreatorBinding
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.util.OnTextEnteredListener
import io.captain.tools.util.showEditTextDialog
import io.captain.tools.util.showLoadingDialog
import java.io.File

class PdfCreatorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfCreatorBinding
    private var fontSizeValue = 14f
    private var isPortrait = true
    private var currentTemplate = PdfCreatorEngine.PdfTemplate("Default")
    private var currentAlignment = Layout.Alignment.ALIGN_NORMAL
    private var headerLogoBitmap: Bitmap? = null

    private val logoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            try {
                contentResolver.openInputStream(it)?.use { stream ->
                    headerLogoBitmap = BitmapFactory.decodeStream(stream)
                    currentTemplate = currentTemplate.copy(headerLogo = headerLogoBitmap)
                    Toast.makeText(this, R.string.logo_selected, Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this, R.string.logo_load_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val explorerLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val path = result.data?.getStringExtra("selectedPath")
            path?.let {
                try {
                    val file = File(it)
                    val newText = file.readText()
                    
                    if (binding.etContent.text.isNullOrBlank()) {
                        binding.etContent.setText(newText)
                    } else {
                        showImportOptionDialog(newText)
                    }
                } catch (e: Exception) {
                    Toast.makeText(this, getString(R.string.import_failed_msg, e.message), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showImportOptionDialog(newText: String) {
        val options = arrayOf(getString(R.string.replace), getString(R.string.add))
        AlertDialog.Builder(this)
            .setTitle(R.string.import_text)
            .setItems(options) { _, which ->
                if (which == 0) {
                    binding.etContent.setText(newText)
                } else {
                    binding.etContent.append("\n$newText")
                }
            }
            .show()
    }

    private val saveAsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val selectedPath = result.data?.getStringExtra("selectedPath")
            if (selectedPath != null) {
                val content = binding.etContent.text
                showEditTextDialog(this, R.string.save_as_pdf, R.string.file_name_hint, "document.pdf", object : OnTextEnteredListener {
                    override fun onTextEntered(text: String) {
                        generatePdf(content ?: "", text, selectedPath)
                    }
                })
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityPdfCreatorBinding.inflate(layoutInflater)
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

        binding.btnImport.setOnClickListener {
            val intent = Intent(this, io.captain.tools.ui.common.ExplorerActivity::class.java).apply {
                putExtra(io.captain.tools.ui.common.ExplorerActivity.EXTRA_MODE, io.captain.tools.ui.common.ExplorerActivity.MODE_PICK_FILE)
                putExtra(io.captain.tools.ui.common.ExplorerActivity.EXTRA_FILTER, ".txt")
            }
            explorerLauncher.launch(intent)
        }

        binding.btnImport.setOnLongClickListener {
            showTemplateSelectionDialog()
            true
        }

        binding.btnOrientation.setOnClickListener {
            isPortrait = !isPortrait
            binding.btnOrientation.text = if (isPortrait) getString(R.string.portrait) else getString(R.string.landscape)
        }

        binding.btnBold.setOnClickListener { toggleStyle(Typeface.BOLD) }
        binding.btnItalic.setOnClickListener { toggleStyle(Typeface.ITALIC) }
        binding.btnUnderline.setOnClickListener { toggleUnderline() }
        binding.btnColor.setOnClickListener { showColorPickerDialog() }
        binding.btnAlignment.setOnClickListener { showAlignmentDialog() }
        binding.btnPageSetup.setOnClickListener { showPageSetupDialog() }
        binding.btnPreview.setOnClickListener { generatePreview() }

        binding.btnFontIncrease.setOnClickListener {
            if (fontSizeValue < 32) {
                fontSizeValue += 2
                updateFontSizeUI()
            }
        }

        binding.btnFontDecrease.setOnClickListener {
            if (fontSizeValue > 8) {
                fontSizeValue -= 2
                updateFontSizeUI()
            }
        }
        
        binding.btnPreview.setOnClickListener { generatePreview() }

        binding.btnSave.setOnClickListener {
            val content = binding.etContent.text
            if (content.isNullOrBlank()) {
                Toast.makeText(this, R.string.content_empty, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val intent = Intent(this, io.captain.tools.ui.common.ExplorerActivity::class.java).apply {
                putExtra(io.captain.tools.ui.common.ExplorerActivity.EXTRA_MODE, io.captain.tools.ui.common.ExplorerActivity.MODE_PICK_DIRECTORY)
            }
            saveAsLauncher.launch(intent)
        }
    }

    private fun toggleStyle(style: Int) {
        val start = binding.etContent.selectionStart
        val end = binding.etContent.selectionEnd
        if (start != end) {
            val spannable = binding.etContent.text
            val spans = spannable.getSpans(start, end, StyleSpan::class.java)
            var exists = false
            for (span in spans) {
                if (span.style == style) {
                    spannable.removeSpan(span)
                    exists = true
                }
            }
            if (!exists) {
                spannable.setSpan(StyleSpan(style), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        } else {
            Toast.makeText(this, R.string.select_text_format, Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleUnderline() {
        val start = binding.etContent.selectionStart
        val end = binding.etContent.selectionEnd
        if (start != end) {
            val spannable = binding.etContent.text
            val spans = spannable.getSpans(start, end, UnderlineSpan::class.java)
            if (spans.isNotEmpty()) {
                for (span in spans) spannable.removeSpan(span)
            } else {
                spannable.setSpan(UnderlineSpan(), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        } else {
            Toast.makeText(this, R.string.select_text_format, Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyColor(color: Int) {
        val start = binding.etContent.selectionStart
        val end = binding.etContent.selectionEnd
        if (start != end) {
            val spannable = binding.etContent.text
            val spans = spannable.getSpans(start, end, ForegroundColorSpan::class.java)
            for (span in spans) spannable.removeSpan(span)
            spannable.setSpan(ForegroundColorSpan(color), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun showTemplateSelectionDialog() {
        val templates = arrayOf(
            "فاتورة مبيعات (Invoice)",
            "خطاب ورسالة رسمية (Official Letter)",
            "منظم مهام شهري (Monthly Planner)",
            "منظم مهام أسبوعي (Weekly Planner)"
        )
        AlertDialog.Builder(this)
            .setTitle("اختر القالب الجاهز")
            .setItems(templates) { _, which ->
                val templateText = when (which) {
                    0 -> """
                        ========================================
                                    فاتورة مبيعات (INVOICE)
                        ========================================
                        رقم الفاتورة: #INV-${(1000..9999).random()}
                        التاريخ: ${java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())}
                        
                        بيانات العميل:
                        الاسم: ....................................
                        الهاتف: ...................................
                        
                        تفاصيل البنود والمنتجات:
                        1. البند الأول - العدد: 1 - السعر: $0.00
                        2. البند الثاني - العدد: 1 - السعر: $0.00
                        ----------------------------------------
                        الإجمالي الكلي: $0.00
                        ========================================
                        التوقيع والاعتماد: .......................
                    """.trimIndent()

                    1 -> """
                        التاريخ: ${java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())}
                        إلى السيد/المحترم: ..............................
                        الموضوع: خطاب رسمي محترم
                        
                        تحية طيبة وبعد،،،
                        
                        نود إحاطتكم علماً بـ ..........................................................................
                        ...............................................................................................
                        
                        وتفضلوا بقبول فائق الاحترام والتقدير،،،
                        
                        المرسل: ...................................
                        التوقيع: ..................................
                    """.trimIndent()

                    2 -> """
                        ========================================
                                جدول منظم المهام الشهري (MONTHLY PLANNER)
                        ========================================
                        الشهر: .....................  السنة: ........
                        
                        الأهداف الرئيسية للشهر:
                        1. ....................................................
                        2. ....................................................
                        
                        ملاحظات هامة ومتابعة:
                        - .....................................................
                    """.trimIndent()

                    else -> """
                        ========================================
                                جدول التنظيم الأسبوعي (WEEKLY PLANNER)
                        ========================================
                        الأسبوع: ....................................
                        
                        الأولويات الرئيسية:
                        [ ] الأولوية الأولى
                        [ ] الأولوية الثانية
                        
                        جدول الأيام:
                        الأحد: .............................................
                        الإثنين: ...........................................
                        الثلاثاء: ...........................................
                        الأربعاء: ..........................................
                        الخميس: ............................................
                    """.trimIndent()
                }
                binding.etContent.setText(templateText)
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun showColorPickerDialog() {
        val colors = arrayOf(getString(R.string.black), getString(R.string.red), getString(R.string.blue), getString(R.string.green), getString(R.string.orange))
        val colorValues = intArrayOf(Color.BLACK, Color.RED, Color.BLUE, Color.GREEN, Color.parseColor("#FF9800"))
        
        AlertDialog.Builder(this)
            .setTitle(R.string.type_color_rgb)
            .setItems(colors) { _, which ->
                applyColor(colorValues[which])
            }
            .show()
    }

    private fun showAlignmentDialog() {
        val options = arrayOf("Left / Start", "Center", "Right / End")
        AlertDialog.Builder(this)
            .setTitle(R.string.alignment)
            .setItems(options) { _, which ->
                currentAlignment = when (which) {
                    1 -> Layout.Alignment.ALIGN_CENTER
                    2 -> Layout.Alignment.ALIGN_OPPOSITE
                    else -> Layout.Alignment.ALIGN_NORMAL
                }
                binding.etContent.textAlignment = when (which) {
                    1 -> android.view.View.TEXT_ALIGNMENT_CENTER
                    2 -> android.view.View.TEXT_ALIGNMENT_VIEW_END
                    else -> android.view.View.TEXT_ALIGNMENT_VIEW_START
                }
                
                // Force immediate visual update in editor
                val gravity = when (which) {
                    1 -> android.view.Gravity.CENTER_HORIZONTAL
                    2 -> android.view.Gravity.END
                    else -> android.view.Gravity.START
                }
                binding.etContent.gravity = gravity or android.view.Gravity.TOP
                
                // Refresh text to apply layout changes
                val text = binding.etContent.text
                binding.etContent.setText(text)
                binding.etContent.setSelection(text?.length ?: 0)

                Toast.makeText(this, R.string.alignment_updated, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showPageSetupDialog() {
        val dialogView = View.inflate(this, R.layout.dialog_page_setup, null)
        val rgPaperSize = dialogView.findViewById<android.widget.RadioGroup>(R.id.rgPaperSize)
        val rgMargins = dialogView.findViewById<android.widget.RadioGroup>(R.id.rgMargins)
        val btnSelectLogo = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnSelectLogo)
        val ivLogoPreview = dialogView.findViewById<android.widget.ImageView>(R.id.ivLogoPreview)
        val btnClearLogo = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnClearLogo)

        // Set current values
        when (currentTemplate.pageWidthPoints) {
            595 -> rgPaperSize.check(R.id.rbA4)
            842 -> rgPaperSize.check(R.id.rbA3)
            612 -> rgPaperSize.check(R.id.rbLetter)
        }

        when (currentTemplate.margin) {
            20f -> rgMargins.check(R.id.rbMarginSmall)
            50f -> rgMargins.check(R.id.rbMarginNormal)
            80f -> rgMargins.check(R.id.rbMarginLarge)
        }

        if (headerLogoBitmap != null) {
            ivLogoPreview.setImageBitmap(headerLogoBitmap)
            ivLogoPreview.visibility = View.VISIBLE
            btnClearLogo.visibility = View.VISIBLE
        }

        btnSelectLogo.setOnClickListener { logoLauncher.launch("image/*") }
        btnClearLogo.setOnClickListener {
            headerLogoBitmap = null
            ivLogoPreview.visibility = View.GONE
            btnClearLogo.visibility = View.GONE
            currentTemplate = currentTemplate.copy(headerLogo = null)
        }

        val builder = AlertDialog.Builder(this)
            .setTitle("Page Setup")
            .setView(dialogView)
            .setPositiveButton(R.string.save) { _, _ ->
                val margin = when (rgMargins.checkedRadioButtonId) {
                    R.id.rbMarginSmall -> 20f
                    R.id.rbMarginLarge -> 80f
                    else -> 50f
                }

                val (w, h) = when (rgPaperSize.checkedRadioButtonId) {
                    R.id.rbA3 -> 842 to 1191
                    R.id.rbLetter -> 612 to 792
                    else -> 595 to 842
                }

                currentTemplate = currentTemplate.copy(
                    margin = margin,
                    pageWidthPoints = w,
                    pageHeightPoints = h,
                    headerLogo = headerLogoBitmap
                )
                Toast.makeText(this, R.string.page_settings_saved, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            
        builder.show()
    }

    private fun generatePreview() {
        val progress = showLoadingDialog(this, R.string.processing)
        
        // Generate a temporary preview file in cache
        PdfCreatorEngine.createPdfFromRichText(this, binding.etContent.text ?: "", "preview_temp", currentTemplate, fontSizeValue, isPortrait, cacheDir, currentAlignment) { file ->
            TaskScheduler.runOnMain {
                progress.dismiss()
                if (file != null && file.exists()) {
                    val intent = Intent(this, io.captain.tools.ui.common.PdfViewerActivity::class.java).apply {
                        putExtra("filePath", file.absolutePath)
                        putExtra("isPreview", true)
                    }
                    startActivity(intent)
                } else {
                    Toast.makeText(this, R.string.preview_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }



    private fun showTemplateDialog() {
        val templates = arrayOf("Default", "Formal (Border)", "Business (Header/Footer)")
        AlertDialog.Builder(this)
            .setTitle(R.string.template_selected)
            .setItems(templates) { _, which ->
                currentTemplate = when (which) {
                    1 -> PdfCreatorEngine.PdfTemplate("Formal", showBorder = true)
                    2 -> PdfCreatorEngine.PdfTemplate("Business", headerText = "Business Document", footerText = "Confidential", showBorder = false)
                    else -> PdfCreatorEngine.PdfTemplate("Default")
                }
                Toast.makeText(this, getString(R.string.template_selected, templates[which]), Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun updateFontSizeUI() {
        binding.tvFontSize.text = fontSizeValue.toInt().toString()
        binding.etContent.textSize = fontSizeValue
    }

    private fun generatePdf(content: CharSequence, fileName: String, destinationDir: String? = null) {
        val progress = showLoadingDialog(this, R.string.processing)
        val destFile = if (destinationDir != null) File(destinationDir) else null
        
        PdfCreatorEngine.createPdfFromRichText(this, content, fileName, currentTemplate, fontSizeValue, isPortrait, destFile, currentAlignment) { file ->
            TaskScheduler.runOnMain {
                progress.dismiss()
                if (file != null) {
                    showSuccessDialog(file)
                } else {
                    Toast.makeText(this, R.string.pdf_create_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showSuccessDialog(file: File) {
        AlertDialog.Builder(this)
            .setTitle(R.string.build_successful_title)
            .setMessage(getString(R.string.msg_file_saved_in, file.absolutePath))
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
