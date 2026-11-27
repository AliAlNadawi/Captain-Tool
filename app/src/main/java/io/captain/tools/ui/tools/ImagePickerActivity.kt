package io.captain.tools.ui.tools

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivityImagePickerBinding
import io.captain.tools.util.PermissionHelper
import java.io.File

class ImagePickerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityImagePickerBinding
    private val allImages = mutableListOf<ImageItem>()
    private val selectedImages = mutableListOf<Uri>()
    private val albums = mutableListOf<AlbumItem>()
    
    private var currentAlbumId: String? = null
    
    private lateinit var gridAdapter: ImageGridAdapter
    private lateinit var previewAdapter: PreviewAdapter

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        // In Android 14+, any granted permission from the requested set is enough to start loading
        if (results.values.any { it }) {
            loadImages()
        } else {
            Toast.makeText(this, R.string.permission_denied, Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityImagePickerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.appBarLayout) { view, insets ->
            val statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            view.updatePadding(top = statusBars.top)
            insets
        }

        setupUI()
        checkPermissions()
    }

    private fun checkPermissions() {
        val permissions = mutableListOf<String>()
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Android 14+ support for partial access
            permissions.add(Manifest.permission.READ_MEDIA_IMAGES)
            permissions.add(Manifest.permission.READ_MEDIA_VIDEO)
            permissions.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.READ_MEDIA_IMAGES)
            permissions.add(Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

        val hasAny = permissions.any {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }

        if (hasAny) {
            loadImages()
        } else {
            PermissionHelper.requestWithRationale(this, R.string.rationale_storage, onCancel = { finish() }) {
                permissionLauncher.launch(permissions.toTypedArray())
            }
        }
    }

    private fun setupUI() {
        binding.toolbar.setNavigationOnClickListener { finish() }

        gridAdapter = ImageGridAdapter()
        binding.rvImageGrid.layoutManager = GridLayoutManager(this, 3)
        binding.rvImageGrid.adapter = gridAdapter

        previewAdapter = PreviewAdapter()
        binding.rvSelectedPreview.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.rvSelectedPreview.adapter = previewAdapter

        binding.btnImport.setOnClickListener {
            if (selectedImages.isNotEmpty()) {
                val result = Intent()
                val paths = selectedImages.map { it.toString() }
                result.putStringArrayListExtra("selectedPaths", ArrayList(paths))
                setResult(Activity.RESULT_OK, result)
                finish()
            }
        }

        binding.btnAlbumSelector.setOnClickListener { showAlbumPopup() }

        updateUI()
    }

    private fun loadImages() {
        TaskScheduler.submit(object : TaskScheduler.Task("Load Images", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                val projection = mutableListOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DATE_ADDED
                )
                
                // BUCKET columns are API 29+ or might not be available on some modified systems
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    projection.add(MediaStore.Images.Media.BUCKET_ID)
                    projection.add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                }

                val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"
                
                val albumMap = mutableMapOf<String, AlbumItem>()
                val items = mutableListOf<ImageItem>()

                try {
                    contentResolver.query(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        projection.toTypedArray(),
                        null,
                        null,
                        sortOrder
                    )?.use { cursor ->
                        val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                        val bucketIdColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_ID) else -1
                        val bucketNameColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME) else -1
                        
                        while (cursor.moveToNext()) {
                            val id = cursor.getLong(idColumn)
                            val bId = if (bucketIdColumn != -1) cursor.getString(bucketIdColumn) ?: "0" else "0"
                            val bName = if (bucketNameColumn != -1) cursor.getString(bucketNameColumn) ?: "Other" else "Other"
                            
                            val contentUri = ContentUris.withAppendedId(
                                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                id
                            )
                            
                            items.add(ImageItem(contentUri, bId))
                            
                            if (!albumMap.containsKey(bId)) {
                                albumMap[bId] = AlbumItem(bId, bName)
                            }
                        }
                    }
                } catch (e: Exception) {
                    io.captain.tools.util.ZLog.e("ImagePickerActivity: Failed querying image media", e)
                }
                
                TaskScheduler.runOnMain {
                    allImages.clear()
                    allImages.addAll(items)
                    
                    albums.clear()
                    albums.add(AlbumItem(null, getString(R.string.all_images)))
                    albums.addAll(albumMap.values.sortedBy { it.name })
                    
                    if (allImages.isEmpty()) {
                        Toast.makeText(this@ImagePickerActivity, R.string.no_results_found, Toast.LENGTH_SHORT).show()
                    }
                    
                    filterImages()
                }
            }
        })
    }

    private fun filterImages() {
        gridAdapter.updateItems(if (currentAlbumId == null) allImages else allImages.filter { it.albumId == currentAlbumId })
    }

    private fun showAlbumPopup() {
        if (albums.isEmpty()) return
        val popup = PopupMenu(this, binding.btnAlbumSelector)
        albums.forEachIndexed { index, album ->
            popup.menu.add(0, index, index, album.name)
        }
        
        popup.setOnMenuItemClickListener { menuItem ->
            val album = albums[menuItem.itemId]
            currentAlbumId = album.id
            binding.tvAlbumName.text = album.name
            filterImages()
            true
        }
        popup.show()
    }

    private fun updateUI() {
        binding.btnImport.text = getString(R.string.import_count, selectedImages.size)
        binding.btnImport.isEnabled = selectedImages.isNotEmpty()
        binding.rvSelectedPreview.visibility = if (selectedImages.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun toggleSelection(uri: Uri) {
        if (selectedImages.contains(uri)) {
            selectedImages.remove(uri)
        } else {
            selectedImages.add(uri)
        }
        gridAdapter.notifyDataSetChanged()
        previewAdapter.notifyDataSetChanged()
        updateUI()
    }

    data class ImageItem(val uri: Uri, val albumId: String)
    data class AlbumItem(val id: String?, val name: String)

    inner class ImageGridAdapter : RecyclerView.Adapter<ImageGridAdapter.ViewHolder>() {
        
        private var items = emptyList<ImageItem>()

        fun updateItems(newItems: List<ImageItem>) {
            this.items = newItems
            notifyDataSetChanged()
        }

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val ivImage: ImageView = view.findViewById(R.id.ivPickerImage)
            val vOverlay: View = view.findViewById(R.id.vSelectionOverlay)
            val vBorder: View = view.findViewById(R.id.vBorder)
            val tvNumber: TextView = view.findViewById(R.id.tvSelectionNumber)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_picker_image, parent, false))
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            val uri = item.uri
            Glide.with(this@ImagePickerActivity).load(uri).centerCrop().into(holder.ivImage)
            
            val selectedIndex = selectedImages.indexOf(uri)
            if (selectedIndex != -1) {
                holder.vOverlay.visibility = View.VISIBLE
                holder.vBorder.visibility = View.VISIBLE
                holder.tvNumber.visibility = View.VISIBLE
                holder.tvNumber.text = (selectedIndex + 1).toString()
            } else {
                holder.vOverlay.visibility = View.GONE
                holder.vBorder.visibility = View.GONE
                holder.tvNumber.visibility = View.GONE
            }

            holder.itemView.setOnClickListener { toggleSelection(uri) }
        }

        override fun getItemCount() = items.size
    }

    inner class PreviewAdapter : RecyclerView.Adapter<PreviewAdapter.ViewHolder>() {
        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val ivPreview: ImageView = view.findViewById(R.id.ivSelectedPreview)
            val btnRemove: View = view.findViewById(R.id.btnRemoveSelected)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_selected_preview, parent, false))
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val uri = selectedImages[position]
            Glide.with(this@ImagePickerActivity).load(uri).centerCrop().into(holder.ivPreview)
            holder.btnRemove.setOnClickListener { toggleSelection(uri) }
        }

        override fun getItemCount() = selectedImages.size
    }
}
