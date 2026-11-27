package io.captain.tools.ui.tools.cleaner

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import io.captain.tools.R
import io.captain.tools.databinding.ActivityJunkDetailBinding
import io.captain.tools.databinding.ItemJunkBinding
import io.captain.tools.ui.tools.cleaner.model.JunkItem
import io.captain.tools.ui.tools.cleaner.model.JunkType
import io.captain.tools.util.isDataOrObb
import kotlinx.coroutines.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class JunkDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityJunkDetailBinding
    private lateinit var adapter: DetailAdapter

    companion object {
        var tempItems: List<JunkItem> = emptyList()
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_TYPE = "extra_type"

        fun start(context: Context, title: String, type: JunkType, items: List<JunkItem>) {
            tempItems = items
            val intent = Intent(context, JunkDetailActivity::class.java).apply {
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_TYPE, type.name)
            }
            context.startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityJunkDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setupToolbar()
        setupRecyclerView()
        updateSummary()
        
        binding.btnDelete.setOnClickListener { executeDeletion() }
    }

    private fun setupToolbar() {
        binding.toolbar.title = intent.getStringExtra(EXTRA_TITLE)
        binding.toolbar.setNavigationOnClickListener { finish() }
        
        binding.cbSelectAll.isChecked = tempItems.all { it.isSelected }
        binding.cbSelectAll.setOnCheckedChangeListener { _, isChecked ->
            tempItems.forEach { it.isSelected = isChecked }
            adapter.notifyDataSetChanged()
            updateSummary()
        }
    }

    private fun setupRecyclerView() {
        adapter = DetailAdapter(tempItems) {
            updateSummary()
            binding.cbSelectAll.setOnCheckedChangeListener(null)
            binding.cbSelectAll.isChecked = tempItems.all { it.isSelected }
            binding.cbSelectAll.setOnCheckedChangeListener { _, isChecked ->
                tempItems.forEach { it.isSelected = isChecked }
                adapter.notifyDataSetChanged()
                updateSummary()
            }
        }
        binding.rvDetails.layoutManager = LinearLayoutManager(this)
        binding.rvDetails.adapter = adapter
    }

    private fun updateSummary() {
        val selected = tempItems.filter { it.isSelected }
        val size = selected.sumOf { it.size }
        binding.tvSelectionSummary.text = getString(R.string.items_selected, selected.size) + " (${io.captain.tools.util.FormatterUtils.formatFileSize(size)})"
        binding.btnDelete.isEnabled = selected.isNotEmpty()
    }

    private fun executeDeletion() {
        val selectedItems = tempItems.filter { it.isSelected }
        if (selectedItems.isEmpty()) return

        lifecycleScope.launch(Dispatchers.IO) {
            var totalFreed = 0L
            val deletedItems = mutableListOf<JunkItem>()

            selectedItems.forEach { item ->
                try {
                    if (deleteRecursive(item.file)) {
                        item.isDeleted = true
                        totalFreed += item.size
                        deletedItems.add(item)
                    }
                } catch (e: Exception) { }
            }

            withContext(Dispatchers.Main) {
                tempItems = tempItems.filter { it !in deletedItems }
                adapter.updateItems(tempItems)
                updateSummary()

                Toast.makeText(
                    this@JunkDetailActivity,
                    getString(R.string.junk_deleted_fmt, deletedItems.size, io.captain.tools.util.FormatterUtils.formatFileSize(totalFreed)),
                    Toast.LENGTH_SHORT
                ).show()

                if (tempItems.isEmpty()) finish()
            }
        }
    }

    private fun deleteRecursive(file: File): Boolean {
        if (file.isDirectory) file.listFiles()?.forEach { deleteRecursive(it) }
        return file.delete()
    }

    inner class DetailAdapter(
        private var items: List<JunkItem>,
        private val onSelectionChanged: () -> Unit
    ) : RecyclerView.Adapter<DetailAdapter.ViewHolder>() {

        fun updateItems(newItems: List<JunkItem>) {
            items = newItems
            notifyDataSetChanged()
        }

        inner class ViewHolder(val b: ItemJunkBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(ItemJunkBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            val context = holder.b.root.context
            with(holder.b) {
                tvName.text = item.name
                tvPath.text = item.path
                tvSize.text = io.captain.tools.util.FormatterUtils.formatFileSize(item.size)
                
                tvTypeTag.visibility = android.view.View.GONE
                
                val file = item.file
                val ext = file.extension.lowercase()
                val isImage = ext in listOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
                val isVideo = ext in listOf("mp4", "mkv", "mov", "avi", "3gp", "webm")
                val isApk = ext == "apk"

                // Reset to default generic state
                ivTypeIcon.tag = file.absolutePath
                ivTypeIcon.setPadding(dpToPx(context, 8), dpToPx(context, 8), dpToPx(context, 8), dpToPx(context, 8))
                ivTypeIcon.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.colorAccent))

                when {
                    isImage || isVideo -> {
                        ivTypeIcon.setPadding(0, 0, 0, 0)
                        ivTypeIcon.imageTintList = null
                        Glide.with(context)
                            .load(file)
                            .centerCrop()
                            .placeholder(R.drawable.ic_refresh)
                            .into(ivTypeIcon)
                    }
                    isApk -> {
                        ivTypeIcon.setPadding(0, 0, 0, 0)
                        ivTypeIcon.imageTintList = null
                        ivTypeIcon.setImageResource(R.drawable.ic_apk)
                        loadApkIcon(file, ivTypeIcon)
                    }
                    else -> {
                        ivTypeIcon.setImageResource(when (item.type) {
                            JunkType.OLD_APK -> R.drawable.ic_apk
                            JunkType.LARGE_FILE -> R.drawable.ic_storage
                            JunkType.DUPLICATE -> R.drawable.ic_copy
                            JunkType.WHATSAPP -> R.drawable.ic_refresh // Should be specialized if icon exists
                            JunkType.TELEGRAM -> R.drawable.ic_refresh
                            else -> R.drawable.ic_refresh
                        })
                    }
                }

                checkBox.setOnCheckedChangeListener(null)
                checkBox.isChecked = item.isSelected
                checkBox.setOnCheckedChangeListener { _, isChecked ->
                    item.isSelected = isChecked
                    onSelectionChanged()
                }
                
                root.setOnClickListener { checkBox.toggle() }
            }
        }

        private fun loadApkIcon(file: File, imageView: android.widget.ImageView) {
            val path = file.absolutePath
            val context = imageView.context
            
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val pm = context.packageManager
                    val info = pm.getPackageArchiveInfo(path, 0)
                    if (info?.applicationInfo != null) {
                        info.applicationInfo!!.sourceDir = path
                        info.applicationInfo!!.publicSourceDir = path
                        val icon = info.applicationInfo!!.loadIcon(pm)
                        withContext(Dispatchers.Main) {
                            if (imageView.tag == path) {
                                imageView.setImageDrawable(icon)
                            }
                        }
                    }
                } catch (e: Exception) {
                    // Fallback to default icon on error
                    withContext(Dispatchers.Main) {
                        if (imageView.tag == path) {
                            imageView.setImageResource(R.drawable.ic_apk)
                            imageView.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.colorAccent))
                            imageView.setPadding(dpToPx(context, 8), dpToPx(context, 8), dpToPx(context, 8), dpToPx(context, 8))
                        }
                    }
                }
            }
        }

        private fun dpToPx(context: Context, dp: Int): Int {
            return Math.round(dp * context.resources.displayMetrics.density)
        }

        override fun getItemCount() = items.size
    }
}
