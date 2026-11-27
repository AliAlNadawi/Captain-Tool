package io.captain.tools.ui.tools.cleaner

import android.animation.ObjectAnimator
import android.app.Activity
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import io.captain.tools.R
import io.captain.tools.core.NativeEngine
import io.captain.tools.databinding.ItemResultCardBinding
import io.captain.tools.databinding.ItemCleanCardBinding
import io.captain.tools.util.PermissionHelper
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import io.captain.tools.databinding.ActivityStudioCleanerBinding
import kotlinx.coroutines.*
import io.captain.tools.util.TrashManager
import io.captain.tools.util.FormatterUtils
import java.io.File

class StudioCleanerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStudioCleanerBinding
    
    private val detailLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            // Refresh results without full rescan
            refreshResults()
        }
    }

    private fun refreshResults() {
        val trashDir = TrashManager.getTrashDir(this)
        val trashDirPath = trashDir.absolutePath

        fun isValid(file: File): Boolean {
            return file.exists() && !file.absolutePath.startsWith(trashDirPath)
        }

        // Filter out files that no longer exist or were moved to trash
        blurryPhotos.removeAll { !isValid(it) }
        photoList.removeAll { !isValid(it.file) }
        
        // Re-generate similar groups from updated photoList
        similarGroupsList.clear()
        if (photoList.isNotEmpty()) {
            val phashes = photoList.map { it.signature.phash }.toLongArray()
            val dhashes = photoList.map { it.signature.dhash }.toLongArray()
            val groups = NativeEngine.nativeGroupHashesV2(phashes, dhashes, 8)
            groups.forEach { groupIndices ->
                if (groupIndices.size > 1) {
                    val groupItems = groupIndices.map { photoList[it] }
                    val best = groupItems.maxByOrNull { it.signature.sharpness }
                    if (best != null) {
                        similarGroupsList.add(SimilarGroup(groupItems.map { it.file }, best.file))
                    }
                }
            }
        }

        // Re-generate time groups
        timeGroupsList.clear()
        generateTimeGroups()

        largeVideos.removeAll { !isValid(it.file) }
        duplicateVideos.forEach { list -> (list as MutableList).removeAll { !isValid(it) } }
        duplicateVideos.removeAll { it.size < 2 }

        showResults()
    }

    private fun resetData() {
        blurryPhotos.clear()
        photoList.clear()
        similarGroupsList.clear()
        timeGroupsList.clear()
        largeVideos.clear()
        duplicateVideos.clear()
        skippedVideos.clear()
        binding.viewResults.visibility = View.GONE
        binding.viewScanning.visibility = View.VISIBLE
        binding.viewLanding.visibility = View.GONE
    }

    private val blurryPhotos = mutableListOf<File>()
    private val photoList = mutableListOf<PhotoItem>()
    private val similarGroupsList = mutableListOf<SimilarGroup>()
    private val timeGroupsList = mutableListOf<TimeGroup>()
    private val largeVideos = mutableListOf<VideoItem>()
    private val duplicateVideos = mutableListOf<List<File>>()
    private val skippedVideos = mutableListOf<VideoItem>()

    data class PhotoItem(val file: File, val signature: NativeEngine.ImageSignature, val dateTaken: Long)
    data class SimilarGroup(val files: List<File>, val bestFile: File)
    data class TimeGroup(val files: List<File>, val startTime: Long, val endTime: Long)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityStudioCleanerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setupToolbar()
        binding.btnDone.setOnClickListener { finish() }
        binding.btnBackFromResults.setOnClickListener { finish() }
        
        binding.btnStartScan.setOnClickListener {
            binding.viewLanding.visibility = View.GONE
            binding.viewScanning.visibility = View.VISIBLE
            startScan()
        }
        
        setupCheckboxes()
        
        if (checkPermission()) {
            loadQuickStats()
        } else {
            requestPermission()
        }
    }

    override fun onResume() {
        super.onResume()
        if (checkPermission()) {
            if (photoList.isEmpty() && largeVideos.isEmpty()) {
                loadQuickStats()
            }
        }
    }

    private fun checkPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestPermission() {
        PermissionHelper.requestWithRationale(this, R.string.rationale_storage, onCancel = {
            finish()
        }) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                    intent.data = Uri.parse("package:$packageName")
                    startActivity(intent)
                } catch (e: Exception) {
                    val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    startActivity(intent)
                }
            } else {
                requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 100)
            }
        }
    }


    private fun setupCheckboxes() {
        val checkBoxes = listOf(binding.cbLargeVideos, binding.cbSimilarPhotos, binding.cbBlurryPhotos, binding.cbTimeGroupedPhotos, binding.cbSkippedVideos)
        checkBoxes.forEach { cb ->
            cb.setOnCheckedChangeListener { _, _ -> updateStartButtonText() }
        }
        updateStartButtonText()
    }

    private fun updateStartButtonText() {
        val count = listOf(binding.cbLargeVideos, binding.cbSimilarPhotos, binding.cbBlurryPhotos, binding.cbTimeGroupedPhotos, binding.cbSkippedVideos).count { it.isChecked }
        if (count > 0) {
            binding.btnStartScan.isEnabled = true
            binding.btnStartScan.text = "${getString(R.string.start_smart_scan)} ($count)"
        } else {
            binding.btnStartScan.isEnabled = false
            binding.btnStartScan.text = getString(R.string.start_smart_scan)
        }
    }

    private fun loadQuickStats() {
        lifecycleScope.launch(Dispatchers.IO) {
            var totalImages = 0
            var totalImageSize = 0L
            var totalVideos = 0
            var totalVideoSize = 0L

            // 1. Scan Images
            contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.SIZE),
                null, null, null
            )?.use { cursor ->
                totalImages = cursor.count
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                while (cursor.moveToNext()) {
                    totalImageSize += cursor.getLong(sizeIdx)
                }
            }

            // 2. Scan Videos
            contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.SIZE),
                null, null, null
            )?.use { cursor ->
                totalVideos = cursor.count
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                while (cursor.moveToNext()) {
                    totalVideoSize += cursor.getLong(sizeIdx)
                }
            }

            withContext(Dispatchers.Main) {
                updateQuickStatsUI(totalImages, totalImageSize, totalVideos, totalVideoSize)
            }
        }
    }

    private fun updateQuickStatsUI(imgCount: Int, imgSize: Long, vidCount: Int, vidSize: Long) {
        binding.tvImgCount.text = imgCount.toString()
        binding.tvImgSize.text = formatSize(imgSize)
        
        binding.tvVidCount.text = vidCount.toString()
        binding.tvVidSize.text = formatSize(vidSize)
        
        binding.tvTotalCount.text = (imgCount + vidCount).toString()
        binding.tvTotalSize.text = formatSize(imgSize + vidSize)
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun startScan() {
        val scanVideosSelected = binding.cbLargeVideos.isChecked
        val scanPhotosSelected = binding.cbSimilarPhotos.isChecked || 
                               binding.cbBlurryPhotos.isChecked || 
                               binding.cbTimeGroupedPhotos.isChecked
        val scanSkippedSelected = binding.cbSkippedVideos.isChecked

        if (!scanVideosSelected && !scanPhotosSelected && !scanSkippedSelected) {
            binding.viewLanding.visibility = View.VISIBLE
            binding.viewScanning.visibility = View.GONE
            Toast.makeText(this, R.string.select_one_category, Toast.LENGTH_SHORT).show()
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            // 0. Scan Skipped Videos (Smart Algorithm Integration)
            if (scanSkippedSelected) {
                scanSkippedVideos()
            }

            // 1. Scan Videos if selected
            if (scanVideosSelected) {
                scanVideos()
            }
            
            // 2. Scan Photos if any photo category is selected
            if (scanPhotosSelected) {
                scanPhotos()
            }
            
            withContext(Dispatchers.Main) {
                showResults()
            }
        }
        
        // Icon Animation
        ObjectAnimator.ofFloat(binding.ivScanIcon, View.ROTATION, 0f, 360f).apply {
            duration = 2000
            repeatCount = ObjectAnimator.INFINITE
            interpolator = LinearInterpolator()
            start()
        }
    }

    private suspend fun scanSkippedVideos() {
        withContext(Dispatchers.Main) { binding.tvStatus.text = getString(R.string.skipped_videos_desc) }
        
        val recommendationManager = io.captain.tools.core.video.ReelsRecommendationManager(this)
        val trashDirPath = TrashManager.getTrashDir(this).absolutePath
        
        // 1. Get all videos from MediaStore
        val allVideoPaths = mutableListOf<String>()
        contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Video.Media.DATA),
            null, null, null
        )?.use { cursor ->
            val dataIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)
            while (cursor.moveToNext()) {
                val path = cursor.getString(dataIdx)
                if (!path.startsWith(trashDirPath)) {
                    allVideoPaths.add(path)
                }
            }
        }
        
        // 2. Filter using Smart Algorithm
        allVideoPaths.forEach { path ->
            if (recommendationManager.shouldShowCleanupBarSync(path)) {
                val file = File(path)
                if (file.exists()) {
                    skippedVideos.add(VideoItem(file, file.length()))
                }
            }
        }
    }

    private suspend fun scanVideos() {
        withContext(Dispatchers.Main) { binding.tvStatus.text = getString(R.string.large_videos_desc) }
        
        val trashDirPath = TrashManager.getTrashDir(this).absolutePath
        
        val projection = arrayOf(
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DURATION
        )
        
        val cursor: Cursor? = contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            null, null,
            "${MediaStore.Video.Media.SIZE} DESC"
        )

        val videoFingerprints = mutableMapOf<String, MutableList<File>>()

        cursor?.use {
            val dataIdx = it.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)
            val sizeIdx = it.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            
            while (it.moveToNext()) {
                val path = it.getString(dataIdx)
                val size = it.getLong(sizeIdx)
                val file = File(path)

                // Skip files in trash
                if (path.startsWith(trashDirPath)) continue

                if (size > 50 * 1024 * 1024) {
                    largeVideos.add(VideoItem(file, size))
                }

                // Video Duplicate Fingerprinting
                val fingerprint = NativeEngine.nativeFingerprintVideo(path)
                if (fingerprint.isNotEmpty()) {
                    videoFingerprints.getOrPut(fingerprint) { mutableListOf() }.add(file)
                }
            }
        }

        videoFingerprints.values.filter { it.size > 1 }.forEach {
            duplicateVideos.add(it)
        }
    }

    private suspend fun scanPhotos() {
        val checkSimilar = binding.cbSimilarPhotos.isChecked
        val checkBlurry = binding.cbBlurryPhotos.isChecked
        val checkTimeGrouped = binding.cbTimeGroupedPhotos.isChecked

        withContext(Dispatchers.Main) { 
            binding.tvStatus.text = getString(R.string.analyzing_media)
            binding.progressBar.isIndeterminate = false
        }
        
        val projection = arrayOf(
            MediaStore.Images.Media.DATA,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME
        )
        val cursor: Cursor? = contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            null, null, null
        )

        val now = System.currentTimeMillis()
        val thirtyDaysAgo = now - (30L * 24 * 60 * 60 * 1000)
        
        val tempAllPhotosForTimeGrouping = mutableListOf<PhotoItemForTime>()
        val trashDirPath = TrashManager.getTrashDir(this).absolutePath

        cursor?.use {
            val total = it.count
            var current = 0
            val dataIdx = it.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)
            val dateIdx = it.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val bucketIdx = it.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            
            while (it.moveToNext()) {
                current++
                val path = it.getString(dataIdx)
                
                // Skip files in trash
                if (path.startsWith(trashDirPath)) continue

                val dateTaken = it.getLong(dateIdx)
                val bucketName = it.getString(bucketIdx) ?: ""
                val file = File(path)

                if (checkTimeGrouped) {
                    tempAllPhotosForTimeGrouping.add(PhotoItemForTime(file, dateTaken))
                }
                
                // 2. AI Analysis if Similar or Blurry selected
                if (checkSimilar || checkBlurry) {
                    try {
                        val options = BitmapFactory.Options().apply {
                            inSampleSize = 8 // High compression for analysis speed, native handles precision
                            inJustDecodeBounds = false
                        }
                        val tempBitmap = BitmapFactory.decodeFile(path, options)
                        if (tempBitmap != null) {
                            val sigBytes = NativeEngine.nativeAnalyzeUltra(tempBitmap)
                            tempBitmap.recycle()
                            
                            if (sigBytes != null) {
                                val sig = NativeEngine.ImageSignature.parse(sigBytes)
                                
                                if (checkBlurry && sig.sharpness < 50.0) { 
                                    blurryPhotos.add(file)
                                }
                                
                                if (checkSimilar) {
                                    photoList.add(PhotoItem(file, sig, dateTaken))
                                }
                            }
                        }
                    } catch (e: Exception) {
                        io.captain.tools.util.ZLog.e("StudioCleanerActivity: Failed processing file in scan", e)
                    }
                }

                if (current % 10 == 0) {
                    withContext(Dispatchers.Main) {
                        binding.tvProgress.text = "$current / $total"
                        binding.progressBar.progress = (current * 100 / total)
                    }
                }
            }
        }

        // Stage 2: Perform Native Clustering (Hamming Distance <= 8 bits)
        if (checkSimilar && photoList.isNotEmpty()) {
            val phashes = photoList.map { it.signature.phash }.toLongArray()
            val dhashes = photoList.map { it.signature.dhash }.toLongArray()
            val groups = NativeEngine.nativeGroupHashesV2(phashes, dhashes, 8)
            
            groups.forEach { groupIndices ->
                if (groupIndices.size > 1) {
                    val groupItems = groupIndices.map { photoList[it] }
                    // Smart Selection: Keep the one with highest sharpness
                    val best = groupItems.maxByOrNull { it.signature.sharpness }
                    if (best != null) {
                        similarGroupsList.add(SimilarGroup(groupItems.map { it.file }, best.file))
                    }
                }
            }
        }

        // Stage 3: Time Grouping Logic (30 min window)
        if (checkTimeGrouped && tempAllPhotosForTimeGrouping.isNotEmpty()) {
            photoListForTimeGrouping = tempAllPhotosForTimeGrouping
            generateTimeGroups()
        }
    }

    private var photoListForTimeGrouping = mutableListOf<PhotoItemForTime>()

    private fun generateTimeGroups() {
        if (photoListForTimeGrouping.isEmpty()) return
        
        val sorted = photoListForTimeGrouping.filter { it.file.exists() }.sortedBy { it.dateTaken }
        if (sorted.isEmpty()) return

        var currentGroup = mutableListOf<File>()
        var groupStart = sorted[0].dateTaken
        
        for (i in sorted.indices) {
            val item = sorted[i]
            if (currentGroup.isEmpty()) {
                currentGroup.add(item.file)
                groupStart = item.dateTaken
            } else {
                val lastItemTime = sorted[i-1].dateTaken
                // If current item is within 30 minutes of the LAST item in group
                if (item.dateTaken - lastItemTime <= 30 * 60 * 1000) {
                    currentGroup.add(item.file)
                } else {
                    // Close current group and start new one
                    if (currentGroup.size > 1) {
                        timeGroupsList.add(TimeGroup(ArrayList(currentGroup), groupStart, lastItemTime))
                    }
                    currentGroup = mutableListOf(item.file)
                    groupStart = item.dateTaken
                }
            }
        }
        // Add last group
        if (currentGroup.size > 1) {
            timeGroupsList.add(TimeGroup(currentGroup, groupStart, sorted.last().dateTaken))
        }
    }

    private data class PhotoItemForTime(val file: File, val dateTaken: Long)

    private fun showResults() {
        binding.viewScanning.visibility = View.GONE
        binding.viewResults.visibility = View.VISIBLE
        
        // Phase 3: Seamless UI - Hide toolbar and make status bar transparent
        binding.toolbar.visibility = View.GONE
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        
        binding.layoutResultsContainer.removeAllViews()
        binding.layoutCleanContainer.removeAllViews()
        
        var totalSavingSize = 0L
        var totalImgSize = 0L
        var totalVidSize = 0L
        var totalFilesCount = 0

        // Large Videos
        if (largeVideos.isNotEmpty()) {
            val size = largeVideos.sumOf { it.size }
            totalSavingSize += size
            totalVidSize += size
            totalFilesCount += largeVideos.size
            addResultCard(
                title = getString(R.string.large_videos_title),
                desc = getString(R.string.large_videos_fmt, largeVideos.size),
                size = size,
                paths = largeVideos.map { it.file.absolutePath },
                onClick = {
                    val intent = Intent(this, StudioDetailActivity::class.java).apply {
                        putExtra("title", getString(R.string.large_videos_title))
                        putExtra("isVideo", true)
                        putStringArrayListExtra("paths", ArrayList(largeVideos.map { it.file.absolutePath }))
                    }
                    detailLauncher.launch(intent)
                }
            )
        } else if (binding.cbLargeVideos.isChecked) {
            addCleanCard(getString(R.string.large_videos_title))
        }

        // Skipped Videos (Smart Algorithm Integration)
        if (skippedVideos.isNotEmpty()) {
            val size = skippedVideos.sumOf { it.size }
            totalSavingSize += size
            totalVidSize += size
            totalFilesCount += skippedVideos.size
            addResultCard(
                title = getString(R.string.skipped_videos_title),
                desc = getString(R.string.skipped_videos_fmt, skippedVideos.size),
                size = size,
                paths = skippedVideos.map { it.file.absolutePath },
                onClick = {
                    val intent = Intent(this, StudioDetailActivity::class.java).apply {
                        putExtra("title", getString(R.string.skipped_videos_title))
                        putExtra("isVideo", true)
                        putStringArrayListExtra("paths", ArrayList(skippedVideos.map { it.file.absolutePath }))
                    }
                    detailLauncher.launch(intent)
                }
            )
        } else if (binding.cbSkippedVideos.isChecked) {
            addCleanCard(getString(R.string.skipped_videos_title))
        }

        // Similar Photos
        if (similarGroupsList.isNotEmpty()) {
            val allFiles = similarGroupsList.flatMap { it.files }
            val size = allFiles.sumOf { it.length() }
            totalSavingSize += size
            totalImgSize += size
            totalFilesCount += allFiles.size
            
            addResultCard(
                title = getString(R.string.similar_photos_title),
                desc = getString(R.string.similar_groups_fmt, similarGroupsList.size),
                size = size,
                paths = allFiles.map { it.absolutePath },
                onClick = {
                    val bestPaths = similarGroupsList.map { it.bestFile.absolutePath }
                    val intent = Intent(this, StudioDetailActivity::class.java).apply {
                        putExtra("title", getString(R.string.similar_photos_title))
                        putStringArrayListExtra("paths", ArrayList(allFiles.map { it.absolutePath }))
                        putStringArrayListExtra("recommended_paths", ArrayList(bestPaths))
                    }
                    detailLauncher.launch(intent)
                }
            )
        } else if (binding.cbSimilarPhotos.isChecked) {
            addCleanCard(getString(R.string.similar_photos_title))
        }

        // Time Grouped Photos
        if (timeGroupsList.isNotEmpty()) {
            val allFiles = timeGroupsList.flatMap { it.files }
            val size = allFiles.sumOf { it.length() }
            totalSavingSize += size
            totalImgSize += size
            totalFilesCount += allFiles.size
            
            addResultCard(
                title = getString(R.string.time_grouped_title),
                desc = getString(R.string.time_groups_fmt, timeGroupsList.size),
                size = size,
                paths = allFiles.map { it.absolutePath },
                onClick = {
                    val paths = mutableListOf<String>()
                    val headers = mutableListOf<String>()
                    val headerIndices = mutableListOf<Int>()
                    val sdf = java.text.SimpleDateFormat("yyyy/MM/dd HH:mm", java.util.Locale.getDefault())
                    var currentIndex = 0
                    timeGroupsList.forEach { group ->
                        val headerText = "${sdf.format(java.util.Date(group.startTime))} - ${sdf.format(java.util.Date(group.endTime))}"
                        headers.add(headerText)
                        headerIndices.add(currentIndex)
                        group.files.forEach { file -> paths.add(file.absolutePath); currentIndex++ }
                    }
                    val intent = Intent(this, StudioDetailActivity::class.java).apply {
                        putExtra("title", getString(R.string.time_grouped_title))
                        putStringArrayListExtra("paths", ArrayList(paths))
                        putStringArrayListExtra("headers", ArrayList(headers))
                        putIntegerArrayListExtra("header_indices", ArrayList(headerIndices))
                    }
                    detailLauncher.launch(intent)
                }
            )
        } else if (binding.cbTimeGroupedPhotos.isChecked) {
            addCleanCard(getString(R.string.time_grouped_title))
        }
        
        // Blurry Photos
        if (blurryPhotos.isNotEmpty()) {
            val size = blurryPhotos.sumOf { it.length() }
            totalSavingSize += size
            totalImgSize += size
            totalFilesCount += blurryPhotos.size
            
            addResultCard(
                title = getString(R.string.blurry_photos_title),
                desc = getString(R.string.blurry_photos_fmt, blurryPhotos.size),
                size = size,
                paths = blurryPhotos.map { it.absolutePath },
                onClick = {
                    val intent = Intent(this, StudioDetailActivity::class.java).apply {
                        putExtra("title", getString(R.string.blurry_photos_title))
                        putStringArrayListExtra("paths", ArrayList(blurryPhotos.map { it.absolutePath }))
                    }
                    detailLauncher.launch(intent)
                }
            )
        } else if (binding.cbBlurryPhotos.isChecked) {
            addCleanCard(getString(R.string.blurry_photos_title))
        }

        // Update Dashboard
        binding.tvTotalSavingSize.text = formatSize(totalSavingSize)
        binding.tvScanSummaryInfo.text = getString(R.string.scan_summary_fmt, totalFilesCount)
        binding.tvSavingVideos.text = getString(R.string.saving_videos_fmt, formatSize(totalVidSize))
        binding.tvSavingPhotos.text = getString(R.string.saving_photos_fmt, formatSize(totalImgSize))
        
        binding.tvCleanTitle.visibility = if (binding.layoutCleanContainer.childCount > 0) View.VISIBLE else View.GONE
        binding.layoutCleanContainer.visibility = if (binding.layoutCleanContainer.childCount > 0) View.VISIBLE else View.GONE
    }

    private fun addResultCard(title: String, desc: String, size: Long, paths: List<String>, onClick: () -> Unit) {
        val cardBinding = ItemResultCardBinding.inflate(layoutInflater, binding.layoutResultsContainer, false)
        cardBinding.tvCardTitle.text = title
        cardBinding.tvCardDesc.text = desc
        cardBinding.tvCardSize.text = formatSize(size)
        cardBinding.btnAction.setOnClickListener { onClick() }
        cardBinding.root.setOnClickListener { onClick() }
        
        // Setup Previews with Optimization
        val previewCards = listOf(cardBinding.cardPreview1, cardBinding.cardPreview2, cardBinding.cardPreview3)
        val previewImages = listOf(cardBinding.ivPreview1, cardBinding.ivPreview2, cardBinding.ivPreview3)
        
        for (i in 0 until minOf(paths.size, 3)) {
            previewCards[i].visibility = View.VISIBLE
            
            // Performance Optimization: Micro-thumbnails (150x150) and aggressive caching
            Glide.with(this)
                .load(File(paths[i]))
                .centerCrop()
                .override(150, 150) 
                .thumbnail(0.1f) // Load 10% size first for instant feel
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .into(previewImages[i])
                
            if (i == 2 && paths.size > 3) {
                cardBinding.viewOverlay.visibility = View.VISIBLE
                cardBinding.tvMore.visibility = View.VISIBLE
                cardBinding.tvMore.text = "+${paths.size - 3}"
            }
        }
        
        // Phase 2: Add Entry Animation for high-end feel
        cardBinding.root.alpha = 0f
        cardBinding.root.translationY = 50f
        binding.layoutResultsContainer.addView(cardBinding.root)
        
        cardBinding.root.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(400)
            .setStartDelay((binding.layoutResultsContainer.childCount * 100).toLong())
            .start()
    }

    private fun addCleanCard(title: String) {
        val cleanBinding = ItemCleanCardBinding.inflate(layoutInflater, binding.layoutCleanContainer, false)
        cleanBinding.tvCleanCardTitle.text = title
        
        // Final Polish: Gentle entry animation for clean cards too
        cleanBinding.root.alpha = 0f
        cleanBinding.root.scaleX = 0.95f
        binding.layoutCleanContainer.addView(cleanBinding.root)
        
        cleanBinding.root.animate()
            .alpha(1f)
            .scaleX(1f)
            .setDuration(300)
            .setStartDelay((binding.layoutResultsContainer.childCount + binding.layoutCleanContainer.childCount) * 100L)
            .start()
    }

    private fun formatSize(size: Long): String {
        return FormatterUtils.formatFileSize(size)
    }

    data class VideoItem(val file: File, val size: Long)
}
