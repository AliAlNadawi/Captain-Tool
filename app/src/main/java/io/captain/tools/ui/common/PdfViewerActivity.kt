package io.captain.tools.ui.common

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import io.captain.tools.R
import io.captain.tools.databinding.ActivityPdfViewerBinding
import io.captain.tools.databinding.ItemViewerImageBinding
import io.captain.tools.util.ZLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream


class PdfViewerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfViewerBinding
    private var currentFile: File? = null
    private var pdfRenderer: PdfRenderer? = null
    private var parcelFileDescriptor: ParcelFileDescriptor? = null
    private lateinit var adapter: PdfPageAdapter

    /** Mutex to ensure only one page is open at a time — PdfRenderer is NOT thread-safe */
    private val renderMutex = Mutex()

    /** LruCache to avoid re-rendering pages and reduce memory churn */
    private val bitmapCache: LruCache<Int, Bitmap> by lazy {
        val maxMemoryKB = (Runtime.getRuntime().maxMemory() / 1024).toInt()
        // Use 1/8th of available memory for page cache
        val cacheSize = maxMemoryKB / 8
        object : LruCache<Int, Bitmap>(cacheSize) {
            override fun sizeOf(key: Int, value: Bitmap): Int {
                return value.byteCount / 1024
            }
        }
    }

    /** Dedicated render scope — cancelled on destroy to prevent leaks */
    private val renderScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /** Night mode state */
    private var isNightMode = false

    /** Scroll orientation: VERTICAL=false (default), HORIZONTAL=true */
    private var isHorizontalScroll = false

    /** Page snap (pager-like scrolling) */
    private var isPageSnap = false

    /** Temporary decrypted file for password-protected PDFs */
    private var tempDecryptedFile: File? = null

    companion object {
        private const val TAG = "PdfViewerActivity"
        private const val RENDER_WIDTH = 1200
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPdfViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        PDFBoxResourceLoader.init(applicationContext)
        setupEdgeToEdge()

        val filePath = intent.getStringExtra("filePath")
        if (filePath != null) {
            currentFile = File(filePath)
            initViewer()
        } else if (Intent.ACTION_VIEW == intent.action) {
            io.captain.tools.util.IntentHandler.handleFileIntent(this, intent) { fileModel ->
                if (fileModel != null) {
                    currentFile = File(fileModel.path)
                    initViewer()
                } else {
                    finish()
                }
            }
        } else {
            finish()
        }
    }

    private fun initViewer() {
        val file = currentFile ?: return
        setupToolbar(file.name)
        setupRecyclerView()
        setupButtons()
        loadPdf(file)
    }

    private fun setupEdgeToEdge() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.parseColor("#1A1C1E")

        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false

        ViewCompat.setOnApplyWindowInsetsListener(binding.appBarLayout) { view, insets ->
            val statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            view.updatePadding(top = statusBars.top)
            insets
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomContainer) { view, insets ->
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            view.updatePadding(bottom = navBars.bottom)
            insets
        }
    }

    private fun setupToolbar(title: String) {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = title
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupButtons() {
        binding.btnMore.setOnClickListener { showMoreOptions() }
        binding.btnBottomShare.setOnClickListener { sharePdf() }
        binding.btnBottomPages.setOnClickListener { scrollToPageDialog() }
        binding.btnBottomNightMode.setOnClickListener { toggleNightMode() }
        binding.btnBottomSearch.setOnClickListener { showSearchDialog() }
    }

    private fun setupRecyclerView() {
        adapter = PdfPageAdapter()
        binding.rvPdfPages.layoutManager = LinearLayoutManager(this)
        binding.rvPdfPages.adapter = adapter

        // Optimize RecyclerView: cache extra views to reduce re-binds during fast scroll
        binding.rvPdfPages.setItemViewCacheSize(4)

        binding.rvPdfPages.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val layoutManager = recyclerView.layoutManager as LinearLayoutManager
                val firstVisible = layoutManager.findFirstVisibleItemPosition()
                if (firstVisible != RecyclerView.NO_POSITION && pdfRenderer != null) {
                    binding.cvPageIndicator.visibility = View.VISIBLE
                    binding.tvPdfPageIndicator.text = "${firstVisible + 1} / ${pdfRenderer?.pageCount}"
                }
            }
        })
    }

    // ─────────────────────────────────────────────────────────────
    //  PDF Loading — with password support
    // ─────────────────────────────────────────────────────────────

    private fun loadPdf(file: File, password: String? = null) {
        binding.loadingIndicator.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val targetFile = if (password != null) {
                    decryptPdf(file, password)
                } else {
                    file
                }

                parcelFileDescriptor = ParcelFileDescriptor.open(targetFile, ParcelFileDescriptor.MODE_READ_ONLY)
                pdfRenderer = PdfRenderer(parcelFileDescriptor!!)

                withContext(Dispatchers.Main) {
                    binding.loadingIndicator.visibility = View.GONE
                    adapter.notifyDataSetChanged()
                    ZLog.d("$TAG: PDF loaded: ${file.name}, pages: ${pdfRenderer?.pageCount}")
                }
            } catch (e: SecurityException) {
                // PDF is password-protected — ask user for password
                withContext(Dispatchers.Main) {
                    binding.loadingIndicator.visibility = View.GONE
                    showPasswordDialog(file)
                }
            } catch (t: Throwable) {
                ZLog.e("$TAG: Failed to load PDF: ${t.message}", t)
                withContext(Dispatchers.Main) {
                    binding.loadingIndicator.visibility = View.GONE
                    Toast.makeText(
                        this@PdfViewerActivity,
                        "فشل فتح الملف: ${t.message}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    /**
     * Decrypt a password-protected PDF using PDFBox and save to a temp file
     * that PdfRenderer can open (PdfRenderer cannot handle encrypted PDFs).
     */
    private fun decryptPdf(file: File, password: String): File {
        val doc = PDDocument.load(file, password)
        doc.isAllSecurityToBeRemoved = true

        val tempFile = File(cacheDir, "decrypted_${System.currentTimeMillis()}.pdf")
        doc.save(FileOutputStream(tempFile))
        doc.close()

        tempDecryptedFile = tempFile
        return tempFile
    }

    private fun showPasswordDialog(file: File) {
        val editText = EditText(this).apply {
            hint = "أدخل كلمة المرور"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setPadding(48, 32, 48, 32)
        }

        AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("ملف محمي بكلمة مرور")
            .setMessage("هذا الملف محمي. أدخل كلمة المرور لفتحه.")
            .setView(editText)
            .setPositiveButton("فتح") { _, _ ->
                val pwd = editText.text.toString()
                if (pwd.isNotEmpty()) {
                    loadPdf(file, pwd)
                } else {
                    Toast.makeText(this, "كلمة المرور فارغة", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
            .setNegativeButton(R.string.cancel) { _, _ -> finish() }
            .setCancelable(false)
            .show()
    }

    // ─────────────────────────────────────────────────────────────
    //  Night Mode — invert page colors
    // ─────────────────────────────────────────────────────────────

    private fun toggleNightMode() {
        isNightMode = !isNightMode

        // Clear cache so pages re-render with/without inversion
        bitmapCache.evictAll()
        adapter.notifyDataSetChanged()

        Toast.makeText(
            this,
            if (isNightMode) "الوضع الليلي: مفعّل" else "الوضع الليلي: معطّل",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun applyNightMode(source: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = Paint()
        val invertMatrix = ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        paint.colorFilter = ColorMatrixColorFilter(invertMatrix)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return result
    }

    // ─────────────────────────────────────────────────────────────
    //  Search in PDF text
    // ─────────────────────────────────────────────────────────────

    private fun showSearchDialog() {
        val file = currentFile ?: return

        val editText = EditText(this).apply {
            hint = "ابحث في النص..."
            setPadding(48, 32, 48, 32)
        }

        AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("البحث في PDF")
            .setView(editText)
            .setPositiveButton("بحث") { _, _ ->
                val query = editText.text.toString().trim()
                if (query.isNotEmpty()) {
                    performSearch(file, query)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun performSearch(file: File, query: String) {
        val loadingToast = Toast.makeText(this, "جارٍ البحث...", Toast.LENGTH_SHORT)
        loadingToast.show()

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val inputFile = tempDecryptedFile ?: file
                val doc = PDDocument.load(inputFile)
                val stripper = PDFTextStripper()
                val results = mutableListOf<Pair<Int, String>>()

                for (i in 1..doc.numberOfPages) {
                    stripper.startPage = i
                    stripper.endPage = i
                    val pageText = stripper.getText(doc)
                    if (pageText.contains(query, ignoreCase = true)) {
                        // Extract a snippet around the match
                        val index = pageText.indexOf(query, ignoreCase = true)
                        val start = (index - 40).coerceAtLeast(0)
                        val end = (index + query.length + 40).coerceAtMost(pageText.length)
                        val snippet = "..." + pageText.substring(start, end).trim() + "..."
                        results.add(i to snippet)
                    }
                    if (results.size >= 50) break // Limit results to avoid long processing
                }
                doc.close()

                withContext(Dispatchers.Main) {
                    loadingToast.cancel()
                    if (results.isEmpty()) {
                        Toast.makeText(
                            this@PdfViewerActivity,
                            "لم يتم العثور على \"$query\"",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        showSearchResults(query, results)
                    }
                }
            } catch (t: Throwable) {
                ZLog.e("$TAG: Search failed: ${t.message}", t)
                withContext(Dispatchers.Main) {
                    loadingToast.cancel()
                    Toast.makeText(
                        this@PdfViewerActivity,
                        "فشل البحث: ${t.message}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun showSearchResults(query: String, results: List<Pair<Int, String>>) {
        val items = results.map { (page, snippet) ->
            "صفحة $page: $snippet"
        }.toTypedArray()

        AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("نتائج البحث عن \"$query\" (${results.size})")
            .setItems(items) { _, which ->
                val targetPage = results[which].first - 1
                binding.rvPdfPages.scrollToPosition(targetPage)
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    // ─────────────────────────────────────────────────────────────
    //  Share / GoTo / Options
    // ─────────────────────────────────────────────────────────────

    private fun sharePdf() {
        val file = currentFile ?: return
        if (!file.exists()) return

        val uri = FileProvider.getUriForFile(this, "$packageName.provider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share)))
    }

    private fun scrollToPageDialog() {
        val count = pdfRenderer?.pageCount ?: 0
        if (count <= 1) return

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_goto_page, null)
        val etPage = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etPageNumber)
        val tvMax = dialogView.findViewById<android.widget.TextView>(R.id.tvMaxPages)

        tvMax.text = "من 1 إلى $count"

        AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("انتقال إلى صفحة")
            .setView(dialogView)
            .setPositiveButton("انتقال") { d, _ ->
                val page = etPage.text.toString().toIntOrNull()?.minus(1)
                if (page != null && page in 0 until count) {
                    binding.rvPdfPages.scrollToPosition(page)
                } else {
                    Toast.makeText(this, "رقم صفحة غير صالح", Toast.LENGTH_SHORT).show()
                }
                d.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showMoreOptions() {
        val popup = androidx.appcompat.widget.PopupMenu(this, binding.btnMore)
        popup.menu.add(0, 1, 0, R.string.properties)
        popup.menu.add(0, 2, 1, "إعدادات القارئ")
        popup.menu.add(0, 3, 2, getString(R.string.tool_organize_pdf))
        popup.menu.add(0, 4, 3, getString(R.string.split_pdf))
        popup.menu.add(0, 5, 4, getString(R.string.extract_images_pdf))
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> currentFile?.let { file ->
                    val model = io.captain.tools.model.FileModel(file)
                    io.captain.tools.ui.dialog.PropertiesDialog.show(this, model)
                }
                2 -> showReaderSettingsBottomSheet()
                3 -> currentFile?.let { file ->
                    val intent = Intent(this, io.captain.tools.ui.tools.PdfOrganizeActivity::class.java).apply {
                        data = Uri.fromFile(file)
                    }
                    startActivity(intent)
                }
                4 -> currentFile?.let { file ->
                    val intent = Intent(this, io.captain.tools.ui.tools.PdfSplitActivity::class.java).apply {
                        data = Uri.fromFile(file)
                    }
                    startActivity(intent)
                }
                5 -> currentFile?.let { file ->
                    val intent = Intent(this, io.captain.tools.ui.tools.PdfExtractActivity::class.java).apply {
                        data = Uri.fromFile(file)
                    }
                    startActivity(intent)
                }
            }
            true
        }
        popup.show()
    }

    // ─────────────────────────────────────────────────────────────
    //  Reader Settings Bottom Sheet (inspired by iLovePDF)
    // ─────────────────────────────────────────────────────────────

    private fun showReaderSettingsBottomSheet() {
        val bottomSheet = BottomSheetDialog(this)
        val sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_pdf_settings, null)
        bottomSheet.setContentView(sheetView)

        val chipGroupOrientation = sheetView.findViewById<com.google.android.material.chip.ChipGroup>(R.id.chipGroupOrientation)
        val chipGroupTheme = sheetView.findViewById<com.google.android.material.chip.ChipGroup>(R.id.chipGroupTheme)
        val switchPageSnap = sheetView.findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.switchPageSnap)

        // Restore current state
        chipGroupOrientation.check(if (isHorizontalScroll) R.id.chipHorizontal else R.id.chipVertical)
        chipGroupTheme.check(if (isNightMode) R.id.chipThemeNight else R.id.chipThemeDefault)
        switchPageSnap.isChecked = isPageSnap

        // Scroll orientation toggle
        chipGroupOrientation.setOnCheckedStateChangeListener { _, checkedIds ->
            val horizontal = checkedIds.contains(R.id.chipHorizontal)
            if (horizontal != isHorizontalScroll) {
                isHorizontalScroll = horizontal
                val orientation = if (horizontal) LinearLayoutManager.HORIZONTAL else LinearLayoutManager.VERTICAL
                binding.rvPdfPages.layoutManager = LinearLayoutManager(this, orientation, false)
            }
        }

        // Theme / Night mode toggle
        chipGroupTheme.setOnCheckedStateChangeListener { _, checkedIds ->
            val nightRequested = checkedIds.contains(R.id.chipThemeNight)
            if (nightRequested != isNightMode) {
                isNightMode = nightRequested
                bitmapCache.evictAll()
                adapter.notifyDataSetChanged()
            }
        }

        // Page snap: attach PagerSnapHelper for paging-like horizontal read
        switchPageSnap.setOnCheckedChangeListener { _, checked ->
            isPageSnap = checked
            if (checked) {
                try {
                    androidx.recyclerview.widget.PagerSnapHelper()
                        .attachToRecyclerView(binding.rvPdfPages)
                } catch (_: Exception) { }
            }
        }

        bottomSheet.show()
    }

    // ─────────────────────────────────────────────────────────────
    //  Lifecycle
    // ─────────────────────────────────────────────────────────────

    override fun onDestroy() {
        super.onDestroy()
        renderScope.cancel()
        bitmapCache.evictAll()
        try {
            pdfRenderer?.close()
            parcelFileDescriptor?.close()
        } catch (ignored: Exception) { }
        // Clean up temp decrypted file
        tempDecryptedFile?.delete()
    }

    // ─────────────────────────────────────────────────────────────
    //  Thread-Safe PDF Page Adapter with LruCache
    // ─────────────────────────────────────────────────────────────

    inner class PdfPageAdapter : RecyclerView.Adapter<PdfPageAdapter.ViewHolder>() {

        /** Track active render jobs so we can cancel when the ViewHolder is recycled */
        private val activeJobs = mutableMapOf<Int, Job>()

        inner class ViewHolder(val b: ItemViewerImageBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(
                ItemViewerImageBinding.inflate(
                    LayoutInflater.from(parent.context), parent, false
                )
            )
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val renderer = pdfRenderer ?: return

            // Cancel any previous render job for this position
            activeJobs[position]?.cancel()

            // 1. Check cache first — instant display
            val cached = bitmapCache.get(position)
            if (cached != null) {
                holder.b.photoView.setImageBitmap(cached)
                return
            }

            // 2. Show placeholder while rendering
            holder.b.photoView.setImageBitmap(null)

            // 3. Render in background with Mutex protection
            val job = renderScope.launch {
                try {
                    val bitmap = renderMutex.withLock {
                        val page = renderer.openPage(position)
                        val scale = RENDER_WIDTH.toFloat() / page.width
                        val h = (page.height * scale).toInt()

                        val bmp = Bitmap.createBitmap(RENDER_WIDTH, h, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bmp)
                        canvas.drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        page.close()
                        bmp
                    }

                    // Apply night mode if enabled
                    val finalBitmap = if (isNightMode) applyNightMode(bitmap) else bitmap
                    bitmapCache.put(position, finalBitmap)

                    withContext(Dispatchers.Main) {
                        // Only update if ViewHolder still shows this position
                        if (holder.bindingAdapterPosition == position) {
                            holder.b.photoView.setImageBitmap(finalBitmap)
                        }
                    }
                } catch (t: Throwable) {
                    if (t !is kotlinx.coroutines.CancellationException) {
                        ZLog.e("$TAG: Render page $position failed: ${t.message}", t)
                    }
                }
            }
            activeJobs[position] = job
        }

        override fun onViewRecycled(holder: ViewHolder) {
            super.onViewRecycled(holder)
            // Cancel render job when view is recycled to save resources
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                activeJobs.remove(pos)?.cancel()
            }
        }

        override fun getItemCount(): Int = pdfRenderer?.pageCount ?: 0
    }
}
