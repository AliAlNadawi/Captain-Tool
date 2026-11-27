package io.captain.tools.ui.common

import io.captain.tools.ui.common.BaseActivity
import android.app.Activity
import android.content.Context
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
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import io.captain.tools.R
import io.captain.tools.ZApp
import io.captain.tools.databinding.ActivityExplorerBinding
import io.captain.tools.model.FileModel
import io.captain.tools.ui.main.FileFragment
import io.captain.tools.util.PermissionHelper
import java.io.File
import java.util.concurrent.ExecutorService

@AndroidEntryPoint
class ExplorerActivity : BaseActivity(), FileFragment.OnPaneInteractionListener, FileFragment.FilePaneHost {

    private lateinit var binding: ActivityExplorerBinding
    private var fileFragment: FileFragment? = null

    private var mode: Int = MODE_PICK_DIRECTORY
    private var filterType: String? = null

    private var thumbnailCache: LruCache<String, Bitmap>? = null
    private val thumbnailExecutor: ExecutorService = ZApp.getInstance().backgroundExecutor
    private lateinit var iconCacheDir: File

    private var isSearchActive = false

    private val manageFilesLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (checkPermission()) loadFiles()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityExplorerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        mode = intent.getIntExtra(EXTRA_MODE, MODE_PICK_DIRECTORY)
        filterType = intent.getStringExtra(EXTRA_FILTER)

        iconCacheDir = File(cacheDir, "icon_cache_explorer").apply { if (!exists()) mkdirs() }
        setupThumbnailCache()

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setDisplayShowTitleEnabled(false)

        fileFragment = supportFragmentManager.findFragmentById(R.id.fragmentContainer) as? FileFragment
        if (fileFragment == null) {
            fileFragment = FileFragment()
            supportFragmentManager.beginTransaction()
                .replace(R.id.fragmentContainer, fileFragment!!)
                .commit()
        }

        fileFragment?.setOnPaneInteractionListener(this)

        updateSelectionButton()
        binding.btnSelectDirectory.setOnClickListener {
            val result = Intent()
            val selected = fileFragment?.selectedPaths?.toList() ?: emptyList()
            
            // Carry over any extras (like pending_download)
            intent.extras?.let { result.putExtras(it) }
            
            when (mode) {
                MODE_PICK_DIRECTORY -> {
                    val currentDir = fileFragment?.getCurrentDir()
                    if (currentDir != null) {
                        result.putExtra("selectedPath", currentDir.absolutePath)
                        result.putExtra("selected_path", currentDir.absolutePath)
                    }
                }
                MODE_PICK_FILE -> {
                    if (selected.isNotEmpty()) {
                        result.putExtra("selectedPath", selected[0])
                        result.putExtra("selected_path", selected[0])
                    }
                }
                MODE_PICK_MULTIPLE -> {
                    result.putStringArrayListExtra("selectedPaths", ArrayList(selected))
                }
            }
            setResult(Activity.RESULT_OK, result)
            finish()
        }

        setupSearchLogic()

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isSearchActive) {
                    toggleSearch(false)
                    return
                }

                val currentDir = fileFragment?.getCurrentDir()
                if (currentDir != null && currentDir != Environment.getExternalStorageDirectory()) {
                    fileFragment?.loadFiles(currentDir.parentFile)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        if (checkPermission()) {
            loadFiles()
        } else {
            requestPermission()
        }
    }

    private fun setupSearchLogic() {
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString() ?: ""
                fileFragment?.filter(query)
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.btnClearSearch.setOnClickListener {
            binding.etSearch.text = null
        }
    }

    private fun toggleSearch(activate: Boolean) {
        isSearchActive = activate
        binding.searchContainer.visibility = if (activate) View.VISIBLE else View.GONE
        binding.titleContainer.visibility = if (activate) View.GONE else View.VISIBLE
        
        if (activate) {
            binding.etSearch.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(binding.etSearch, InputMethodManager.SHOW_IMPLICIT)
        } else {
            binding.etSearch.text = null
            fileFragment?.filter("")
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(binding.etSearch.windowToken, 0)
        }
        invalidateOptionsMenu()
    }

    private fun setupThumbnailCache() {
        val maxMemory = (Runtime.getRuntime().maxMemory() / 1024).toInt()
        val cacheSize = maxMemory / 8
        thumbnailCache = object : LruCache<String, Bitmap>(cacheSize) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int = bitmap.byteCount / 1024
        }
    }

    override fun getModifiedPaths(): Set<String> = emptySet()
    override fun getThumbnailCache(): LruCache<String, Bitmap>? = thumbnailCache
    override fun getThumbnailExecutor(): ExecutorService = thumbnailExecutor
    override fun getIconCacheDir(): File = iconCacheDir
    override fun getSettingsManager(): io.captain.tools.util.SettingsManager = settingsManager

    private fun checkPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestPermission() {
        PermissionHelper.requestWithRationale(this, R.string.rationale_storage) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
                    manageFilesLauncher.launch(intent)
                } catch (ignored: Exception) {
                    manageFilesLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            } else {
                requestPermissions(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), 100)
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            loadFiles()
        }
    }

    private fun loadFiles() {
        val initialPath = intent.getStringExtra("initialPath")
        val dir = if (initialPath != null) File(initialPath) else Environment.getExternalStorageDirectory()

        // Initialize with storage root or passed path
        binding.root.post {
            fileFragment?.loadFiles(if (dir.exists() && dir.isDirectory) dir else Environment.getExternalStorageDirectory())
        }
    }

    override fun onFileClicked(file: FileModel, fragment: FileFragment) {
        if (file.isDirectory) {
            if (file.name == "..") {
                fragment.loadFiles(fragment.getCurrentDir()?.parentFile)
            } else {
                fragment.loadFiles(file.realFile)
            }
        } else if (mode == MODE_PICK_FILE) {
            if (matchesFilter(file)) {
                val result = Intent()
                result.putExtra("selectedPath", file.path)
                result.putExtra("selected_path", file.path)
                setResult(Activity.RESULT_OK, result)
                finish()
            }
        } else if (mode == MODE_PICK_MULTIPLE) {
            if (matchesFilter(file)) {
                toggleFileSelection(file, fragment)
            }
        }
    }

    private fun matchesFilter(file: FileModel): Boolean {
        if (filterType == null || filterType == "*/*") return true
        val ext = file.name.substringAfterLast('.', "").lowercase()
        return when (filterType) {
            "image/*" -> ext in listOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
            ".txt" -> ext == "txt"
            else -> ext == filterType?.removePrefix(".")?.lowercase()
        }
    }

    private fun toggleFileSelection(file: FileModel, fragment: FileFragment) {
        val path = file.path
        if (mode == MODE_PICK_FILE) {
            fragment.selectedPaths.clear()
            fragment.selectedPaths.add(path)
        } else {
            if (fragment.selectedPaths.contains(path)) {
                fragment.selectedPaths.remove(path)
            } else {
                fragment.selectedPaths.add(path)
            }
        }
        fragment.refreshAdapter()
        updateSelectionButton()
    }

    private fun updateSelectionButton() {
        binding.btnSelectDirectory.visibility = View.VISIBLE
        val selectedCount = fileFragment?.selectedPaths?.size ?: 0
        when (mode) {
            MODE_PICK_DIRECTORY -> {
                binding.btnSelectDirectory.text = getString(R.string.select_current_directory)
                binding.btnSelectDirectory.isEnabled = true
            }
            MODE_PICK_FILE -> {
                binding.btnSelectDirectory.text = if (selectedCount == 0) 
                    getString(R.string.select_file) else getString(R.string.ok)
                binding.btnSelectDirectory.isEnabled = selectedCount > 0
            }
            MODE_PICK_MULTIPLE -> {
                binding.btnSelectDirectory.text = if (selectedCount == 0) 
                    getString(R.string.add) else "${getString(R.string.add)} ($selectedCount)"
                binding.btnSelectDirectory.isEnabled = selectedCount > 0
            }
        }
    }

    override fun onFileLongClicked(file: FileModel, fragment: FileFragment) {
        // No long click actions in explorer mode
    }

    override fun onPathChanged(path: String, fragment: FileFragment) {
        val displayPath = if (path.endsWith("/")) path else "$path/"
        binding.tvCurrentPath.text = displayPath
    }

    override fun onFileListChanged(fragment: FileFragment) {
        updateSelectionButton()
    }

    override fun onActiveStateChanged(fragment: FileFragment) {
        // Always active in single pane
    }

    override fun requestSafPermission(treeUri: Uri) {
        // Handle if needed, though mostly using internal storage
    }

    override fun onPasswordRequired(zipFile: File, subPath: String, fragment: FileFragment) {
        // Not expected for simple directory picking
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_explorer, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                onBackPressedDispatcher.onBackPressed()
                true
            }
            R.id.action_search -> {
                toggleSearch(true)
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    companion object {
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_FILTER = "extra_filter"
        
        const val MODE_PICK_DIRECTORY = 0
        const val MODE_PICK_FILE = 1
        const val MODE_PICK_MULTIPLE = 2
    }
}
