package io.captain.tools.ui.tools

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import android.os.Environment
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivityPdfOrganizeBinding
import io.captain.tools.util.FileOperationManager
import io.captain.tools.util.MediaSyncManager
import io.captain.tools.util.ZLog
import io.captain.tools.util.showLoadingDialog
import java.io.File
import java.io.FileOutputStream

class PdfOrganizeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfOrganizeBinding
    private var selectedPdfUri: Uri? = null
    private var inputPdfFile: File? = null

    private val pagesList = mutableListOf<PageItemModel>()
    private lateinit var adapter: OrganizePagesAdapter
    private var pdfRenderer: PdfRenderer? = null
    private var fileDescriptor: ParcelFileDescriptor? = null

    private val selectPdfLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                selectedPdfUri = uri
                loadPdfForOrganization(uri)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityPdfOrganizeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        PDFBoxResourceLoader.init(applicationContext)

        setupToolbar()
        setupRecyclerView()
        setupListeners()

        val uri = intent.data ?: intent.getParcelableExtra<Uri>("uri")
        if (uri != null) {
            selectedPdfUri = uri
            loadPdfForOrganization(uri)
        }
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupRecyclerView() {
        adapter = OrganizePagesAdapter()
        binding.rvPages.layoutManager = GridLayoutManager(this, 3)
        binding.rvPages.adapter = adapter

        // Enable Drag & Drop
        val touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
            0
        ) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val fromPos = viewHolder.bindingAdapterPosition
                val toPos = target.bindingAdapterPosition
                if (fromPos != RecyclerView.NO_POSITION && toPos != RecyclerView.NO_POSITION) {
                    val item = pagesList.removeAt(fromPos)
                    pagesList.add(toPos, item)
                    adapter.notifyItemMoved(fromPos, toPos)
                    updatePageNumbers()
                    return true
                }
                return false
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
        })
        touchHelper.attachToRecyclerView(binding.rvPages)
    }

    private fun setupListeners() {
        binding.btnSelectPdf.setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/pdf"
            }
            selectPdfLauncher.launch(intent)
        }

        binding.btnRotateSelected.setOnClickListener {
            rotateSelectedPages()
        }

        binding.btnDeleteSelected.setOnClickListener {
            deleteSelectedPages()
        }

        binding.btnSave.setOnClickListener {
            saveOrganizedPdf()
        }

        binding.fabAddMore.setOnClickListener {
            io.captain.tools.ui.dialog.DialogAddPage(this) { color, patternResId, size, isLandscape ->
                addCustomBlankPage(color, patternResId, size, isLandscape)
            }.show()
        }

        binding.btnMoreOptions.setOnClickListener { view ->
            val popup = androidx.appcompat.widget.PopupMenu(this, view)
            popup.menu.add(0, 1, 0, "تحديد الكل (Select All)")
            popup.menu.add(0, 2, 1, "إلغاء التحديد (Deselect All)")
            popup.menu.add(0, 3, 2, "عكس التحديد (Invert Selection)")
            popup.menu.add(0, 4, 3, getString(R.string.duplicate_page))
            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    1 -> { pagesList.forEach { it.isSelected = true }; adapter.notifyDataSetChanged(); true }
                    2 -> { pagesList.forEach { it.isSelected = false }; adapter.notifyDataSetChanged(); true }
                    3 -> { pagesList.forEach { it.isSelected = !it.isSelected }; adapter.notifyDataSetChanged(); true }
                    4 -> { duplicateSelectedPages(); true }
                    else -> false
                }
            }
            popup.show()
        }
    }

    private fun loadPdfForOrganization(uri: Uri) {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                val tempFile = File(cacheDir, "organize_temp_${System.currentTimeMillis()}.pdf")
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        input.copyTo(output)
                    }
                }
                inputPdfFile = tempFile

                fileDescriptor = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
                pdfRenderer = PdfRenderer(fileDescriptor!!)

                pagesList.clear()
                val pageCount = pdfRenderer!!.pageCount

                for (i in 0 until pageCount) {
                    val bitmap = renderPageThumbnail(i)
                    pagesList.add(PageItemModel(i, i + 1, bitmap, 0, isSelected = false, isBlank = false))
                }

                TaskScheduler.runOnMain {
                    binding.cardSelectPdf.visibility = View.GONE
                    binding.rvPages.visibility = View.VISIBLE
                    binding.fabAddMore.visibility = View.VISIBLE
                    adapter.notifyDataSetChanged()
                }
            } catch (e: Exception) {
                ZLog.e("PdfOrganizeActivity: Failed to load PDF", e)
                TaskScheduler.runOnMain {
                    Toast.makeText(this@PdfOrganizeActivity, "فشل تحميل مستند الـ PDF", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun renderPageThumbnail(pageIndex: Int): Bitmap? {
        return try {
            val page = pdfRenderer?.openPage(pageIndex) ?: return null
            val width = 300
            val height = (width * (page.height.toFloat() / page.width.toFloat())).toInt()
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()
            bitmap
        } catch (_: Exception) {
            null
        }
    }

    private fun updatePageNumbers() {
        for (i in pagesList.indices) {
            pagesList[i].displayIndex = i + 1
        }
        adapter.notifyDataSetChanged()
    }

    private fun rotateSelectedPages() {
        var count = 0
        for (item in pagesList) {
            if (item.isSelected) {
                item.rotation = (item.rotation + 90) % 360
                count++
            }
        }
        if (count == 0 && pagesList.isNotEmpty()) {
            for (item in pagesList) {
                item.rotation = (item.rotation + 90) % 360
            }
        }
        adapter.notifyDataSetChanged()
    }

    private fun addBlankPage() {
        pagesList.add(PageItemModel(-1, pagesList.size + 1, null, 0, isSelected = false, isBlank = true))
        adapter.notifyItemInserted(pagesList.size - 1)
        binding.rvPages.scrollToPosition(pagesList.size - 1)
    }

    private fun duplicateSelectedPages() {
        val toDuplicate = pagesList.filter { it.isSelected }
        if (toDuplicate.isEmpty()) {
            Toast.makeText(this, "اختر صفحة لتكرارها", Toast.LENGTH_SHORT).show()
            return
        }
        toDuplicate.forEach { item ->
            val copy = item.copy(displayIndex = pagesList.size + 1, isSelected = false)
            pagesList.add(copy)
        }
        updatePageNumbers()
        Toast.makeText(this, "تم تكرار ${toDuplicate.size} صفحة", Toast.LENGTH_SHORT).show()
    }

    private fun deleteSelectedPages() {
        val toRemove = pagesList.filter { it.isSelected }
        if (toRemove.isNotEmpty()) {
            pagesList.removeAll(toRemove)
            updatePageNumbers()
        } else {
            Toast.makeText(this, "اختر صفحة لحذفها", Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveOrganizedPdf() {
        val srcFile = inputPdfFile
        if (srcFile == null || pagesList.isEmpty()) {
            Toast.makeText(this, "لا توجد صفحات لحفظها", Toast.LENGTH_SHORT).show()
            return
        }

        val progress = showLoadingDialog(this, R.string.processing)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val baseDir = File(Environment.getExternalStorageDirectory(), "z/documents")
                if (!baseDir.exists()) baseDir.mkdirs()
                val outputFile = File(baseDir, "organized_${System.currentTimeMillis()}.pdf")

                val srcDoc = PDDocument.load(srcFile, MemoryUsageSetting.setupTempFileOnly())
                val outDoc = PDDocument()
                try {
                    for (item in pagesList) {
                        if (item.isBlank) {
                            val blankPage = PDPage(PDRectangle.A4)
                            if (item.rotation != 0) {
                                blankPage.rotation = item.rotation
                            }
                            outDoc.addPage(blankPage)
                        } else if (item.originalPageIndex in 0 until srcDoc.numberOfPages) {
                            val importedPage = outDoc.importPage(srcDoc.getPage(item.originalPageIndex))
                            if (item.rotation != 0) {
                                importedPage.rotation = (importedPage.rotation + item.rotation) % 360
                            }
                        }
                    }
                    outDoc.save(outputFile)
                } finally {
                    srcDoc.close()
                    outDoc.close()
                }

                MediaSyncManager.scanFile(this@PdfOrganizeActivity, outputFile.absolutePath)

                TaskScheduler.runOnMain {
                    progress.dismiss()
                    Toast.makeText(this@PdfOrganizeActivity, "تم حفظ المستند المنظم بنجاح: ${outputFile.name}", Toast.LENGTH_LONG).show()
                    finish()
                }
            } catch (e: Exception) {
                ZLog.e("PdfOrganizeActivity: Failed to save PDF", e)
                TaskScheduler.runOnMain {
                    progress.dismiss()
                    Toast.makeText(this@PdfOrganizeActivity, "فشل حفظ الملف: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun addCustomBlankPage(color: Int, patternResId: Int?, size: String, isLandscape: Boolean) {
        pagesList.add(PageItemModel(-1, pagesList.size + 1, null, 0, isSelected = false, isBlank = true, customColor = color, patternResId = patternResId))
        adapter.notifyItemInserted(pagesList.size - 1)
        binding.rvPages.scrollToPosition(pagesList.size - 1)
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            pdfRenderer?.close()
            fileDescriptor?.close()
        } catch (_: Exception) {}
    }

    data class PageItemModel(
        val originalPageIndex: Int,
        var displayIndex: Int,
        val thumbnail: Bitmap?,
        var rotation: Int,
        var isSelected: Boolean,
        var isBlank: Boolean,
        var customColor: Int = android.graphics.Color.WHITE,
        var patternResId: Int? = null
    )

    inner class OrganizePagesAdapter : RecyclerView.Adapter<OrganizePagesAdapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val thumbnail: ImageView = view.findViewById(R.id.ivPageThumbnail)
            val badge: TextView = view.findViewById(R.id.tvPageBadge)
            val overlay: View = view.findViewById(R.id.viewSelectionOverlay)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_pdf_organize_page, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = pagesList[position]

            if (item.isSelected) {
                holder.badge.text = "✓ Page ${item.displayIndex}"
                holder.badge.backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#22C55E"))
                holder.overlay.visibility = View.VISIBLE
            } else {
                holder.badge.text = "Page ${item.displayIndex}"
                holder.badge.backgroundTintList = null
                holder.overlay.visibility = View.GONE
            }

            if (item.isBlank) {
                if (item.patternResId != null) {
                    holder.thumbnail.setImageResource(item.patternResId!!)
                } else {
                    holder.thumbnail.setImageDrawable(null)
                    holder.thumbnail.setBackgroundColor(item.customColor)
                }
            } else if (item.thumbnail != null) {
                holder.thumbnail.setImageBitmap(item.thumbnail)
                holder.thumbnail.setBackgroundColor(android.graphics.Color.WHITE)
            }

            holder.thumbnail.rotation = item.rotation.toFloat()

            holder.itemView.setOnClickListener {
                item.isSelected = !item.isSelected
                notifyItemChanged(position)
            }
        }

        override fun getItemCount() = pagesList.size
    }
}
