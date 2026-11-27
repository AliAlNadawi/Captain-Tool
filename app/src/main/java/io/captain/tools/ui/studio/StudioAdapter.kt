package io.captain.tools.ui.studio

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import io.captain.tools.databinding.ItemStudioMediaBinding
import io.captain.tools.model.FileModel
import io.captain.tools.util.FormatterUtils
import java.io.File

class StudioAdapter(
    private var items: List<FileModel>,
    private val listener: OnItemClickListener
) : RecyclerView.Adapter<StudioAdapter.ViewHolder>() {

    private val selectedPaths = mutableSetOf<String>()

    interface OnItemClickListener {
        fun onItemClick(item: FileModel, position: Int, view: View)
        fun onItemLongClick(item: FileModel, position: Int)
    }

    fun updateItems(newItems: List<FileModel>) {
        val diffResult = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = items.size
            override fun getNewListSize(): Int = newItems.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return items[oldItemPosition].path == newItems[newItemPosition].path
            }
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return items[oldItemPosition] == newItems[newItemPosition]
            }
        })
        this.items = newItems
        diffResult.dispatchUpdatesTo(this)
    }

    fun updateSelection(newSelectedPaths: Set<String>) {
        val oldSelectedPaths = HashSet(selectedPaths)
        selectedPaths.clear()
        selectedPaths.addAll(newSelectedPaths)

        val changedPaths = (oldSelectedPaths - newSelectedPaths) + (newSelectedPaths - oldSelectedPaths)
        if (changedPaths.isNotEmpty()) {
            items.forEachIndexed { index, fileModel ->
                if (changedPaths.contains(fileModel.path)) {
                    notifyItemChanged(index, "selection_change")
                }
            }
        }
    }

    fun getSelectedPaths() = selectedPaths

    fun clearSelection() {
        val oldSelectedPaths = HashSet(selectedPaths)
        selectedPaths.clear()
        if (oldSelectedPaths.isNotEmpty()) {
            items.forEachIndexed { index, fileModel ->
                if (oldSelectedPaths.contains(fileModel.path)) {
                    notifyItemChanged(index, "selection_change")
                }
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemStudioMediaBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.bind(item)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains("selection_change")) {
            holder.updateSelectionUI(items[position])
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(private val binding: ItemStudioMediaBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: FileModel) {
            updateSelectionUI(item)
            
            val isVideo = item.path.endsWith(".mp4", true) || 
                          item.path.endsWith(".mkv", true) || 
                          item.path.endsWith(".3gp", true) ||
                          item.path.endsWith(".webm", true)
            
            binding.imgTypeBadge.visibility = if (isVideo) View.VISIBLE else View.GONE
            
            if (isVideo && item.duration > 0) {
                binding.tvDuration.visibility = View.VISIBLE
                binding.tvDuration.text = FormatterUtils.formatDuration(item.duration)
            } else {
                binding.tvDuration.visibility = View.GONE
            }

            binding.imgThumbnail.transitionName = "media_${item.path}"
            
            Glide.with(binding.imgThumbnail)
                .load(File(item.path))
                .centerCrop()
                .transition(DrawableTransitionOptions.withCrossFade())
                .into(binding.imgThumbnail)
            
            binding.root.setOnClickListener { 
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    listener.onItemClick(items[pos], pos, binding.imgThumbnail)
                }
            }
            binding.root.setOnLongClickListener {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    listener.onItemLongClick(items[pos], pos)
                }
                true
            }
        }

        fun updateSelectionUI(item: FileModel) {
            val isSelected = selectedPaths.contains(item.path)
            binding.overlaySelection.visibility = if (isSelected) View.VISIBLE else View.GONE
            binding.imgSelectedIcon.visibility = if (isSelected) View.VISIBLE else View.GONE
            
            val targetScale = if (isSelected) 0.95f else 1.0f
            binding.root.animate().scaleX(targetScale).scaleY(targetScale).setDuration(150).start()
        }
    }
}
