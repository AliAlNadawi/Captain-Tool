package io.captain.tools.ui.vault

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import io.captain.tools.R
import io.captain.tools.core.security.VaultManager
import io.captain.tools.databinding.ItemVaultFileBinding
import io.captain.tools.util.IconHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VaultAdapter(
    private val vaultManager: VaultManager,
    private var items: List<VaultManager.VaultItem>,
    private val onItemClick: (VaultManager.VaultItem) -> Unit,
    private val onSelectionChanged: (Int) -> Unit
) : RecyclerView.Adapter<VaultAdapter.ViewHolder>() {

    companion object {
        private const val TYPE_LIST = 0
        private const val TYPE_GRID = 1
    }

    var isGridView: Boolean = false
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    private val selectedIds = mutableSetOf<String>()
    var isSelectionMode: Boolean = false
        private set

    inner class ViewHolder(private val binding: ItemVaultFileBinding) : RecyclerView.ViewHolder(binding.root) {
        
        fun bind(item: VaultManager.VaultItem) {
            binding.fileName.text = item.originalName
            binding.fileInfo.text = String.format("%s • %s", formatSize(item.size), formatDate(item.timestamp))
            
            // Shared Element Transition Name
            binding.fileIcon.transitionName = "vault_item_${item.id}"
            
            val defaultIcon = IconHelper.getVaultItemIcon(item)
            
            // Selection UI
            binding.checkBox.visibility = if (isSelectionMode) android.view.View.VISIBLE else android.view.View.GONE
            binding.checkBox.isChecked = selectedIds.contains(item.id)
            binding.root.isActivated = selectedIds.contains(item.id)

            if (!item.isFolder && isImage(item.originalName)) {
                try {
                    val stream = vaultManager.getDecryptedInputStream(item)
                    // Efficiently load from stream without reading all bytes into memory first
                    Glide.with(binding.fileIcon.context)
                        .load(stream.readBytes()) // Glide still needs bytes or a File
                        .placeholder(defaultIcon)
                        .error(defaultIcon)
                        .centerCrop()
                        .into(binding.fileIcon)
                    stream.close()
                } catch (e: Exception) {
                    binding.fileIcon.setImageResource(defaultIcon)
                }
            } else {
                binding.fileIcon.setImageResource(defaultIcon)
            }

            binding.root.setOnClickListener {
                if (isSelectionMode) {
                    toggleSelection(item.id)
                } else {
                    onItemClick(item)
                }
            }

            binding.root.setOnLongClickListener {
                if (!isSelectionMode) {
                    enterSelectionMode(item.id)
                }
                true
            }

            binding.checkBox.setOnClickListener {
                toggleSelection(item.id)
            }
        }
    }

    private fun enterSelectionMode(firstId: String) {
        isSelectionMode = true
        selectedIds.add(firstId)
        notifyDataSetChanged()
        onSelectionChanged(selectedIds.size)
    }

    fun toggleSelection(id: String) {
        if (selectedIds.contains(id)) {
            selectedIds.remove(id)
        } else {
            selectedIds.add(id)
        }
        
        if (selectedIds.isEmpty()) {
            exitSelectionMode()
        } else {
            notifyDataSetChanged()
            onSelectionChanged(selectedIds.size)
        }
    }

    fun exitSelectionMode() {
        isSelectionMode = false
        selectedIds.clear()
        notifyDataSetChanged()
        onSelectionChanged(0)
    }

    fun getSelectedItems(): List<VaultManager.VaultItem> {
        return items.filter { selectedIds.contains(it.id) }
    }

    override fun getItemViewType(position: Int): Int {
        return if (isGridView) TYPE_GRID else TYPE_LIST
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val view = if (viewType == TYPE_GRID) {
            inflater.inflate(R.layout.item_vault_file_grid, parent, false)
        } else {
            inflater.inflate(R.layout.item_vault_file, parent, false)
        }
        val binding = ItemVaultFileBinding.bind(view)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    fun getItemIdForItem(item: VaultManager.VaultItem): Long {
        return items.indexOf(item).toLong()
    }

    fun updateItems(newItems: List<VaultManager.VaultItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    fun getItems(): List<VaultManager.VaultItem> = items

    private fun formatSize(size: Long): String {
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var s = size.toDouble()
        var unitIndex = 0
        while (s >= 1024 && unitIndex < units.size - 1) {
            s /= 1024
            unitIndex++
        }
        return String.format(Locale.getDefault(), "%.1f %s", s, units[unitIndex])
    }

    private fun formatDate(timestamp: Long): String {
        val sdf = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    private fun isImage(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || 
               lower.endsWith(".webp") || lower.endsWith(".bmp")
    }
}
