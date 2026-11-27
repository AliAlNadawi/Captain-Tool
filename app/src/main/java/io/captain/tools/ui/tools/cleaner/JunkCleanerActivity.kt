package io.captain.tools.ui.tools.cleaner

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.captain.tools.R
import io.captain.tools.core.NativeEngine
import io.captain.tools.util.PermissionHelper
import io.captain.tools.databinding.ActivityJunkCleanerBinding
import io.captain.tools.databinding.ItemCategoryCardBinding
import io.captain.tools.databinding.ItemScanStageBinding
import io.captain.tools.ui.tools.cleaner.engine.InnovativeScanner
import io.captain.tools.ui.tools.cleaner.model.JunkItem
import io.captain.tools.ui.tools.cleaner.model.JunkType
import io.captain.tools.util.isDataOrObb
import kotlinx.coroutines.*
import io.captain.tools.util.FormatterUtils
import java.io.File

class JunkCleanerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityJunkCleanerBinding
    private val junkList = mutableListOf<JunkItem>()
    private lateinit var categoryAdapter: CategoryAdapter
    private var scanJob: Job? = null
    private var isScanning = false
    private var filesScannedCount = 0
    private var scanStartTime = 0L
    private var timerJob: Job? = null
    private var pulseAnimator: ObjectAnimator? = null
    private var beamAnimator: ObjectAnimator? = null

    private val manageFilesLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        checkPermissionsAndUI()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityJunkCleanerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Sync system bars with cleaner theme
        window.statusBarColor = ContextCompat.getColor(this, R.color.cleaner_bg)
        window.navigationBarColor = ContextCompat.getColor(this, R.color.cleaner_bg)

        // Re-enable light/dark status bar icons based on background
        val controller = androidx.core.view.WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = false // Dark background needs white icons

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setupToolbar()
        setupUI()
        checkPermissionsAndUI()
    }

    override fun onDestroy() {
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        if (!isScanning && binding.viewResults.visibility == View.VISIBLE) {
        // Refresh the list by checking if files still exist
        // Important: We use the isDeleted flag and check existence for non-restricted paths
        junkList.removeAll { item ->
            item.isDeleted || (!item.file.absolutePath.isDataOrObb() && !item.file.exists())
        }
        
        val selectedJunk = junkList.filter { it.isSelected }
        val currentSelectedSize = selectedJunk.sumOf { it.size }
        
        if (junkList.isEmpty()) {
            showView(binding.viewSuccess)
            return
        }
        
        binding.tvFoundSize.text = formatSize(currentSelectedSize)
        binding.btnCleanNow.isEnabled = selectedJunk.isNotEmpty()
        categoryAdapter.updateItems(groupJunkIntoCategories())
    }
}

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupUI() {
        binding.btnStartMain.setOnClickListener { startScan() }
        binding.centerIconContainer.setOnClickListener { startScan() }
        binding.btnCleanNow.setOnClickListener { executeCleanup() }
        binding.btnFinish.setOnClickListener { finish() }
        binding.btnEmptyFinish.setOnClickListener { finish() }
        binding.btnOpenStudioCleaner.setOnClickListener { startActivity(Intent(this, StudioCleanerActivity::class.java)) }

        updateStorageInfo()
        updateLastScanTime()

        // Setup Category List
        categoryAdapter = CategoryAdapter(mutableListOf())
        binding.rvJunkCategories.layoutManager = GridLayoutManager(this, 3)
        binding.rvJunkCategories.adapter = categoryAdapter
    }

    private fun updateLastScanTime() {
        val prefs = getSharedPreferences("cleaner_prefs", MODE_PRIVATE)
        val lastScan = prefs.getLong("last_scan_time", 0L)
        if (lastScan == 0L) {
            binding.tvLastScan.visibility = View.GONE
        } else {
            binding.tvLastScan.visibility = View.VISIBLE
            val now = System.currentTimeMillis()
            val diff = now - lastScan
            val hours = diff / (1000 * 60 * 60)
            val days = hours / 24
            
            val timeStr = when {
                days > 0 -> getString(R.string.days_ago_fmt, days)
                hours > 0 -> getString(R.string.hours_ago_fmt, hours)
                else -> getString(R.string.just_now)
            }
            binding.tvLastScan.text = getString(R.string.last_scan_fmt, timeStr)
        }
    }



    private fun updateStorageInfo() {
        try {
            val path = Environment.getExternalStorageDirectory()
            val stat = StatFs(path.path)
            val blockSize = stat.blockSizeLong
            val totalBlocks = stat.blockCountLong
            val availableBlocks = stat.availableBlocksLong

            val totalSize = totalBlocks * blockSize
            val availableSize = availableBlocks * blockSize
            val usedSize = totalSize - availableSize

            val percent = ((usedSize.toDouble() / totalSize.toDouble()) * 100).toInt()

            binding.storageProgress.progress = percent
            binding.tvStorageSummary.text = getString(R.string.size_fmt, FormatterUtils.formatFileSize(usedSize), FormatterUtils.formatFileSize(totalSize))
        } catch (e: Exception) {
            io.captain.tools.util.ZLog.e("JunkCleanerActivity: Failed to calculate storage summary", e)
        }
    }

    private fun checkPermissionsAndUI() {
        val hasPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }

        if (hasPermission) {
            binding.viewStart.visibility = View.VISIBLE
            binding.btnStartMain.isEnabled = true
        } else {
            binding.btnStartMain.isEnabled = false
            requestStoragePermission()
        }
    }

    private fun requestStoragePermission() {
        PermissionHelper.requestWithRationale(this, R.string.rationale_storage, 
            onCancel = { finish() }
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                    intent.data = Uri.parse("package:$packageName")
                    manageFilesLauncher.launch(intent)
                } catch (e: Exception) {
                    val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    manageFilesLauncher.launch(intent)
                }
            } else {
                requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 100)
            }
        }
    }

    private fun startScan() {
        if (isScanning) return
        isScanning = true
        
        junkList.clear()
        filesScannedCount = 0
        scanStartTime = System.currentTimeMillis()
        
        showView(binding.viewScanning)
        resetStages()
        startTimer()
        startAnimations()

        scanJob = lifecycleScope.launch(Dispatchers.IO) {
            try {
                // 1. Cache & Temp Files
                updateStage(binding.stageCache.root, StageStatus.SCANNING)
                val root = Environment.getExternalStorageDirectory().absolutePath
                val installedPackages = packageManager.getInstalledPackages(0).map { it.packageName }.toTypedArray()
                
                NativeEngine.nativeScanJunk(root, installedPackages, object : NativeEngine.JunkScanCallback {
                    override fun onJunkFound(currentPath: String, foundItem: String): Boolean {
                        if (!isActive) return false
                        
                        val parts = foundItem.split("|")
                        if (parts.size == 3) {
                            if (parts[0] == "PROGRESS") return true // Skip progress updates as requested
                            
                            filesScannedCount++
                            val type = when (parts[0]) {
                                "TEMP" -> JunkType.TEMP_FILE
                                "LOG" -> JunkType.LOG_FILE
                                "APK" -> JunkType.OLD_APK
                                "LARGE" -> JunkType.LARGE_FILE
                                "RESIDUAL" -> JunkType.RESIDUAL
                                "EMPTY_FOLDER" -> JunkType.EMPTY_FOLDER
                                else -> JunkType.TEMP_FILE
                            }
                            val path = parts[1]
                            launch(Dispatchers.Main) {
                                binding.tvCurrentScanPath.text = currentPath.substringAfterLast("/")
                                binding.tvFilesScanned.text = String.format("%,d", filesScannedCount)
                                junkList.add(JunkItem(File(path), type))
                                binding.scanCircularProgress.setProgress(10f) 
                            }
                        }
                        return true
                    }
                })
                updateStage(binding.stageCache.root, StageStatus.DONE)
                withContext(Dispatchers.Main) { binding.scanCircularProgress.setProgress(20f) }

                // 2. APK Files
                updateStage(binding.stageApk.root, StageStatus.SCANNING)
                delay(500)
                updateStage(binding.stageApk.root, StageStatus.DONE)
                withContext(Dispatchers.Main) { binding.scanCircularProgress.setProgress(40f) }

                // 3. Large Files
                updateStage(binding.stageLarge.root, StageStatus.SCANNING)
                delay(500)
                updateStage(binding.stageLarge.root, StageStatus.DONE)
                withContext(Dispatchers.Main) { binding.scanCircularProgress.setProgress(60f) }

                // 4. Popular Apps Junk (WhatsApp & Telegram included here now)
                updateStage(binding.stageApps.root, StageStatus.SCANNING)
                io.captain.tools.ui.tools.cleaner.engine.PopularAppsScanner.scan({ !isActive }) { item ->
                    filesScannedCount++
                    launch(Dispatchers.Main) {
                        junkList.add(item)
                        binding.tvCurrentScanPath.text = item.file.name
                        binding.tvFilesScanned.text = String.format("%,d", filesScannedCount)
                    }
                }
                updateStage(binding.stageApps.root, StageStatus.DONE)
                withContext(Dispatchers.Main) { binding.scanCircularProgress.setProgress(80f) }

                // 5. Duplicates (Fast Native Scan)
                updateStage(binding.stageDuplicate.root, StageStatus.SCANNING)
                NativeEngine.nativeScanDuplicates(root, object : NativeEngine.JunkScanCallback {
                    override fun onJunkFound(currentPath: String, foundItem: String): Boolean {
                        if (!isActive) return false
                        val parts = foundItem.split("|")
                        if (parts.size == 3) {
                            launch(Dispatchers.Main) {
                                junkList.add(JunkItem(File(parts[1]), JunkType.DUPLICATE))
                                binding.tvCurrentScanPath.text = getString(R.string.duplicate_fmt, parts[1].substringAfterLast("/"))
                            }
                        }
                        return true
                    }
                })
                updateStage(binding.stageDuplicate.root, StageStatus.DONE)
                withContext(Dispatchers.Main) { binding.scanCircularProgress.setProgress(90f) }

                // 6. Innovative Scans (Stage 3 Features)
                withContext(Dispatchers.Main) { 
                    binding.tvScanningStatus.text = "Deep AI Scanning..." 
                }
                
                // Ad Junk
                InnovativeScanner.scanAdJunk { item ->
                    filesScannedCount++
                    launch(Dispatchers.Main) {
                        junkList.add(item)
                        binding.tvFilesScanned.text = String.format("%,d", filesScannedCount)
                    }
                }
                
                // Empty Files (Zero-Byte) - NEW
                InnovativeScanner.scanEmptyFiles(File(root)) { item ->
                    filesScannedCount++
                    launch(Dispatchers.Main) {
                        junkList.add(item)
                        binding.tvFilesScanned.text = String.format("%,d", filesScannedCount)
                    }
                }
                
                // Deep System Scan (Android/data patterns) - NEW
                InnovativeScanner.deepSystemScan(File(root)) { item ->
                    filesScannedCount++
                    launch(Dispatchers.Main) {
                        junkList.add(item)
                        binding.tvFilesScanned.text = String.format("%,d", filesScannedCount)
                    }
                }

                // Hidden Dot-Folders Scan - NEW
                InnovativeScanner.scanHiddenDotFolders(File(root)) { item ->
                    filesScannedCount++
                    launch(Dispatchers.Main) {
                        junkList.add(item)
                        binding.tvFilesScanned.text = String.format("%,d", filesScannedCount)
                    }
                }
                
                // Thumbnails
                InnovativeScanner.scanThumbnailCache { item ->
                    filesScannedCount++
                    launch(Dispatchers.Main) {
                        junkList.add(item)
                        binding.tvFilesScanned.text = String.format("%,d", filesScannedCount)
                    }
                }

                withContext(Dispatchers.Main) {
                    binding.scanCircularProgress.setProgress(100f)
                    finishScan()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { finishScan() }
            }
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = lifecycleScope.launch(Dispatchers.Main) {
            while (isActive && isScanning) {
                val elapsed = System.currentTimeMillis() - scanStartTime
                val seconds = (elapsed / 1000) % 60
                val minutes = (elapsed / (1000 * 60)) % 60
                binding.tvScanTime.text = String.format("%02d:%02d", minutes, seconds)
                delay(1000)
            }
        }
    }

    private fun stopScan() {
        scanJob?.cancel()
        timerJob?.cancel()
        stopAnimations()
        isScanning = false
    }

    private fun finishScan() {
        isScanning = false
        timerJob?.cancel()
        stopAnimations()

        // Save last scan time
        getSharedPreferences("cleaner_prefs", MODE_PRIVATE).edit()
            .putLong("last_scan_time", System.currentTimeMillis())
            .apply()
        updateLastScanTime()
        
        // Sort and limit large files to top 50
        val largeFiles = junkList.filter { it.type == JunkType.LARGE_FILE }.sortedByDescending { it.size }.take(50)
        junkList.removeAll { it.type == JunkType.LARGE_FILE }
        junkList.addAll(largeFiles)

        showView(binding.viewResults)
        
        val selectedJunk = junkList.filter { it.isSelected }
        val currentSelectedSize = selectedJunk.sumOf { it.size }
        
        if (junkList.isEmpty()) {
            showView(binding.viewEmpty)
            return
        }
        
        binding.tvFoundSize.text = formatSize(currentSelectedSize)
        binding.btnCleanNow.isEnabled = selectedJunk.isNotEmpty()
        categoryAdapter.updateItems(groupJunkIntoCategories())
        
        // Update Storage Stats properly
        try {
            val stat = StatFs(Environment.getExternalStorageDirectory().path)
            val totalBytes = stat.totalBytes
            val availableBytes = stat.availableBytes
            val usedBytes = totalBytes - availableBytes
            val usedPercent = (usedBytes * 100 / totalBytes).toInt()
            
            binding.tvStoragePercent.text = "$usedPercent%"
            binding.tvStorageUsage.text = getString(R.string.size_fmt, formatSize(usedBytes), formatSize(totalBytes))
            binding.storageGauge.progress = usedPercent

            // Update RAM Stats
            val activityManager = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
            val memoryInfo = android.app.ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(memoryInfo)
            
            val totalRam = memoryInfo.totalMem
            val availableRam = memoryInfo.availMem
            val usedRam = totalRam - availableRam
            val ramPercent = (usedRam * 100 / totalRam).toInt()
            
            binding.tvRamPercent.text = "$ramPercent%"
            binding.tvRamUsage.text = getString(R.string.size_fmt, formatSize(usedRam), formatSize(totalRam))

        } catch (e: Exception) {
            binding.tvStoragePercent.text = "64%"
            binding.storageGauge.progress = 64
        }
    }

    private fun startAnimations() {
        lifecycleScope.launch(Dispatchers.Main) {
            binding.pulseView.visibility = View.VISIBLE
            pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
                binding.pulseView,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.4f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.4f),
                PropertyValuesHolder.ofFloat(View.ALPHA, 0.4f, 0f)
            ).apply {
                duration = 1500
                repeatCount = ObjectAnimator.INFINITE
                start()
            }

            binding.scannerBeam.visibility = View.VISIBLE
            beamAnimator = ObjectAnimator.ofFloat(
                binding.scannerBeam,
                View.TRANSLATION_Y,
                -binding.progressContainer.height / 2f,
                binding.progressContainer.height / 2f
            ).apply {
                duration = 2000
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.REVERSE
                interpolator = LinearInterpolator()
                start()
            }
        }
    }

    private fun stopAnimations() {
        lifecycleScope.launch(Dispatchers.Main) {
            pulseAnimator?.cancel()
            beamAnimator?.cancel()
            binding.pulseView.visibility = View.GONE
            binding.scannerBeam.visibility = View.GONE
        }
    }

    private fun formatSize(size: Long): String {
        return FormatterUtils.formatFileSize(size)
    }

    private fun groupJunkIntoCategories(): List<CategoryItem> {
        val groups = junkList.groupBy { it.type }
        return groups.map { (type, items) ->
            val selectedItems = items.filter { it.isSelected }
            CategoryItem(
                type = type,
                name = when(type) {
                    JunkType.EMPTY_FOLDER -> getString(R.string.empty_folders)
                    JunkType.TEMP_FILE -> getString(R.string.temp_files)
                    JunkType.LOG_FILE -> getString(R.string.log_files)
                    JunkType.OLD_APK -> getString(R.string.old_apks)
                    JunkType.CACHE_FILE -> getString(R.string.cache_files)
                    JunkType.LARGE_FILE -> getString(R.string.large_files_label)
                    JunkType.DUPLICATE -> getString(R.string.duplicate_files)
                    JunkType.RESIDUAL -> getString(R.string.residual_files)
                    JunkType.APP_CACHE -> getString(R.string.app_junk)
                    JunkType.WHATSAPP -> getString(R.string.whatsapp_junk)
                    JunkType.TELEGRAM -> getString(R.string.telegram_junk)
                },
                size = selectedItems.sumOf { it.size },
                count = items.size, // Show total count in category
                iconRes = when (type) {
                    JunkType.OLD_APK -> R.drawable.ui_ic_apps
                    JunkType.LARGE_FILE -> R.drawable.img_sdcard
                    JunkType.DUPLICATE -> R.drawable.ui_ic_reorder
                    JunkType.EMPTY_FOLDER -> R.drawable.ic_folder_empty
                    JunkType.WHATSAPP -> R.drawable.ui_ic_junk
                    JunkType.TELEGRAM -> R.drawable.ui_ic_junk
                    JunkType.TEMP_FILE, JunkType.APP_CACHE, JunkType.CACHE_FILE, JunkType.LOG_FILE, JunkType.RESIDUAL -> R.drawable.ui_ic_deep_clean
                    else -> R.drawable.ui_ic_junk
                }
            )
        }.filter { it.count > 0 }.sortedByDescending { it.size }
    }

    private fun executeCleanup() {

        val selectedJunk = junkList.filter { it.isSelected && !it.isDeleted }
        if (selectedJunk.isEmpty()) return

        showView(binding.viewScanning)
        binding.tvScanningStatus.text = getString(R.string.cleaning_now)
        binding.scanCircularProgress.setProgress(0f)
        
        lifecycleScope.launch(Dispatchers.IO) {
            val totalFreed = selectedJunk.sumOf { it.size }
            
            // Professional Safety Whitelist
            val whitelist = listOf("/system", "/vendor", "/boot", "/recovery", "/data/system")
            val filteredJunk = selectedJunk.filter { item ->
                whitelist.none { item.file.absolutePath.startsWith(it) }
            }

            filteredJunk.forEach { item ->
                if (deleteRecursive(item.file)) item.isDeleted = true
            }
            
            withContext(Dispatchers.Main) {
                showView(binding.viewSuccess)
                binding.tvFreedSize.text = formatSize(totalFreed)
                binding.tvCleanedCount.text = String.format("%,d", filteredJunk.size)
            }
        }
    }

    private fun deleteRecursive(file: File): Boolean {
        if (file.isDirectory) file.listFiles()?.forEach { deleteRecursive(it) }
        return file.delete()
    }

    private fun showView(view: View) {
        binding.viewStart.visibility = if (view == binding.viewStart) View.VISIBLE else View.GONE
        binding.viewScanning.visibility = if (view == binding.viewScanning) View.VISIBLE else View.GONE
        binding.viewResults.visibility = if (view == binding.viewResults) View.VISIBLE else View.GONE
        binding.viewSuccess.visibility = if (view == binding.viewSuccess) View.VISIBLE else View.GONE
        binding.viewEmpty.visibility = if (view == binding.viewEmpty) View.VISIBLE else View.GONE
    }

    private fun resetStages() {
        updateStage(binding.stageCache.root, StageStatus.PENDING, getString(R.string.cache_files))
        updateStage(binding.stageApk.root, StageStatus.PENDING, getString(R.string.nav_extract_apk))
        updateStage(binding.stageLarge.root, StageStatus.PENDING, getString(R.string.junk_type_large))
        updateStage(binding.stageDuplicate.root, StageStatus.PENDING, getString(R.string.junk_type_duplicates))
        updateStage(binding.stageApps.root, StageStatus.PENDING, getString(R.string.junk_type_app_cache))
        
        binding.scanCircularProgress.setProgress(0f)
        binding.tvFilesScanned.text = "0"
        binding.tvScanTime.text = "00:00"
    }

    private fun updateStage(view: View, status: StageStatus, name: String? = null) {
        lifecycleScope.launch(Dispatchers.Main) {
            val tvName = view.findViewById<android.widget.TextView>(R.id.tvStageName)
            val ivStatus = view.findViewById<android.widget.CheckBox>(R.id.ivStageStatus)
            
            if (name != null) tvName.text = name
            
            when (status) {
                StageStatus.PENDING -> {
                    ivStatus.isChecked = false
                    ivStatus.alpha = 0.3f
                }
                StageStatus.SCANNING -> {
                    ivStatus.isChecked = false
                    ivStatus.alpha = 1.0f
                }
                StageStatus.DONE -> {
                    ivStatus.isChecked = true
                    ivStatus.alpha = 1.0f
                }
            }
        }
    }

    enum class StageStatus { PENDING, SCANNING, DONE }

    data class CategoryItem(val type: JunkType, val name: String, val size: Long, val count: Int, val iconRes: Int)

    inner class CategoryAdapter(private val items: MutableList<CategoryItem>) : RecyclerView.Adapter<CategoryAdapter.ViewHolder>() {
        
        fun updateItems(newItems: List<CategoryItem>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        inner class ViewHolder(val b: ItemCategoryCardBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(ItemCategoryCardBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            holder.b.tvCategoryName.text = item.name
            holder.b.tvCategorySize.text = formatSize(item.size)
            holder.b.ivCategoryIcon.setImageResource(item.iconRes)
            
            // Remove tint to show professional colors
            holder.b.ivCategoryIcon.imageTintList = null
            
            holder.b.root.setOnClickListener {
                val categoryItems = junkList.filter { it.type == item.type }
                JunkDetailActivity.start(this@JunkCleanerActivity, item.name, item.type, categoryItems)
            }
        }

        override fun getItemCount() = items.size
    }
}
