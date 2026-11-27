package io.captain.tools.ui.tools.cleaner

import android.app.Activity
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import io.captain.tools.R
import io.captain.tools.databinding.ActivityStudioDetailBinding
import io.captain.tools.databinding.ItemMediaCardBinding
import io.captain.tools.databinding.ItemMediaHeaderBinding
import io.captain.tools.util.TrashManager
import io.captain.tools.util.showModernAlertInternal
import io.captain.tools.model.FileModel
import io.captain.tools.util.FormatterUtils
import java.io.File

class StudioDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStudioDetailBinding
    private val displayList = mutableListOf<DisplayItem>()
    
    private val deleteLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            handleDeleteSuccess()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityStudioDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val title = intent.getStringExtra("title") ?: getString(R.string.preview)
        val paths = intent.getStringArrayListExtra("paths") ?: arrayListOf()
        val recommendedPaths = intent.getStringArrayListExtra("recommended_paths") ?: arrayListOf()
        val isVideo = intent.getBooleanExtra("isVideo", false)
        
        val headers = intent.getStringArrayListExtra("headers")
        val headerIndices = intent.getIntegerArrayListExtra("header_indices")

        binding.toolbar.title = title
        binding.toolbar.setNavigationOnClickListener { finish() }

        if (title == getString(R.string.similar_photos_title)) {
            binding.btnSelectBest.visibility = android.view.View.VISIBLE
        }

        if (headers != null && headerIndices != null && headers.size == headerIndices.size) {
            // Grouped with headers
            var pathIdx = 0
            for (i in headers.indices) {
                displayList.add(DisplayItem.Header(headers[i]))
                val nextHeaderStart = if (i + 1 < headerIndices.size) headerIndices[i + 1] else paths.size
                val countInGroup = nextHeaderStart - headerIndices[i]
                
                repeat(countInGroup) {
                    if (pathIdx < paths.size) {
                        val path = paths[pathIdx++]
                        val file = File(path)
                        displayList.add(DisplayItem.Media(MediaItem(file, isVideo, isSelected = true, isRecommended = false)))
                    }
                }
            }
        } else {
            // Flat list
            paths.forEach { path ->
                val file = File(path)
                val isRecommended = recommendedPaths.contains(path)
                displayList.add(DisplayItem.Media(MediaItem(file, isVideo, isSelected = !isRecommended, isRecommended = isRecommended)))
            }
        }

        setupRecyclerView()
        setupSelectionControls()
        binding.btnDelete.setOnClickListener { executeDelete() }

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
    }

    private fun setupRecyclerView() {
        val layoutManager = GridLayoutManager(this, 3)
        layoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                return if (displayList[position] is DisplayItem.Header) 3 else 1
            }
        }
        binding.rvMedia.layoutManager = layoutManager
        binding.rvMedia.adapter = MediaAdapter(displayList)
    }

    private fun setupSelectionControls() {
        binding.cbSelectAll.setOnClickListener {
            val isChecked = binding.cbSelectAll.isChecked
            displayList.forEach { 
                if (it is DisplayItem.Media) it.item.isSelected = isChecked
            }
            binding.rvMedia.adapter?.notifyDataSetChanged()
            updateDeleteButton()
        }

        binding.btnSelectBest.setOnClickListener {
            displayList.forEach {
                if (it is DisplayItem.Media) {
                    // Smart Selection: Select all except the recommended ones
                    it.item.isSelected = !it.item.isRecommended
                }
            }
            binding.rvMedia.adapter?.notifyDataSetChanged()
            updateSelectAllState()
            updateDeleteButton()
        }
        
        updateDeleteButton()
        updateSelectAllState()
    }

    private fun updateSelectAllState() {
        val mediaItems = displayList.filterIsInstance<DisplayItem.Media>()
        if (mediaItems.isEmpty()) return
        
        val allSelected = mediaItems.all { it.item.isSelected }
        binding.cbSelectAll.setOnCheckedChangeListener(null)
        binding.cbSelectAll.isChecked = allSelected
        binding.cbSelectAll.text = if (allSelected) getString(R.string.menu_deselect_all) else getString(R.string.menu_select_all)
    }

    private fun updateDeleteButton() {
        val selectedCount = displayList.filterIsInstance<DisplayItem.Media>().count { it.item.isSelected }
        binding.btnDelete.text = if (selectedCount > 0) {
            "${getString(R.string.delete)} ($selectedCount)"
        } else {
            getString(R.string.delete_selected)
        }
        binding.btnDelete.isEnabled = selectedCount > 0
    }

    private fun executeDelete() {
        val selectedMedia = displayList.filterIsInstance<DisplayItem.Media>().filter { it.item.isSelected }
        if (selectedMedia.isEmpty()) {
            Toast.makeText(this, R.string.select_files_first, Toast.LENGTH_SHORT).show()
            return
        }

        showModernAlertInternal(
            titleRes = R.string.delete_confirm_title,
            msg = getString(R.string.delete_confirm_desc, selectedMedia.size),
            posRes = R.string.move_to_trash,
            negRes = R.string.cancel,
            neuRes = R.string.delete_permanently,
            onPos = {
                // Move to Trash
                val fileModels = selectedMedia.map { 
                    FileModel(it.item.file)
                }
                TrashManager.moveToTrash(this, fileModels)
                Toast.makeText(this, R.string.trash_move_success, Toast.LENGTH_SHORT).show()
                
                // Remove from UI
                val iterator = displayList.iterator()
                while (iterator.hasNext()) {
                    val dItem = iterator.next()
                    if (dItem is DisplayItem.Media && dItem.item.isSelected) {
                        iterator.remove()
                    }
                }
                cleanupEmptyHeaders()
                binding.rvMedia.adapter?.notifyDataSetChanged()
                updateDeleteButton()
                updateSelectAllState()
                setResult(Activity.RESULT_OK)
                if (displayList.none { it is DisplayItem.Media }) finish()
            },
            onNeu = {
                // Permanent Delete
                performPermanentDelete(selectedMedia)
            }
        )
    }

    private fun performPermanentDelete(selectedMedia: List<DisplayItem.Media>) {
        val uris = selectedMedia.mapNotNull { item ->
            getUriForFile(item.item.file, item.item.isVideo)
        }

        if (uris.isEmpty()) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val pendingIntent = MediaStore.createDeleteRequest(contentResolver, uris)
            val request = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
            deleteLauncher.launch(request)
        } else {
            var deletedCount = 0
            val iterator = displayList.iterator()
            while (iterator.hasNext()) {
                val dItem = iterator.next()
                if (dItem is DisplayItem.Media && dItem.item.isSelected) {
                    try {
                        val uri = getUriForFile(dItem.item.file, dItem.item.isVideo)
                        if (uri != null) {
                            val deletedRows = contentResolver.delete(uri, null, null)
                            if (deletedRows > 0 || dItem.item.file.delete()) {
                                deletedCount++
                                iterator.remove()
                            }
                        }
                    } catch (e: Exception) {
                        if (dItem.item.file.delete()) {
                            deletedCount++
                            iterator.remove()
                        }
                    }
                }
            }
            cleanupEmptyHeaders()
            binding.rvMedia.adapter?.notifyDataSetChanged()
            updateDeleteButton()
            updateSelectAllState()
            Toast.makeText(this, getString(R.string.files_deleted_fmt, deletedCount), Toast.LENGTH_SHORT).show()
            setResult(Activity.RESULT_OK)
            if (displayList.none { it is DisplayItem.Media }) finish()
        }
    }

    private fun handleDeleteSuccess() {
        val iterator = displayList.iterator()
        var deletedCount = 0
        while (iterator.hasNext()) {
            val dItem = iterator.next()
            if (dItem is DisplayItem.Media && dItem.item.isSelected && !dItem.item.file.exists()) {
                iterator.remove()
                deletedCount++
            }
        }
        cleanupEmptyHeaders()
        binding.rvMedia.adapter?.notifyDataSetChanged()
        updateDeleteButton()
        updateSelectAllState()
        Toast.makeText(this, getString(R.string.files_deleted_fmt, deletedCount), Toast.LENGTH_SHORT).show()
        setResult(Activity.RESULT_OK)
        if (displayList.none { it is DisplayItem.Media }) finish()
    }
    
    private fun cleanupEmptyHeaders() {
        val iterator = displayList.iterator()
        var currentHeaderIdx = -1
        var hasMedia = false
        
        val toRemove = mutableListOf<Int>()
        
        for (i in displayList.indices) {
            val item = displayList[i]
            if (item is DisplayItem.Header) {
                if (currentHeaderIdx != -1 && !hasMedia) {
                    toRemove.add(currentHeaderIdx)
                }
                currentHeaderIdx = i
                hasMedia = false
            } else {
                hasMedia = true
            }
        }
        if (currentHeaderIdx != -1 && !hasMedia) {
            toRemove.add(currentHeaderIdx)
        }
        
        for (idx in toRemove.reversed()) {
            displayList.removeAt(idx)
        }
    }

    private fun getUriForFile(file: File, isVideo: Boolean): Uri? {
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val uri = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val selection = "${MediaStore.MediaColumns.DATA} = ?"
        val selectionArgs = arrayOf(file.absolutePath)

        contentResolver.query(uri, projection, selection, selectionArgs, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                return Uri.withAppendedPath(uri, id.toString())
            }
        }
        return null
    }

    private fun formatSize(size: Long): String {
        return FormatterUtils.formatFileSize(size)
    }

    data class MediaItem(val file: File, val isVideo: Boolean, var isSelected: Boolean = true, var isRecommended: Boolean = false)
    
    sealed class DisplayItem {
        data class Header(val title: String) : DisplayItem()
        data class Media(val item: MediaItem) : DisplayItem()
    }

    inner class MediaAdapter(private val items: List<DisplayItem>) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val TYPE_HEADER = 0
        private val TYPE_MEDIA = 1

        override fun getItemViewType(position: Int): Int {
            return if (items[position] is DisplayItem.Header) TYPE_HEADER else TYPE_MEDIA
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return if (viewType == TYPE_HEADER) {
                HeaderViewHolder(ItemMediaHeaderBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            } else {
                MediaViewHolder(ItemMediaCardBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val item = items[position]) {
                is DisplayItem.Header -> (holder as HeaderViewHolder).bind(item)
                is DisplayItem.Media -> (holder as MediaViewHolder).bind(item.item)
            }
        }

        override fun getItemCount() = items.size

        inner class HeaderViewHolder(val b: ItemMediaHeaderBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(header: DisplayItem.Header) {
                b.tvHeaderTitle.text = header.title
            }
        }

        inner class MediaViewHolder(val b: ItemMediaCardBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(item: MediaItem) {
                Glide.with(this@StudioDetailActivity)
                    .load(item.file)
                    .centerCrop()
                    .into(b.ivThumbnail)

                b.tvMediaSize.text = formatSize(item.file.length())
                
                b.cbSelect.setOnCheckedChangeListener(null)
                b.cbSelect.isChecked = item.isSelected

                b.ivVideoBadge.visibility = if (item.isVideo) android.view.View.VISIBLE else android.view.View.GONE
                b.tvRecommended.visibility = if (item.isRecommended) android.view.View.VISIBLE else android.view.View.GONE

                b.cbSelect.setOnCheckedChangeListener { _, isChecked ->
                    item.isSelected = isChecked
                    updateSelectAllState()
                    updateDeleteButton()
                }
                
                b.root.setOnClickListener {
                    b.cbSelect.isChecked = !b.cbSelect.isChecked
                }
            }
        }
    }
}
