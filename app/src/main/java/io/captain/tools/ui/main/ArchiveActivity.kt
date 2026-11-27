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
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import io.captain.tools.R
import io.captain.tools.core.NativeEngine
import io.captain.tools.data.repository.FileRepository
import io.captain.tools.databinding.ActivityGenericListBinding
import io.captain.tools.model.FileModel
import io.captain.tools.ui.adapter.GenericFilesAdapter
import io.captain.tools.ui.common.ExplorerActivity
import io.captain.tools.util.FileOperationManager
import io.captain.tools.util.PermissionHelper
import io.captain.tools.util.formatSize
import io.captain.tools.viewmodel.GenericFilesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ArchiveActivity : AppCompatActivity() {

    private lateinit var binding: ActivityGenericListBinding
    private lateinit var viewModel: GenericFilesViewModel
    private var adapter: GenericFilesAdapter? = null
    private var currentAction: String? = null
    private val CACHE_KEY = "archive_files"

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
        io.captain.tools.util.ZLog.i("⏱️ [Performance] ArchiveActivity: onCreate START")
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityGenericListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        viewModel = ViewModelProvider(this)[GenericFilesViewModel::class.java]
        
        setupToolbar()
        setupRecyclerView()
        setupBottomBar()
        observeViewModel()
        setupBackNavigation()

        if (checkPermission()) startScanning() else requestPermission()
        io.captain.tools.util.ZLog.i("⏱️ [Performance] ArchiveActivity: onCreate FINISHED in ${System.currentTimeMillis() - startTime}ms")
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
        binding.toolbar.title = getString(R.string.cat_archive)
        binding.toolbar.setNavigationOnClickListener { 
            if ((viewModel.selectionCount.value ?: 0) > 0) viewModel.clearSelection() else finish()
        }
    }

    private fun setupRecyclerView() {
        adapter = GenericFilesAdapter(
            R.drawable.ic_zip,
            R.color.warning,
            onItemClick = { onFileClicked(it) },
            onItemLongClick = { viewModel.toggleSelection(it.path) }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter
    }

    private fun setupBottomBar() {
        binding.btnCopy.setOnClickListener { currentAction = "copy"; openPicker() }
        binding.btnShare.setOnClickListener { shareSelectedFiles() }
        binding.btnDelete.setOnClickListener { deleteSelectedFiles() }
    }

    private fun observeViewModel() {
        viewModel.files.observe(this) { files ->
            adapter?.updateData(files, viewModel.selectedPaths.value ?: emptySet())
            updateTotalStats(files)
        }

        viewModel.selectedPaths.observe(this) { selectedPaths ->
            adapter?.updateData(viewModel.files.value ?: emptyList(), selectedPaths)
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
                binding.toolbar.title = getString(R.string.cat_archive)
                binding.toolbar.setNavigationIcon(R.drawable.ic_back)
                updateTotalStats(viewModel.files.value ?: emptyList())
            }
        }
    }

    private fun updateTotalStats(files: List<FileModel>) {
        if ((viewModel.selectionCount.value ?: 0) > 0) return
        val totalSize = files.sumOf { it.size }
        binding.txtTotalCount.text = "${files.size} ${getString(R.string.cat_archive)}"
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

    private fun startScanning() {
        if (viewModel.hasCache(CACHE_KEY)) {
            viewModel.setFiles(viewModel.getCache(CACHE_KEY)!!, CACHE_KEY)
            return
        }
        
        binding.scanProgress.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            val root = Environment.getExternalStorageDirectory().absolutePath
            val query = "*.zip|*.7z|*.rar|*.tar|*.gz|*.bz2|*.xz|*.zst"
            NativeEngine.nativeStartSearch(root, query, true, false, 0, 0, "", false, false, object : NativeEngine.SearchCallback {
                override fun onMatchFound(path: String, size: Long, lastModified: Long, isDir: Boolean) {
                    if (!isDir) {
                        viewModel.addFile(File(path), CACHE_KEY)
                    }
                }
                override fun onProgress(p: String, c: Int) {}
                override fun onFinished() {
                    runOnUiThread { binding.scanProgress.visibility = View.GONE }
                }
            })
        }
    }

    private fun onFileClicked(file: FileModel) {
        if ((viewModel.selectionCount.value ?: 0) > 0) {
            viewModel.toggleSelection(file.path)
            return
        }
        
        // Route directly to dual-pane explorer in MainActivity to browse/extract archive contents
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra("open_path", file.path)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
    }

    private fun shareSelectedFiles() {
        val files = viewModel.getSelectedFiles()
        if (files.isEmpty()) return
        val uris = ArrayList<Uri>()
        files.forEach { uris.add(FileProvider.getUriForFile(this, "$packageName.provider", File(it.path))) }
        val intent = Intent().apply {
            action = Intent.ACTION_SEND_MULTIPLE
            type = "application/zip"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share)))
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
                    files.forEach { File(it.path).delete() }
                    withContext(Dispatchers.Main) { 
                        viewModel.removeFiles(paths, CACHE_KEY)
                        Toast.makeText(this@ArchiveActivity, R.string.deleted_successfully, Toast.LENGTH_SHORT).show() 
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null).show()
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
                runOnUiThread { viewModel.clearSelection(); viewModel.clearList(CACHE_KEY); startScanning(); Toast.makeText(this@ArchiveActivity, R.string.saved_successfully, Toast.LENGTH_SHORT).show() }
            }
            override fun onFailure(e: Exception) {
                runOnUiThread { Toast.makeText(this@ArchiveActivity, getString(R.string.error_prefix, e.message), Toast.LENGTH_SHORT).show() }
            }
        }
        if (currentAction == "copy") repo.copyItems(selectedFiles, destDir, null, emptyMap(), callback)
        else repo.moveItems(selectedFiles, destDir, null, emptyMap(), callback)
    }
}
