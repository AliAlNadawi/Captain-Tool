package io.captain.tools.ui.main

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.google.android.material.tabs.TabLayoutMediator
import io.captain.tools.R
import io.captain.tools.core.NativeEngine
import io.captain.tools.core.system.SmartScannerEngine
import io.captain.tools.data.repository.FileRepository
import io.captain.tools.databinding.ActivityDocumentsBinding
import io.captain.tools.model.FileModel
import io.captain.tools.ui.common.ExplorerActivity
import io.captain.tools.ui.common.PdfViewerActivity
import io.captain.tools.ui.editor.TextEditorActivityV2
import io.captain.tools.util.FileOperationManager
import io.captain.tools.util.PermissionHelper
import io.captain.tools.util.formatSize
import io.captain.tools.viewmodel.DocumentsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class DocumentsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDocumentsBinding
    private lateinit var scanner: SmartScannerEngine
    private lateinit var viewModel: DocumentsViewModel
    private lateinit var fileOperationManager: FileOperationManager
    
    private var categories: List<SmartScannerEngine.DocCategory> = emptyList()
    private var currentAction: String? = null

    private val manageFilesLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (checkPermission()) startScanning() else finish()
    }

    private val pickerLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val destPath = result.data?.getStringExtra("selected_path") ?: return@registerForActivityResult
            executeAction(destPath)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val startTime = System.currentTimeMillis()
        io.captain.tools.util.ZLog.i("⏱️ [Performance] DocumentsActivity: onCreate START")
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityDocumentsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        viewModel = ViewModelProvider(this)[DocumentsViewModel::class.java]
        fileOperationManager = FileOperationManager(this, FileRepository())
        scanner = SmartScannerEngine(this)
        
        setupToolbar()
        setupBottomBar()
        observeViewModel()
        setupBackNavigation()

        if (checkPermission()) startScanning() else requestPermission()
        io.captain.tools.util.ZLog.i("⏱️ [Performance] DocumentsActivity: onCreate FINISHED in ${System.currentTimeMillis() - startTime}ms")
    }

    private fun checkPermission(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestPermission() {
        PermissionHelper.requestWithRationale(this, R.string.rationale_storage, onCancel = { finish() }) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    manageFilesLauncher.launch(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                } catch (e: Exception) { manageFilesLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            } else { requestPermissions(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), 100) }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) startScanning() else finish()
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { 
            if ((viewModel.selectionCount.value ?: 0) > 0) viewModel.clearSelection() else finish()
        }
    }

    private fun setupBottomBar() {
        binding.btnCopy.setOnClickListener { currentAction = "copy"; openPicker() }
        binding.btnShare.setOnClickListener { shareSelectedFiles() }
        binding.btnOpenWith.setOnClickListener { openWithExternalApp() }
        binding.btnDelete.setOnClickListener { deleteSelectedFiles() }
    }

    private fun openPicker() {
        pickerLauncher.launch(Intent(this, ExplorerActivity::class.java).apply { putExtra(ExplorerActivity.EXTRA_MODE, ExplorerActivity.MODE_PICK_DIRECTORY) })
    }

    private fun executeAction(destPath: String) {
        val selectedFiles = viewModel.getSelectedFiles()
        if (selectedFiles.isEmpty()) return
        val destDir = File(destPath)
        val repo = FileRepository()
        val callback = object : FileRepository.FileOperationCallback {
            override fun onProgress(c: Long, t: Long, n: String) {}
            override fun onSuccess(count: Int) {
                runOnUiThread {
                    viewModel.clearSelection()
                    Toast.makeText(this@DocumentsActivity, R.string.saved_successfully, Toast.LENGTH_SHORT).show()
                }
            }
            override fun onFailure(e: Exception) {
                runOnUiThread { Toast.makeText(this@DocumentsActivity, getString(R.string.error_prefix, e.message), Toast.LENGTH_SHORT).show() }
            }
        }
        repo.copyItems(selectedFiles, destDir, null, emptyMap(), callback)
    }

    private fun shareSelectedFiles() {
        val files = viewModel.getSelectedFiles()
        if (files.isEmpty()) return
        val uris = ArrayList<Uri>()
        files.forEach { it.realFile?.let { f -> uris.add(FileProvider.getUriForFile(this, "$packageName.provider", f)) } }
        val intent = Intent().apply {
            action = Intent.ACTION_SEND_MULTIPLE
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share)))
        viewModel.clearSelection()
    }

    private fun openWithExternalApp() {
        val files = viewModel.getSelectedFiles()
        if (files.size != 1) { Toast.makeText(this, R.string.select_one_app_launch, Toast.LENGTH_SHORT).show(); return }
        val fileModel = files[0]
        fileModel.realFile?.let { f ->
            val uri = FileProvider.getUriForFile(this, "$packageName.provider", f)
            val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri, mime); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            startActivity(Intent.createChooser(intent, getString(R.string.open_with)))
        }
        viewModel.clearSelection()
    }

    private fun deleteSelectedFiles() {
        val files = viewModel.getSelectedFiles()
        if (files.isEmpty()) return
        AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle(R.string.delete)
            .setMessage(getString(R.string.delete_confirm_msg, files.size))
            .setPositiveButton(R.string.delete) { _, _ ->
                val paths = files.map { it.path }.toSet()
                lifecycleScope.launch(Dispatchers.IO) {
                    files.forEach { it.realFile?.delete() }
                    withContext(Dispatchers.Main) {
                        viewModel.removeFiles(paths)
                        Toast.makeText(this@DocumentsActivity, R.string.deleted_successfully, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun observeViewModel() {
        viewModel.categories.observe(this) { cats ->
            categories = cats
            if (binding.viewPager.adapter == null) {
                setupViewPager()
            } else {
                updateViewPager()
            }
            updateTotalStats()
        }

        viewModel.selectionCount.observe(this) { count ->
            if (count > 0) {
                binding.bottomBarContainer.visibility = View.VISIBLE
                binding.toolbar.title = getString(R.string.selected_count_fmt, count)
                binding.toolbar.setNavigationIcon(R.drawable.ic_close_small)
                val size = viewModel.selectionSize.value ?: 0L
                binding.txtTotalCount.text = getString(R.string.selected_count_fmt, count)
                binding.txtTotalCount.setTextColor(android.graphics.Color.parseColor("#FFD54F"))
                binding.txtTotalSize.text = size.formatSize()
                binding.txtTotalSize.setTextColor(android.graphics.Color.parseColor("#FFD54F"))
                binding.infoStrip.setStrokeColor(android.graphics.Color.parseColor("#4DFFD54F"))
            } else {
                binding.bottomBarContainer.visibility = View.GONE
                binding.toolbar.title = getString(R.string.cat_documents)
                binding.toolbar.setNavigationIcon(R.drawable.ic_back)
                updateTotalStats()
            }
        }
    }

    private fun updateTotalStats() {
        var totalCount = 0
        var totalSize = 0L
        categories.forEach { 
            totalCount += it.files.size
            totalSize += it.files.sumOf { f -> f.length() }
        }
        binding.txtTotalCount.text = "$totalCount ${getString(R.string.components)}"
        binding.txtTotalCount.setTextColor(android.graphics.Color.WHITE)
        binding.txtTotalSize.text = totalSize.formatSize()
        binding.txtTotalSize.setTextColor(android.graphics.Color.parseColor("#64B5F6"))
        binding.infoStrip.setStrokeColor(android.graphics.Color.parseColor("#26FFFFFF"))
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if ((viewModel.selectionCount.value ?: 0) > 0) viewModel.clearSelection() else finish()
            }
        })
    }

    private fun startScanning(forceRefresh: Boolean = false) {
        if (!forceRefresh && viewModel.hasCache()) {
            categories = viewModel.getCache()!!
            viewModel.setCategories(categories)
            binding.loadingLayout.visibility = View.GONE
            binding.viewPager.visibility = View.VISIBLE
            binding.tabLayout.visibility = View.VISIBLE
            return
        }

        // NO MORE FULL SCREEN LOADING!
        binding.loadingLayout.visibility = View.GONE 
        binding.viewPager.visibility = View.VISIBLE
        binding.tabLayout.visibility = View.VISIBLE

        // Initialize with empty lists to show tabs immediately
        categories = scanner.getInitialCategories()
        viewModel.setCategories(categories)
        setupViewPager()

        lifecycleScope.launch {
            scanner.scanDocumentsProgressive {
                // This callback is called when new files are found
                viewModel.notifyCategoriesUpdated()
            }
        }
    }

    private var tabLayoutMediator: TabLayoutMediator? = null

    private fun setupViewPager() {
        val adapter = DocumentsPagerAdapter(this)
        binding.viewPager.adapter = adapter
        updateViewPager()
    }

    private fun updateViewPager() {
        if (binding.viewPager.adapter == null) return
        tabLayoutMediator?.detach()
        tabLayoutMediator = TabLayoutMediator(binding.tabLayout, binding.viewPager) { tab, position ->
            if (position < categories.size) {
                val cat = categories[position]
                val count = cat.files.size
                val size = cat.files.sumOf { it.length() }.formatSize()
                tab.text = "${getString(cat.titleRes)} ($count, $size)"
            }
        }
        tabLayoutMediator?.attach()
        binding.viewPager.adapter?.notifyDataSetChanged()
    }

    fun onFileClicked(file: FileModel) {
        if ((viewModel.selectionCount.value ?: 0) > 0) { viewModel.toggleSelection(file.path); return }
        val ext = file.realFile?.extension?.lowercase() ?: ""
        when {
            ext == "pdf" -> startActivity(Intent(this, PdfViewerActivity::class.java).apply { putExtra("filePath", file.path) })
            isCodeExtension(ext) -> startActivity(Intent(this, TextEditorActivityV2::class.java).apply { putExtra("filePath", file.path) })
            else -> { viewModel.toggleSelection(file.path); openWithExternalApp() }
        }
    }

    private fun isCodeExtension(ext: String): Boolean = setOf("java", "py", "kt", "cpp", "h", "hpp", "c", "html", "css", "js", "sh", "bat", "php", "sql", "xml", "json", "txt", "log").contains(ext)

    fun onFileLongClicked(file: FileModel) { viewModel.toggleSelection(file.path) }

    inner class DocumentsPagerAdapter(activity: AppCompatActivity) : FragmentStateAdapter(activity) {
        override fun getItemCount(): Int = categories.size
        override fun createFragment(position: Int): Fragment {
            val cat = categories[position]
            return DocumentListFragment.newInstance(cat.id)
        }
        override fun getItemId(position: Int): Long = categories[position].id.hashCode().toLong()
        override fun containsItem(itemId: Long): Boolean = categories.any { it.id.hashCode().toLong() == itemId }
    }
}
