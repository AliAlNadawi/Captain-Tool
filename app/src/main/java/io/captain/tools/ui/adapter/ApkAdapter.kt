package io.captain.tools.ui.adapter

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.captain.tools.R
import io.captain.tools.data.repository.ApkRepository
import io.captain.tools.databinding.ItemApkBinding
import io.captain.tools.model.ApkInfoModel
import io.captain.tools.model.FileModel
import io.captain.tools.util.formatSize

class ApkAdapter(
    private val onItemClick: (FileModel) -> Unit,
    private val onItemLongClick: (FileModel) -> Unit
) : ListAdapter<FileModel, ApkAdapter.ViewHolder>(FileDiffCallback()) {

    private val apkRepository = ApkRepository()
    private val iconCache = mutableMapOf<String, Drawable>()
    private var selectedPaths: Set<String> = emptySet()

    init {
        stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
    }

    inner class ViewHolder(val binding: ItemApkBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemApkBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val apk = getItem(position)
        
        holder.binding.tvApkLabel.text = apk.name
        holder.binding.tvApkPackage.text = "..."
        holder.binding.tvApkDetails.text = apk.size.formatSize()
        holder.binding.ivApkIcon.setImageResource(R.drawable.ic_apk)

        val path = apk.path
        if (iconCache.containsKey(path)) {
            holder.binding.ivApkIcon.setImageDrawable(iconCache[path])
        } else {
            apkRepository.getApkInfo(holder.itemView.context, path, object : ApkRepository.ApkInfoCallback {
                override fun onResult(info: ApkInfoModel) {
                    holder.itemView.post {
                        val currentPos = holder.bindingAdapterPosition
                        if (currentPos != RecyclerView.NO_POSITION && currentPos < itemCount && getItem(currentPos).path == path) {
                            holder.binding.tvApkLabel.text = info.label
                            holder.binding.tvApkPackage.text = info.packageName
                            holder.binding.tvApkDetails.text = "${apk.size.formatSize()} • v${info.versionName} (${info.versionCode})"
                            info.icon?.let {
                                iconCache[path] = it
                                holder.binding.ivApkIcon.setImageDrawable(it)
                            }
                        }
                    }
                }
                override fun onError(e: Exception) {}
            })
        }

        val isSelected = selectedPaths.contains(apk.path)
        holder.binding.selectionOverlay.visibility = if (isSelected) View.VISIBLE else View.GONE
        
        val strokeColor = if (isSelected) ContextCompat.getColor(holder.itemView.context, R.color.colorAccent) else Color.parseColor("#1AFFFFFF")
        holder.binding.root.strokeColor = strokeColor
        holder.binding.root.strokeWidth = if (isSelected) dpToPx(holder.itemView.context, 2) else dpToPx(holder.itemView.context, 1)

        holder.itemView.setOnClickListener { onItemClick(apk) }
        holder.itemView.setOnLongClickListener {
            onItemLongClick(apk)
            true
        }
    }

    fun updateData(newList: List<FileModel>, newSelected: Set<String>) {
        val selectionChanged = this.selectedPaths != newSelected
        this.selectedPaths = newSelected
        submitList(newList)
        if (selectionChanged) {
            notifyItemRangeChanged(0, itemCount)
        }
    }

    private fun dpToPx(context: Context, dp: Int): Int {
        return (dp * context.resources.displayMetrics.density).toInt()
    }

    class FileDiffCallback : DiffUtil.ItemCallback<FileModel>() {
        override fun areItemsTheSame(oldItem: FileModel, newItem: FileModel): Boolean {
            return oldItem.path == newItem.path
        }

        override fun areContentsTheSame(oldItem: FileModel, newItem: FileModel): Boolean {
            // This is important: areContentsTheSame should also account for selection state
            // but since selection state is external, we handle it in updateData with ArrayList(newList)
            // or we could wrap FileModel in a UI model that includes isSelected.
            return oldItem.name == newItem.name && 
                   oldItem.size == newItem.size && 
                   oldItem.dateModified == newItem.dateModified
        }
    }
}
