package io.captain.tools.ui.adapter

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import io.captain.tools.R
import io.captain.tools.databinding.ItemDocumentBinding
import io.captain.tools.model.FileModel
import io.captain.tools.util.formatSize
import java.text.SimpleDateFormat
import java.util.*

class DocumentAdapter(
    private var files: List<FileModel>,
    private var selectedPaths: Set<String>,
    private val onItemClick: (FileModel) -> Unit,
    private val onItemLongClick: (FileModel) -> Unit,
    private val onMoreClick: (FileModel) -> Unit
) : RecyclerView.Adapter<DocumentAdapter.ViewHolder>() {

    private val dateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())

    inner class ViewHolder(val binding: ItemDocumentBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemDocumentBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val file = files[position]
        holder.binding.tvDocName.text = file.name
        
        val size = file.size.formatSize()
        val date = dateFormat.format(Date(file.dateModified))
        holder.binding.tvDocDetails.text = "$size • $date"

        // Set type-specific icon color
        val ext = file.name.substringAfterLast('.', "").lowercase()
        val (iconRes, iconColorRes) = getStyleForExtension(ext)
        
        holder.binding.ivDocIcon.setImageResource(iconRes)
        if (iconColorRes == android.R.color.transparent) {
            holder.binding.ivDocIcon.clearColorFilter()
            holder.binding.iconCard.setCardBackgroundColor(ContextCompat.getColor(holder.itemView.context, R.color.text_secondary).applyAlpha(0.15f))
        } else {
            holder.binding.ivDocIcon.setColorFilter(ContextCompat.getColor(holder.itemView.context, iconColorRes))
            holder.binding.iconCard.setCardBackgroundColor(ContextCompat.getColor(holder.itemView.context, iconColorRes).applyAlpha(0.15f))
        }

        val isSelected = selectedPaths.contains(file.path)
        holder.binding.selectionOverlay.visibility = if (isSelected) View.VISIBLE else View.GONE
        
        val strokeColor = if (isSelected) ContextCompat.getColor(holder.itemView.context, R.color.colorAccent) else Color.parseColor("#1AFFFFFF")
        holder.binding.root.strokeColor = strokeColor
        holder.binding.root.strokeWidth = if (isSelected) dpToPx(holder.itemView.context, 2) else dpToPx(holder.itemView.context, 1)

        holder.itemView.setOnClickListener { onItemClick(file) }
        holder.itemView.setOnLongClickListener { 
            onItemLongClick(file)
            true
        }
        holder.binding.btnMore.setOnClickListener { onMoreClick(file) }
    }

    override fun getItemCount() = files.size

    fun updateData(newFiles: List<FileModel>, newSelectedPaths: Set<String>) {
        this.files = newFiles
        this.selectedPaths = newSelectedPaths
        notifyDataSetChanged()
    }

    private fun getStyleForExtension(ext: String): Pair<Int, Int> {
        return when (ext) {
            "pdf" -> R.drawable.ic_doc_pdf to R.color.doc_pdf
            "doc", "docx", "odt" -> R.drawable.ic_doc_word to R.color.doc_word
            "txt", "log" -> R.drawable.ic_text_file to R.color.doc_text
            "arsc" -> R.drawable.ic_arsc_modern to android.R.color.transparent // Using its own colors
            "dex" -> R.drawable.ic_dex_modern to android.R.color.transparent // Using its own colors
            "py", "java", "kt", "cpp", "h", "hpp", "c", "html", "css", "js", "sh", "bat", "php", "sql", "xml", "json" -> 
                R.drawable.ic_doc_code to R.color.doc_code
            "zip", "rar", "7z", "tar", "gz" -> R.drawable.ic_zip to R.color.doc_archive
            else -> R.drawable.ic_file to R.color.text_secondary
        }
    }

    private fun Int.applyAlpha(alpha: Float): Int {
        val a = (alpha * 255).toInt()
        return (this and 0x00FFFFFF) or (a shl 24)
    }

    private fun dpToPx(context: Context, dp: Int): Int {
        return (dp * context.resources.displayMetrics.density).toInt()
    }
}
