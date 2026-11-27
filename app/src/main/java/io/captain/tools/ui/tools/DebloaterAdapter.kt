package io.captain.tools.ui.tools

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.captain.tools.R
import io.captain.tools.databinding.ItemDebloatAppBinding
import io.captain.tools.model.DebloatAppModel
import io.captain.tools.util.IconHelper

import android.content.Intent
import android.net.Uri

class DebloaterAdapter(private val onToggle: (String) -> Unit) : 
    ListAdapter<DebloatAppModel, DebloaterAdapter.ViewHolder>(DiffCallback()) {


    private val expandedItems = mutableSetOf<String>()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(ItemDebloatAppBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemDebloatAppBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: DebloatAppModel) {
            val context = binding.root.context
            val isExpanded = expandedItems.contains(item.packageName)
            
            binding.tvLabel.text = item.officialLabel ?: item.label
            binding.tvPackage.text = item.packageName
            binding.tvDescription.text = item.description ?: "No description available for this app."
            
            // Handle expansion
            binding.tvDescription.maxLines = if (isExpanded) 50 else 2
            binding.layoutExpanded.visibility = if (isExpanded) View.VISIBLE else View.GONE
            binding.ivExpand.rotation = if (isExpanded) 90f else 0f

            if (item.warning != null) {
                binding.tvWarning.text = item.warning
            } else {
                binding.tvWarning.visibility = View.GONE
            }

            if (item.suggestions != null) {
                binding.tvSuggestions.visibility = View.VISIBLE
                binding.tvSuggestions.text = context.getString(R.string.suggested_alt_fmt, item.suggestions)
            } else {
                binding.tvSuggestions.visibility = View.GONE
            }

            if (item.webLinks.isNotEmpty()) {
                binding.btnLearnMore.visibility = View.VISIBLE
                binding.btnLearnMore.setOnClickListener {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(item.webLinks.first()))
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        io.captain.tools.util.ZLog.e("DebloaterAdapter: Failed to open web link", e)
                    }
                }
            } else {
                binding.btnLearnMore.visibility = View.GONE
            }

            binding.tvType.text = item.type?.uppercase() ?: "MISC"

            
            IconHelper.loadIcon(item.packageName, binding.ivIcon)

            binding.cbSelect.setOnCheckedChangeListener(null)
            binding.cbSelect.isChecked = item.isSelected
            binding.cbSelect.setOnCheckedChangeListener { _, _ -> onToggle(item.packageName) }

            val (safetyText, safetyColor) = when (item.removal) {
                "safe", "delete" -> Pair(context.getString(R.string.safe_to_delete), R.color.success)
                "caution" -> Pair(context.getString(R.string.caution_removal), R.color.warning)
                "unsafe" -> Pair(context.getString(R.string.unsafe_removal), R.color.error)
                "replace" -> Pair(context.getString(R.string.replace_with_alt), R.color.warning)
                else -> Pair(context.getString(R.string.unknown), R.color.text_hint)
            }
            
            binding.tvSafetyTag.text = safetyText
            binding.tvSafetyTag.setTextColor(ContextCompat.getColor(context, safetyColor))
            
            // Professional stroke based on safety
            binding.root.strokeWidth = 4 
            binding.root.strokeColor = ContextCompat.getColor(context, safetyColor)
            
            // Click to toggle selection normally, but we'll use a specific logic for expansion
            binding.root.setOnClickListener { 
                binding.cbSelect.toggle()
            }
            
            binding.ivExpand.setOnClickListener {
                toggleExpansion(item, isExpanded)
            }
            
            binding.layoutTitleArea.setOnClickListener {
                toggleExpansion(item, isExpanded)
            }
        }

        private fun toggleExpansion(item: DebloatAppModel, isExpanded: Boolean) {
            if (isExpanded) expandedItems.remove(item.packageName) 
            else expandedItems.add(item.packageName)
            notifyItemChanged(bindingAdapterPosition)
        }
    }



    class DiffCallback : DiffUtil.ItemCallback<DebloatAppModel>() {
        override fun areItemsTheSame(oldItem: DebloatAppModel, newItem: DebloatAppModel) = oldItem.packageName == newItem.packageName
        override fun areContentsTheSame(oldItem: DebloatAppModel, newItem: DebloatAppModel) = oldItem == newItem
    }
}
