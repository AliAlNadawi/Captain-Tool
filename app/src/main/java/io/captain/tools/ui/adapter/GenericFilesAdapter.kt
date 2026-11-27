package io.captain.tools.ui.adapter

import android.content.Context
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.captain.tools.R
import io.captain.tools.databinding.ItemDocumentBinding
import io.captain.tools.model.FileModel
import io.captain.tools.util.formatSize
import java.text.SimpleDateFormat
import java.util.*

class GenericFilesAdapter(
    private val iconRes: Int,
    private val iconColorRes: Int,
    private val onItemClick: (FileModel) -> Unit,
    private val onItemLongClick: (FileModel) -> Unit
) : ListAdapter<FileModel, GenericFilesAdapter.ViewHolder>(FileDiffCallback()) {

    private val dateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
    private var selectedPaths: Set<String> = emptySet()

    init {
        stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
    }

    inner class ViewHolder(val binding: ItemDocumentBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemDocumentBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val file = getItem(position)
        holder.binding.tvDocName.text = file.name
        
        val size = file.size.formatSize()
        val date = dateFormat.format(Date(file.dateModified))
        holder.binding.tvDocDetails.text = "$size • $date"

        holder.binding.ivDocIcon.setImageResource(iconRes)
        holder.binding.ivDocIcon.setColorFilter(ContextCompat.getColor(holder.itemView.context, iconColorRes))
        holder.binding.iconCard.setCardBackgroundColor(ContextCompat.getColor(holder.itemView.context, iconColorRes).applyAlpha(0.15f))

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
        // btnMore not used for now to keep it clean, but can be added back
        holder.binding.btnMore.visibility = View.GONE
    }

    fun updateData(newList: List<FileModel>, newSelected: Set<String>) {
        val selectionChanged = this.selectedPaths != newSelected
        this.selectedPaths = newSelected
        
        if (selectionChanged) {
            // Force re-bind all items to update selection overlays
            submitList(ArrayList(newList))
            notifyDataSetChanged()
        } else {
            submitList(newList)
        }
    }

    private fun Int.applyAlpha(alpha: Float): Int {
        val a = (alpha * 255).toInt()
        return (this and 0x00FFFFFF) or (a shl 24)
    }

    private fun dpToPx(context: Context, dp: Int): Int {
        return (dp * context.resources.displayMetrics.density).toInt()
    }

    class FileDiffCallback : DiffUtil.ItemCallback<FileModel>() {
        override fun areItemsTheSame(oldItem: FileModel, newItem: FileModel): Boolean {
            return oldItem.path == newItem.path
        }

        override fun areContentsTheSame(oldItem: FileModel, newItem: FileModel): Boolean {
            return oldItem.name == newItem.name && 
                   oldItem.size == newItem.size && 
                   oldItem.dateModified == newItem.dateModified
        }
    }
}
