package io.captain.tools.ui.tools

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.captain.tools.R
import io.captain.tools.databinding.ActivityPdfToolsBinding
import io.captain.tools.util.SubscriptionManager
import io.captain.tools.util.showProLockDialog

class PdfToolsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfToolsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Edge-to-Edge support
        WindowCompat.setDecorFitsSystemWindows(window, false)

        binding = ActivityPdfToolsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Fix Toolbar overlap with Status Bar
        ViewCompat.setOnApplyWindowInsetsListener(binding.appBarLayout) { view, insets ->
            val statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            view.updatePadding(top = statusBars.top)
            insets
        }

        setupUI()
    }

    private fun setupUI() {
        binding.toolbar.setNavigationOnClickListener { finish() }

        val tools = listOf(
            PdfTool(ID_PDF_CREATOR, R.string.pdf_creator, R.drawable.ic_icons_tools_edit_pdf),
            PdfTool(ID_IMAGE_TO_PDF, R.string.image_to_pdf, R.drawable.ic_icons_tools_jpg_to_pdf),
            PdfTool(ID_MERGE_PDF, R.string.merge_pdf, R.drawable.ic_icons_tools_merge_pdf),
            PdfTool(ID_SPLIT_PDF, R.string.split_pdf, R.drawable.ic_icons_tools_split_pdf),
            PdfTool(ID_ORGANIZE_PDF, R.string.tool_organize_pdf, R.drawable.ic_icons_tools_organize_pdf),
            PdfTool(ID_ROTATE_PDF, R.string.rotate_pdf, R.drawable.ic_icons_tools_rotate_pdf),
            PdfTool(ID_COMPRESS_PDF, R.string.compress_pdf, R.drawable.ic_icons_tools_compress_pdf),
            PdfTool(ID_WATERMARK_PDF, R.string.watermark_pdf, R.drawable.ic_icons_tools_watermark),
            PdfTool(ID_PAGE_NUMBERS, R.string.tool_page_numbers, R.drawable.ic_icons_tools_page_numbers),
            PdfTool(ID_SIGN_PDF, R.string.sign_pdf, R.drawable.ic_icons_tools_signature),
            PdfTool(ID_LOCK_PDF, R.string.lock_pdf, R.drawable.ic_icons_tools_protect_pdf),
            PdfTool(ID_UNLOCK_PDF, R.string.unlock_pdf, R.drawable.ic_icons_tools_unlock_pdf),
            PdfTool(ID_PDF_TO_JPG, R.string.pdf_to_jpg, R.drawable.ic_icons_tools_pdf_to_jpg),
            PdfTool(ID_EXTRACT_CONTENT, R.string.extract_images_pdf, R.drawable.ic_pdf_image),
        )

        // Exact iLovePDF grid layout: 3 columns per row
        binding.rvPdfTools.layoutManager = GridLayoutManager(this, 3)
        binding.rvPdfTools.adapter = PdfToolsAdapter(tools) { tool ->
            handleToolClick(tool)
        }
    }

    private fun handleToolClick(tool: PdfTool) {

        when (tool.id) {
            ID_PDF_CREATOR -> startActivity(Intent(this, PdfCreatorActivity::class.java))
            ID_IMAGE_TO_PDF -> startActivity(Intent(this, ImageToPdfActivity::class.java))
            ID_MERGE_PDF -> startActivity(Intent(this, PdfMergeActivity::class.java))
            ID_SPLIT_PDF -> startActivity(Intent(this, PdfSplitActivity::class.java))
            ID_ROTATE_PDF -> startActivity(Intent(this, PdfRotateActivity::class.java))
            ID_COMPRESS_PDF -> startActivity(Intent(this, PdfCompressActivity::class.java))
            ID_WATERMARK_PDF -> startActivity(Intent(this, PdfWatermarkActivity::class.java))
            ID_SIGN_PDF -> startActivity(Intent(this, PdfSignActivity::class.java))
            ID_LOCK_PDF -> startActivity(Intent(this, PdfLockActivity::class.java))
            ID_UNLOCK_PDF -> startActivity(Intent(this, PdfUnlockActivity::class.java))
            ID_PDF_TO_JPG -> startActivity(Intent(this, PdfToJpgActivity::class.java))
            ID_ORGANIZE_PDF -> startActivity(Intent(this, PdfOrganizeActivity::class.java))
            ID_PAGE_NUMBERS -> startActivity(Intent(this, PdfPageNumbersActivity::class.java))
            ID_EXTRACT_CONTENT -> startActivity(Intent(this, PdfExtractActivity::class.java))
            else -> {
                android.widget.Toast.makeText(this, getString(R.string.coming_soon), android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    data class PdfTool(val id: Int, val titleRes: Int, val iconRes: Int)

    inner class PdfToolsAdapter(
        private val items: List<PdfTool>,
        private val onItemClick: (PdfTool) -> Unit
    ) : RecyclerView.Adapter<PdfToolsAdapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.ivToolIcon)
            val title: TextView = view.findViewById(R.id.tvToolTitle)

            init {
                view.setOnClickListener {
                    val pos = bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) {
                        onItemClick(items[pos])
                    }
                }
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_pdf_tool_card, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            holder.icon.setImageResource(item.iconRes)
            holder.title.setText(item.titleRes)
        }

        override fun getItemCount() = items.size
    }

    companion object {
        private const val ID_PDF_CREATOR = 1
        private const val ID_IMAGE_TO_PDF = 2
        private const val ID_MERGE_PDF = 3
        private const val ID_SPLIT_PDF = 4
        private const val ID_LOCK_PDF = 5
        private const val ID_UNLOCK_PDF = 6
        private const val ID_PDF_TO_JPG = 7
        private const val ID_ROTATE_PDF = 8
        private const val ID_COMPRESS_PDF = 9
        private const val ID_WATERMARK_PDF = 10
        private const val ID_SIGN_PDF = 11
        private const val ID_ORGANIZE_PDF = 12
        private const val ID_PAGE_NUMBERS = 13
        private const val ID_EXTRACT_CONTENT = 14
    }
}
