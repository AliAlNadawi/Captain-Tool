package io.captain.tools.ui.main

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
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
import io.captain.tools.data.repository.ApkRepository
import io.captain.tools.databinding.ActivityApkBinding
import io.captain.tools.model.ApkInfoModel
import io.captain.tools.model.FileModel
import io.captain.tools.ui.adapter.ApkAdapter
import io.captain.tools.util.formatSize
import io.captain.tools.util.PermissionHelper
import io.captain.tools.util.ZLog
import io.captain.tools.viewmodel.ApkViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ApkActivity : AppCompatActivity() {

    private lateinit var binding: ActivityApkBinding
    private lateinit var viewModel: ApkViewModel
    private lateinit var apkRepository: ApkRepository
    private var adapter: ApkAdapter? = null

    private val manageFilesLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (checkPermission()) startScanning() else finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val startTime = System.currentTimeMillis()
        ZLog.i("⏱️ [Performance] ApkActivity: onCreate START")
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityApkBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        viewModel = ViewModelProvider(this)[ApkViewModel::class.java]
        apkRepository = ApkRepository()
        
        setupToolbar()
        setupRecyclerView()
        setupBottomBar()
        observeViewModel()
        setupBackNavigation()

        if (checkPermission()) startScanning() else requestPermission()
        ZLog.i("⏱️ [Performance] ApkActivity: onCreate FINISHED in ${System.currentTimeMillis() - startTime}ms")
    }

    private fun checkPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
            intent.data = Uri.parse("package:$packageName")
            manageFilesLauncher.launch(intent)
        } else {
            PermissionHelper.requestWithRationale(this, R.string.rationale_storage, onCancel = { finish() }) {
                startScanning()
            }
        }
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { 
            if ((viewModel.selectionCount.value ?: 0) > 0) viewModel.clearSelection() else finish()
        }
    }

    private fun setupRecyclerView() {
        adapter = ApkAdapter(
            onItemClick = { onApkClicked(it) },
            onItemLongClick = { viewModel.toggleSelection(it.path) }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter
    }

    private fun setupBottomBar() {
        binding.btnInstallAll.setOnClickListener { installSelectedApks() }
        binding.btnShare.setOnClickListener { shareSelectedApks() }
        binding.btnDelete.setOnClickListener { deleteSelectedApks() }
    }

    private fun observeViewModel() {
        viewModel.apks.observe(this) { apks ->
            adapter?.updateData(apks, viewModel.selectedPaths.value ?: emptySet())
            updateTotalStats(apks)
        }

        viewModel.selectedPaths.observe(this) { selectedPaths ->
            adapter?.updateData(viewModel.apks.value ?: emptyList(), selectedPaths)
        }

        viewModel.selectionCount.observe(this) { count ->
            if (count > 0) {
                binding.bottomBarContainer.visibility = View.VISIBLE
            } else {
                binding.bottomBarContainer.visibility = View.GONE
            }
        }

        viewModel.isLoading.observe(this) {
            binding.scanProgress.visibility = if (it) View.VISIBLE else View.GONE
        }
    }

    private fun updateTotalStats(apks: List<FileModel>) {
        val count = apks.size
        val size = apks.sumOf { it.size }
        binding.txtTotalCount.text = getString(R.string.total_items_fmt, count)
        binding.txtTotalSize.text = size.formatSize()
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if ((viewModel.selectionCount.value ?: 0) > 0) viewModel.clearSelection() else finish()
            }
        })
    }

    private val apkBuffer = mutableListOf<File>()
    private val bufferHandler = Handler(android.os.Looper.getMainLooper())
    private val bufferRunnable = object : Runnable {
        override fun run() {
            if (apkBuffer.isNotEmpty()) {
                synchronized(apkBuffer) {
                    viewModel.addApks(ArrayList(apkBuffer))
                    apkBuffer.clear()
                }
            }
            bufferHandler.postDelayed(this, 300)
        }
    }

    private fun startScanning() {
        if (viewModel.hasCache()) {
            viewModel.setApks(viewModel.getCache()!!)
            return
        }

        viewModel.clearList()
        bufferHandler.post(bufferRunnable)
        
        lifecycleScope.launch(Dispatchers.IO) {
            val root = Environment.getExternalStorageDirectory()
            val query = "*.apk|*.xapk|*.apks|*.apkm"
            NativeEngine.nativeStartSearch(root.absolutePath, query, true, false, 0, 0, "", false, false, object : NativeEngine.SearchCallback {
                override fun onMatchFound(path: String, size: Long, lastModified: Long, isDirectory: Boolean) {
                    synchronized(apkBuffer) {
                        apkBuffer.add(File(path))
                    }
                }
                override fun onProgress(path: String, progress: Int) {}
                override fun onFinished() {
                    bufferHandler.removeCallbacks(bufferRunnable)
                    bufferHandler.post {
                        synchronized(apkBuffer) {
                            if (apkBuffer.isNotEmpty()) {
                                viewModel.addApks(ArrayList(apkBuffer))
                                apkBuffer.clear()
                            }
                        }
                    }
                }
            })
        }
    }

    private fun onApkClicked(file: FileModel) {
        val progress = AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setMessage(R.string.loading)
            .show()

        apkRepository.getApkInfo(this, file.path, io.captain.tools.core.system.TaskScheduler.Priority.HIGH, object : ApkRepository.ApkInfoCallback {
            override fun onResult(info: ApkInfoModel) {
                if (!isFinishing && !isDestroyed) {
                    progress.dismiss()
                    showApkInfoDialog(info)
                }
            }
            override fun onError(e: Exception) {
                if (!isFinishing && !isDestroyed) {
                    progress.dismiss()
                    Toast.makeText(this@ApkActivity, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        })
    }

    private fun showApkInfoDialog(info: ApkInfoModel) {
        val v = LayoutInflater.from(this).inflate(R.layout.dialog_apk_info, null)
        val dialog = AlertDialog.Builder(this, R.style.CustomAlertDialog).setView(v).create()

        v.findViewById<View>(R.id.btnOpen)?.apply {
            visibility = View.VISIBLE
            setOnClickListener {
                dialog.dismiss()
                val intent = Intent(this@ApkActivity, MainActivity::class.java).apply {
                    putExtra("open_path", info.path)
                }
                startActivity(intent)
            }
        }

        v.findViewById<View>(R.id.btnMergeApk)?.apply {
            val isSplit = info.path.endsWith(".xapk", true) || info.path.endsWith(".apks", true) || info.path.endsWith(".apkm", true)
            visibility = if (isSplit) View.VISIBLE else View.GONE
            setOnClickListener {
                dialog.dismiss()
                val intent = Intent(this@ApkActivity, io.captain.tools.ui.merger.ApkMergerActivity::class.java).apply {
                    putExtra("filePath", info.path)
                }
                startActivity(intent)
            }
        }

        v.findViewById<View>(R.id.btnQuickEdit)?.apply {
            visibility = View.VISIBLE
            setOnClickListener {
                dialog.dismiss()
                val intent = Intent(this@ApkActivity, io.captain.tools.ui.editor.ManifestQuickEditActivity::class.java).apply {
                    putExtra("filePath", info.path)
                }
                startActivity(intent)
            }
        }

        v.findViewById<ImageView>(R.id.apkIcon).setImageDrawable(info.icon)
        v.findViewById<TextView>(R.id.apkName).text = info.label
        v.findViewById<TextView>(R.id.apkVersion).text = "v${info.versionName} (${info.versionCode})"
        
        val rowPackage = v.findViewById<View>(R.id.detailPackage)
        val rowSdk = v.findViewById<View>(R.id.detailSdk)
        val rowSize = v.findViewById<View>(R.id.detailSize)
        val rowComponents = v.findViewById<View>(R.id.detailComponents)
        val rowSignature = v.findViewById<View>(R.id.detailSignature)

        rowPackage?.findViewById<TextView>(R.id.detailLabel)?.text = getString(R.string.package_name)
        rowPackage?.findViewById<TextView>(R.id.detailValue)?.text = info.packageName

        rowSdk?.findViewById<TextView>(R.id.detailLabel)?.text = getString(R.string.sdk_versions)
        rowSdk?.findViewById<TextView>(R.id.detailValue)?.text = "Min: ${info.minSdk} / Target: ${info.targetSdk}"

        rowSize?.findViewById<TextView>(R.id.detailLabel)?.text = getString(R.string.file_size)
        rowSize?.findViewById<TextView>(R.id.detailValue)?.text = info.size.formatSize()

        rowComponents?.findViewById<TextView>(R.id.detailLabel)?.text = getString(R.string.components)
        rowComponents?.findViewById<TextView>(R.id.detailValue)?.text = "${info.activityCount} Activities / ${info.serviceCount} Services"
        
        val tvSig = rowSignature?.findViewById<TextView>(R.id.detailValue)
        val sig = info.signatureScheme
        if (sig != null) {
            tvSig?.text = sig
            tvSig?.setTextColor(if (sig.contains("Unsigned", true)) android.graphics.Color.RED else android.graphics.Color.parseColor("#4CAF50"))
        }

        v.findViewById<View>(R.id.btnInstall).setOnClickListener {
            dialog.dismiss()
            installApk(info.path)
        }

        dialog.show()
        dialog.window?.let { window ->
            window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            window.setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(), android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun installApk(path: String) {
        try {
            val file = File(path)
            if (!file.exists()) {
                Toast.makeText(this, R.string.file_not_found, Toast.LENGTH_SHORT).show()
                return
            }
            if (path.endsWith(".xapk", true) || path.endsWith(".apks", true) || path.endsWith(".apkm", true)) {
                val intent = Intent(this, io.captain.tools.ui.merger.ApkMergerActivity::class.java).apply {
                    putExtra("filePath", path)
                }
                startActivity(intent)
                return
            }
            val intent = Intent(Intent.ACTION_VIEW)
            val uri = FileProvider.getUriForFile(this, "$packageName.provider", file)
            intent.setDataAndType(uri, "application/vnd.android.package-archive")
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun installSelectedApks() {
        val files = viewModel.getSelectedFiles()
        if (files.isEmpty()) return
        installApk(files[0].path)
        if (files.size > 1) {
            Toast.makeText(this, "Installing 1 of ${files.size} selected apps", Toast.LENGTH_SHORT).show()
        }
        viewModel.clearSelection()
    }

    private fun shareSelectedApks() {
        val files = viewModel.getSelectedFiles()
        if (files.isEmpty()) return

        val uris = ArrayList<Uri>()
        files.forEach {
            val file = File(it.path)
            uris.add(FileProvider.getUriForFile(this, "$packageName.provider", file))
        }

        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "application/vnd.android.package-archive"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share)))
    }

    private fun deleteSelectedApks() {
        val files = viewModel.getSelectedFiles()
        if (files.isEmpty()) return

        AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle(R.string.delete)
            .setMessage(getString(R.string.msg_delete_confirm, files.size.toString()))
            .setPositiveButton(R.string.delete) { _, _ ->
                val paths = files.map { it.path }.toSet()
                lifecycleScope.launch(Dispatchers.IO) {
                    files.forEach { File(it.path).delete() }
                    withContext(Dispatchers.Main) {
                        viewModel.removeFiles(paths)
                        Toast.makeText(this@ApkActivity, R.string.deleted_successfully, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
