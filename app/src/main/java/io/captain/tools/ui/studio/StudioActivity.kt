package io.captain.tools.ui.studio

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.util.LruCache
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.widget.ViewPager2
import dagger.hilt.android.AndroidEntryPoint
import io.captain.tools.R
import io.captain.tools.core.security.VaultManager
import io.captain.tools.data.repository.FileRepository
import io.captain.tools.databinding.ActivityStudioBinding
import io.captain.tools.model.FileModel
import io.captain.tools.ui.adapter.StudioPagerAdapter
import io.captain.tools.ui.common.ExplorerActivity
import io.captain.tools.ui.dialog.AlertProgress
import io.captain.tools.ui.main.FileFragment
import io.captain.tools.ui.tools.CropActivity
import io.captain.tools.ui.tools.cleaner.StudioCleanerActivity
import io.captain.tools.util.FormatterUtils
import io.captain.tools.util.MediaSyncManager
import io.captain.tools.util.SettingsManager
import io.captain.tools.util.ZLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

@AndroidEntryPoint
class StudioActivity : AppCompatActivity(), FileFragment.FilePaneHost {

    private lateinit var binding: ActivityStudioBinding
    private lateinit var viewModel: StudioViewModel
    private val fileRepository by lazy { FileRepository() }

    private var currentAction: String? = null
    private var editingOriginalPath: String? = null

    private val pickerLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val destPath = result.data?.getStringExtra("selected_path") ?: return@registerForActivityResult
            executeAction(destPath)
        }
    }

    private val cropLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val croppedUriStr = result.data?.getStringExtra("croppedUri") ?: return@registerForActivityResult
            val originalPath = editingOriginalPath ?: return@registerForActivityResult
            handleCroppedImageResult(Uri.parse(croppedUriStr), originalPath)
        }
        editingOriginalPath = null
    }

    private lateinit var iconCacheDir: File
    private lateinit var settingsManager: SettingsManager
    private val studioThumbnailExecutor: ExecutorService by lazy { Executors.newFixedThreadPool(1) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityStudioBinding.inflate(layoutInflater)
        setContentView(binding.root)

        viewModel = ViewModelProvider(this)[StudioViewModel::class.java]

        iconCacheDir = File(cacheDir, "studio_icon_cache").apply { if (!exists()) mkdirs() }
        settingsManager = SettingsManager(this)

        setupViewPager()
        setupToolbar()
        setupSearchBar()
        setupCapsuleTabs()
        setupBottomBar()
        setupFabToggle()
        setupSmartClean()
        observeViewModel()
        setupBackNavigation()

        updatePermissionOverlay()

        if (checkPermission()) {
            if (viewModel.images.value == null) {
                viewModel.loadMedia()
            }
        }
    }

    private fun updatePermissionOverlay() {
        val hasAccess = checkPermission()
        val overlay = findViewById<View>(R.id.studioPermissionOverlayLayout)

        if (hasAccess) {
            overlay?.visibility = View.GONE
        } else {
            overlay?.visibility = View.VISIBLE
            findViewById<View>(R.id.btnGrantStudioOverlay)?.setOnClickListener {
                requestPermission()
            }
        }
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        binding.toolbar.setNavigationOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        binding.btnSort.setOnClickListener { showSortMenu() }
        binding.btnSelectAll.setOnClickListener {
            val isImages = binding.viewPager.currentItem == 0
            viewModel.selectAll(isImages)
        }
        binding.btnSearch.setOnClickListener {
            toggleSearchBar()
        }
    }

    private fun setupSearchBar() {
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                viewModel.setSearchQuery(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.btnClearSearch.setOnClickListener {
            if (binding.etSearch.text.isNotEmpty()) {
                binding.etSearch.setText("")
            } else {
                toggleSearchBar(forceClose = true)
            }
        }
    }

    private fun toggleSearchBar(forceClose: Boolean = false) {
        val shouldShow = !forceClose && binding.searchContainer.visibility != View.VISIBLE
        if (shouldShow) {
            binding.searchContainer.visibility = View.VISIBLE
            binding.etSearch.requestFocus()
        } else {
            binding.etSearch.setText("")
            binding.searchContainer.visibility = View.GONE
            viewModel.setSearchQuery("")
        }
    }

    private fun showSortMenu() {
        val popup = PopupMenu(this, binding.btnSort)
        popup.menu.add(0, 1, 0, getString(R.string.sort_newest))
        popup.menu.add(0, 2, 1, getString(R.string.sort_oldest))
        popup.menu.add(0, 3, 2, getString(R.string.sort_largest))
        popup.menu.add(0, 4, 3, getString(R.string.sort_smallest))
        popup.menu.add(0, 5, 4, getString(R.string.sort_name))
        popup.menu.add(0, 6, 5, getString(R.string.menu_select_all))

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> viewModel.setSortMode(StudioViewModel.SortMode.NEWEST)
                2 -> viewModel.setSortMode(StudioViewModel.SortMode.OLDEST)
                3 -> viewModel.setSortMode(StudioViewModel.SortMode.LARGEST)
                4 -> viewModel.setSortMode(StudioViewModel.SortMode.SMALLEST)
                5 -> viewModel.setSortMode(StudioViewModel.SortMode.NAME_ASC)
                6 -> {
                    val isImages = binding.viewPager.currentItem == 0
                    viewModel.selectAll(isImages)
                }
            }
            true
        }
        popup.show()
    }

    private fun setupViewPager() {
        val adapter = StudioPagerAdapter(this)
        binding.viewPager.adapter = adapter
        binding.viewPager.isUserInputEnabled = false

        binding.viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateCapsuleUI(position)
            }
        })
    }

    private fun setupCapsuleTabs() {
        binding.tabImages.setOnClickListener {
            binding.viewPager.currentItem = 0
        }
        binding.tabVideos.setOnClickListener {
            binding.viewPager.currentItem = 1
        }
    }

    private fun updateCapsuleUI(position: Int) {
        if (position == 0) {
            binding.indicatorImages.visibility = View.VISIBLE
            binding.indicatorVideos.visibility = View.INVISIBLE
            binding.txtImages.setTextColor(android.graphics.Color.WHITE)
            binding.txtVideos.setTextColor(android.graphics.Color.parseColor("#888888"))
            binding.imgFabIcon.setImageResource(R.drawable.ic_arrow_right)
        } else {
            binding.indicatorImages.visibility = View.INVISIBLE
            binding.indicatorVideos.visibility = View.VISIBLE
            binding.txtImages.setTextColor(android.graphics.Color.parseColor("#888888"))
            binding.txtVideos.setTextColor(android.graphics.Color.WHITE)
            binding.imgFabIcon.setImageResource(R.drawable.ic_arrow_left)
        }
    }

    private fun setupFabToggle() {
        binding.fabToggle.setOnClickListener {
            val current = binding.viewPager.currentItem
            binding.viewPager.currentItem = if (current == 0) 1 else 0
        }
    }

    private fun setupSmartClean() {
        binding.btnSmartClean.setOnClickListener {
            startActivity(Intent(this, StudioCleanerActivity::class.java))
            binding.imgClean.animate().rotationBy(360f).setDuration(500).start()
        }
    }

    private fun setupBottomBar() {
        binding.btnInfo.setOnClickListener {
            val paths = viewModel.getSelectedPaths()
            if (paths.size == 1) {
                val path = paths.first()
                val list = if (isImagePath(path)) viewModel.images.value else viewModel.videos.value
                val model = list?.find { it.path == path }
                model?.let { showDetailsDialog(it) }
            }
        }
        binding.btnCopy.setOnClickListener {
            currentAction = "copy"
            openPicker()
        }
        binding.btnMove.setOnClickListener {
            currentAction = "move"
            openPicker()
        }
        binding.btnVault.setOnClickListener {
            moveToVault()
        }
        binding.btnShareDirect.setOnClickListener {
            shareDirect()
        }
        binding.btnShareZip.setOnClickListener {
            shareAsZip()
        }
        binding.btnEdit.setOnClickListener {
            editSelectedImage()
        }
        binding.btnRename.setOnClickListener {
            renameSelectedMedia()
        }
        binding.btnPdf.setOnClickListener {
            val paths = viewModel.getSelectedPaths().toList()
            if (paths.isNotEmpty()) {
                val intent = Intent(this, io.captain.tools.ui.tools.ImageToPdfActivity::class.java).apply {
                    putStringArrayListExtra("selectedPaths", ArrayList(paths))
                }
                startActivity(intent)
                viewModel.clearSelection()
            }
        }
        binding.btnDelete.setOnClickListener {
            val count = viewModel.selectionCount.value ?: 0
            if (count > 0) {
                AlertDialog.Builder(this, R.style.CustomAlertDialog)
                    .setTitle(R.string.delete)
                    .setMessage(getString(R.string.delete_confirm_msg, count))
                    .setPositiveButton(R.string.delete) { _, _ ->
                        viewModel.deleteSelectedMedia(this, false)
                    }
                    .setNeutralButton(R.string.secure_delete) { _, _ ->
                        AlertDialog.Builder(this, R.style.CustomAlertDialog)
                            .setTitle(R.string.secure_delete)
                            .setMessage(getString(R.string.secure_delete_msg, count))
                            .setPositiveButton(R.string.secure_delete) { _, _ ->
                                viewModel.deleteSelectedMedia(this, true)
                            }
                            .setNegativeButton(R.string.cancel, null)
                            .show()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        }
    }

    private fun moveToVault() {
        val paths = viewModel.getSelectedPaths().toList()
        if (paths.isEmpty()) return

        AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle(R.string.nav_secure_vault)
            .setMessage(getString(R.string.move_to_vault_confirm, paths.size))
            .setPositiveButton(R.string.move) { _, _ ->
                val progressDialog = AlertProgress(this).apply {
                    setTitle(getString(R.string.nav_secure_vault))
                    setMessage(getString(R.string.encrypting_to_vault))
                    setMax(paths.size)
                    setIndeterminate(false)
                    show()
                }

                lifecycleScope.launch(Dispatchers.IO) {
                    val vaultManager = VaultManager(this@StudioActivity)
                    var successCount = 0
                    var failCount = 0

                    paths.forEachIndexed { index, path ->
                        progressDialog.setProgress(index + 1)
                        progressDialog.setMessage(getString(R.string.encrypting_progress_fmt, index + 1, paths.size))
                        try {
                            val file = File(path)
                            val result = vaultManager.lock(file)
                            if (result.isSuccess) {
                                successCount++
                            } else {
                                failCount++
                                ZLog.e("StudioActivity: Vault lock failed for $path", result.exceptionOrNull())
                            }
                        } catch (e: Exception) {
                            failCount++
                            ZLog.e("StudioActivity: Error locking file $path to vault", e)
                        }
                    }

                    withContext(Dispatchers.Main) {
                        if (progressDialog.isShowing) progressDialog.dismiss()
                        viewModel.clearSelection()
                        viewModel.loadMedia()
                        if (failCount > 0 && successCount == 0) {
                            Toast.makeText(this@StudioActivity, getString(R.string.error_prefix, "Vault encryption failed"), Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(this@StudioActivity, getString(R.string.copied_successfully, successCount), Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun shareDirect() {
        val paths = viewModel.getSelectedPaths().toList()
        if (paths.isEmpty()) return

        try {
            val uris = ArrayList<Uri>()
            var hasImage = false
            var hasVideo = false

            paths.forEach { path ->
                val file = File(path)
                if (file.exists()) {
                    uris.add(FileProvider.getUriForFile(this, "$packageName.provider", file))
                    if (isImagePath(path)) hasImage = true
                    if (isVideoPath(path)) hasVideo = true
                }
            }

            if (uris.isEmpty()) return

            val mimeType = when {
                hasImage && !hasVideo -> "image/*"
                hasVideo && !hasImage -> "video/*"
                else -> "*/*"
            }

            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = mimeType
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = mimeType
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, getString(R.string.share)))
            viewModel.clearSelection()
        } catch (e: Exception) {
            ZLog.e("StudioActivity: shareDirect failed", e)
            Toast.makeText(this, getString(R.string.error_prefix, e.message), Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareAsZip() {
        val paths = viewModel.getSelectedPaths().toList()
        if (paths.isEmpty()) return

        val dialog = AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setMessage(R.string.sharing_zip)
            .setCancelable(false)
            .show()

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val tempZip = File(cacheDir, "shared_media_${System.currentTimeMillis()}.zip")
                val zipParameters = net.lingala.zip4j.model.ZipParameters()
                val zipFile = net.lingala.zip4j.ZipFile(tempZip)

                paths.forEach { zipFile.addFile(File(it), zipParameters) }

                withContext(Dispatchers.Main) {
                    dialog.dismiss()
                    val uri = FileProvider.getUriForFile(this@StudioActivity, "$packageName.provider", tempZip)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/zip"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent, getString(R.string.share_as_zip)))
                    viewModel.clearSelection()
                }
            } catch (e: Exception) {
                ZLog.e("StudioActivity: shareAsZip failed", e)
                withContext(Dispatchers.Main) {
                    dialog.dismiss()
                    Toast.makeText(this@StudioActivity, getString(R.string.error_prefix, e.message), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun editSelectedImage() {
        val paths = viewModel.getSelectedPaths()
        if (paths.size != 1) return
        val path = paths.first()
        if (!isImagePath(path)) return

        try {
            val file = File(path)
            val uri = FileProvider.getUriForFile(this, "$packageName.provider", file)
            editingOriginalPath = path
            val intent = Intent(this, CropActivity::class.java).apply {
                putExtra("uri", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            cropLauncher.launch(intent)
        } catch (e: Exception) {
            ZLog.e("StudioActivity: Failed launching CropActivity", e)
            Toast.makeText(this, getString(R.string.error_prefix, e.message), Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleCroppedImageResult(croppedUri: Uri, originalPath: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val origFile = File(originalPath)
                val parent = origFile.parentFile ?: cacheDir
                val baseName = origFile.nameWithoutExtension
                val destFile = File(parent, "${baseName}_edited_${System.currentTimeMillis()}.jpg")

                val sourceFile = croppedUri.path?.let { File(it) }
                if (sourceFile != null && sourceFile.exists()) {
                    sourceFile.copyTo(destFile, overwrite = true)
                    sourceFile.delete()
                } else {
                    contentResolver.openInputStream(croppedUri)?.use { input ->
                        destFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                }

                MediaSyncManager.scanFile(this@StudioActivity, destFile.absolutePath)

                withContext(Dispatchers.Main) {
                    viewModel.clearSelection()
                    viewModel.loadMedia(StudioViewModel.MediaType.IMAGES)
                    Toast.makeText(this@StudioActivity, R.string.saved_successfully, Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                ZLog.e("StudioActivity: Failed saving cropped image", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@StudioActivity, getString(R.string.error_prefix, e.message), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun renameSelectedMedia() {
        val paths = viewModel.getSelectedPaths()
        if (paths.size != 1) return
        val path = paths.first()
        val file = File(path)
        if (!file.exists()) return

        val container = FrameLayout(this)
        val input = EditText(this).apply {
            setText(file.name)
            setSelection(0, file.nameWithoutExtension.length.coerceAtLeast(0))
        }
        val padding = (20 * resources.displayMetrics.density).toInt()
        container.setPadding(padding, padding, padding, padding)
        container.addView(input)

        AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle(R.string.rename)
            .setView(container)
            .setPositiveButton(R.string.ok) { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty() && newName != file.name) {
                    val destFile = File(file.parentFile, newName)
                    if (destFile.exists()) {
                        Toast.makeText(this, R.string.rename_failed, Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }
                    lifecycleScope.launch(Dispatchers.IO) {
                        val renamed = try {
                            file.renameTo(destFile)
                        } catch (e: Exception) {
                            ZLog.e("StudioActivity: Rename failed", e)
                            false
                        }
                        if (renamed) {
                            MediaSyncManager.removeFromFileSystem(this@StudioActivity, file.absolutePath)
                            MediaSyncManager.scanFile(this@StudioActivity, destFile.absolutePath)
                        }
                        withContext(Dispatchers.Main) {
                            if (renamed) {
                                viewModel.clearSelection()
                                viewModel.loadMedia()
                                Toast.makeText(this@StudioActivity, R.string.renamed_successfully, Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(this@StudioActivity, R.string.rename_failed, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun openPicker() {
        val intent = Intent(this, ExplorerActivity::class.java).apply {
            putExtra(ExplorerActivity.EXTRA_MODE, ExplorerActivity.MODE_PICK_DIRECTORY)
        }
        pickerLauncher.launch(intent)
    }

    private fun executeAction(destPath: String) {
        val paths = viewModel.getSelectedPaths().toList()
        if (paths.isEmpty()) return

        val destDir = File(destPath)
        val fileModels = paths.map { FileModel(File(it)) }

        val progressDialog = AlertProgress(this).apply {
            setTitle(getString(if (currentAction == "move") R.string.move else R.string.copy))
            setMax(paths.size)
            setIndeterminate(false)
            show()
        }

        val callback = object : FileRepository.FileOperationCallback {
            override fun onProgress(current: Long, total: Long, name: String) {
                if (total > 0) {
                    progressDialog.setMax(total.toInt())
                    progressDialog.setProgress(current.toInt())
                    progressDialog.setMessage(getString(R.string.copying_progress_fmt, current.toInt(), total.toInt(), name))
                }
            }

            override fun onSuccess(count: Int) {
                runOnUiThread {
                    if (progressDialog.isShowing) progressDialog.dismiss()
                    viewModel.clearSelection()
                    viewModel.loadMedia()
                    Toast.makeText(this@StudioActivity, R.string.saved_successfully, Toast.LENGTH_SHORT).show()
                }
            }

            override fun onFailure(e: Exception) {
                ZLog.e("StudioActivity: File action '$currentAction' failed", e)
                runOnUiThread {
                    if (progressDialog.isShowing) progressDialog.dismiss()
                    Toast.makeText(this@StudioActivity, getString(R.string.error_prefix, e.message), Toast.LENGTH_SHORT).show()
                }
            }
        }

        when (currentAction) {
            "copy" -> fileRepository.copyItems(fileModels, destDir, null, emptyMap(), callback)
            "move" -> fileRepository.moveItems(fileModels, destDir, null, emptyMap(), callback)
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    binding.searchContainer.visibility == View.VISIBLE -> {
                        toggleSearchBar(forceClose = true)
                    }
                    (viewModel.selectionCount.value ?: 0) > 0 -> {
                        viewModel.clearSelection()
                        supportFragmentManager.fragments.forEach {
                            if (it is StudioFragment) it.clearSelection()
                        }
                    }
                    else -> {
                        finish()
                    }
                }
            }
        })
    }

    private fun observeViewModel() {
        viewModel.images.observe(this) { list ->
            updateTotalInfo()
            val count = list.size
            val formatted = java.text.NumberFormat.getInstance().format(count)
            binding.txtImages.text = "${getString(R.string.tab_images)} $formatted"
        }

        viewModel.videos.observe(this) { list ->
            updateTotalInfo()
            val count = list.size
            val formatted = java.text.NumberFormat.getInstance().format(count)
            binding.txtVideos.text = "${getString(R.string.tab_videos)} $formatted"
        }

        viewModel.selectionCount.observe(this) { count ->
            updateTotalInfo()
            updateSelectionTools(count)

            if (count > 0) {
                if (binding.bottomBarContainer.visibility != View.VISIBLE) {
                    binding.bottomBarContainer.visibility = View.VISIBLE
                    binding.bottomBarContainer.alpha = 0f
                    binding.bottomBarContainer.animate().alpha(1f).setDuration(300).start()
                }
                binding.btnSelectAll.visibility = View.VISIBLE
                binding.btnSmartClean.visibility = View.GONE
                binding.fabToggleContainer.visibility = View.GONE
                supportActionBar?.title = getString(R.string.selected_count_fmt, count)

                binding.toolbar.setNavigationIcon(R.drawable.ic_close_small)
                binding.toolbar.setNavigationOnClickListener {
                    viewModel.clearSelection()
                }
            } else {
                if (binding.bottomBarContainer.visibility == View.VISIBLE) {
                    binding.bottomBarContainer.animate().alpha(0f).setDuration(200).withEndAction {
                        binding.bottomBarContainer.visibility = View.GONE
                    }.start()
                }
                binding.btnSelectAll.visibility = View.GONE
                binding.btnSmartClean.visibility = View.VISIBLE
                binding.infoStrip.visibility = View.VISIBLE
                binding.fabToggleContainer.visibility = View.VISIBLE
                supportActionBar?.title = getString(R.string.studio_title)

                binding.toolbar.setNavigationIcon(R.drawable.ic_back)
                binding.toolbar.setNavigationOnClickListener {
                    finish()
                }
            }
        }
    }

    private fun updateTotalInfo() {
        val selectedPaths = viewModel.getSelectedPaths()
        val selectionCount = selectedPaths.size

        if (selectionCount > 0) {
            val imageList = viewModel.images.value ?: emptyList()
            val videoList = viewModel.videos.value ?: emptyList()

            val selectedFiles = (imageList + videoList).filter { selectedPaths.contains(it.path) }
            val selectedSize = selectedFiles.sumOf { it.size }

            binding.txtTotalCount.text = getString(R.string.selected_count_fmt, selectionCount)
            binding.txtTotalCount.setTextColor(android.graphics.Color.parseColor("#FFD54F"))
            binding.txtTotalSize.text = FormatterUtils.formatFileSize(selectedSize)
            binding.txtTotalSize.setTextColor(android.graphics.Color.parseColor("#FFD54F"))
            binding.infoStrip.setStrokeColor(android.graphics.Color.parseColor("#4DFFD54F"))
        } else {
            val imageList = viewModel.images.value ?: emptyList()
            val videoList = viewModel.videos.value ?: emptyList()

            val totalCount = imageList.size + videoList.size
            val totalSize = imageList.sumOf { it.size } + videoList.sumOf { it.size }

            binding.txtTotalCount.text = "$totalCount ${getString(R.string.components)}"
            binding.txtTotalCount.setTextColor(android.graphics.Color.WHITE)
            binding.txtTotalSize.text = FormatterUtils.formatFileSize(totalSize)
            binding.txtTotalSize.setTextColor(android.graphics.Color.parseColor("#64B5F6"))
            binding.infoStrip.setStrokeColor(android.graphics.Color.parseColor("#26FFFFFF"))
        }
    }

    private fun updateSelectionTools(count: Int) {
        val paths = viewModel.getSelectedPaths()
        if (count >= 1 && paths.isNotEmpty()) {
            val allImages = paths.all { isImagePath(it) }
            binding.btnPdf.visibility = if (allImages) View.VISIBLE else View.GONE

            if (count == 1) {
                val path = paths.first()
                binding.btnInfo.visibility = View.VISIBLE
                binding.btnRename.visibility = View.VISIBLE
                binding.btnEdit.visibility = if (isImagePath(path)) View.VISIBLE else View.GONE
            } else {
                binding.btnInfo.visibility = View.GONE
                binding.btnRename.visibility = View.GONE
                binding.btnEdit.visibility = View.GONE
            }
        } else {
            binding.btnPdf.visibility = View.GONE
            binding.btnInfo.visibility = View.GONE
            binding.btnRename.visibility = View.GONE
            binding.btnEdit.visibility = View.GONE
        }
    }

    private fun showDetailsDialog(item: FileModel) {
        val details = StringBuilder()
        details.append("${getString(R.string.name)}: ${item.name}\n")
        details.append("${getString(R.string.path)}: ${item.path}\n")
        details.append("${getString(R.string.size)}: ${FormatterUtils.formatFileSize(item.size)}\n")

        if (isImagePath(item.path)) {
            try {
                val exif = androidx.exifinterface.media.ExifInterface(item.path)
                val model = exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_MODEL)
                val iso = exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_ISO_SPEED_RATINGS)
                val shutter = exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_EXPOSURE_TIME)
                val aperture = exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_F_NUMBER)

                if (model != null) details.append("Camera: $model\n")
                if (iso != null) details.append("ISO: $iso\n")
                if (shutter != null) details.append("Shutter: ${shutter}s\n")
                if (aperture != null) details.append("Aperture: f/$aperture\n")
            } catch (e: Exception) {
                ZLog.e("StudioActivity: Failed reading exif properties", e)
            }
        }

        details.append("${getString(R.string.modified)}: ${android.text.format.DateFormat.getDateFormat(this).format(java.util.Date(item.dateModified))}")

        if (item.duration > 0) {
            details.append("\n${getString(R.string.elapsed_time)}: ${FormatterUtils.formatDuration(item.duration)}")
        }

        AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle(R.string.properties)
            .setMessage(details.toString())
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun isImagePath(path: String): Boolean {
        return path.endsWith(".jpg", true) ||
            path.endsWith(".jpeg", true) ||
            path.endsWith(".png", true) ||
            path.endsWith(".webp", true) ||
            path.endsWith(".dng", true) ||
            path.endsWith(".heic", true) ||
            path.endsWith(".heif", true)
    }

    private fun isVideoPath(path: String): Boolean {
        return path.endsWith(".mp4", true) ||
            path.endsWith(".mkv", true) ||
            path.endsWith(".3gp", true) ||
            path.endsWith(".webm", true)
    }

    private fun checkPermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
            return true
        }
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                val hasImages = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
                val hasVideos = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
                val hasPartial = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
                (hasImages && hasVideos) || hasPartial
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
            }
            else -> {
                ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            }
        }
    }

    private fun requestPermission() {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                val perms = mutableListOf(
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    perms.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                }
                ActivityCompat.requestPermissions(this, perms.toTypedArray(), 100)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                    intent.data = Uri.parse("package:$packageName")
                    startActivity(intent)
                } catch (e: Exception) {
                    val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    startActivity(intent)
                }
            }
            else -> {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 100)
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && checkPermission()) {
            updatePermissionOverlay()
            viewModel.loadMedia()
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionOverlay()
        if (checkPermission()) {
            if (viewModel.images.value == null) {
                viewModel.loadMedia()
            }
        }
        cleanupSharedMedia()
    }

    private fun cleanupSharedMedia() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                cacheDir.listFiles { _, name -> name.startsWith("shared_media_") && name.endsWith(".zip") }
                    ?.forEach { it.delete() }
            } catch (e: Exception) {
                ZLog.e("StudioActivity: Failed cleaning shared media", e)
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1001 && resultCode == RESULT_OK) {
            viewModel.clearSelection()
            viewModel.loadMedia()
            Toast.makeText(this, R.string.deleted_successfully, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cleanupSharedMedia()
        studioThumbnailExecutor.shutdownNow()
    }

    override fun getModifiedPaths(): Set<String> = emptySet()
    override fun getThumbnailCache(): LruCache<String, Bitmap>? = null
    override fun getThumbnailExecutor(): ExecutorService = studioThumbnailExecutor
    override fun getIconCacheDir(): File = iconCacheDir
    override fun getSettingsManager(): SettingsManager = settingsManager
}
