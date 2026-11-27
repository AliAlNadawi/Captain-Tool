package io.captain.tools.ui.tools

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import io.captain.tools.R
import io.captain.tools.core.ImageFilterEngine
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivityImageToPdfBinding
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.util.OnTextEnteredListener
import io.captain.tools.util.showEditTextDialog
import io.captain.tools.util.showLoadingDialog
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.Collections

class ImageToPdfActivity : AppCompatActivity() {

    private lateinit var binding: ActivityImageToPdfBinding
    private val selectedItems = mutableListOf<ImageItem>()
    private lateinit var editorAdapter: EditorAdapter
    private lateinit var filterAdapter: FilterAdapter

    private val explorerLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val paths = result.data?.getStringArrayListExtra("selectedPaths")
            if (!paths.isNullOrEmpty()) {
                val startPos = selectedItems.size
                paths.forEach { selectedItems.add(ImageItem(Uri.parse(it))) }
                editorAdapter.notifyItemRangeInserted(startPos, paths.size)
                updatePageIndicator()
            } else if (selectedItems.isEmpty()) {
                finish()
            }
        } else if (selectedItems.isEmpty()) {
            finish()
        }
    }

    private val saveAsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val selectedPath = result.data?.getStringExtra("selectedPath")
            if (selectedPath != null) {
                showEditTextDialog(this, R.string.save_as_pdf, R.string.file_name_hint, "images.pdf", object : OnTextEnteredListener {
                    override fun onTextEntered(text: String) {
                        generatePdf(text, selectedPath)
                    }
                })
            }
        }
    }

    private val cropLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val croppedUri = result.data?.getStringExtra("croppedUri")
            if (croppedUri != null) {
                val pos = binding.viewPager.currentItem
                if (pos in selectedItems.indices) {
                    selectedItems[pos].uri = Uri.parse(croppedUri)
                    editorAdapter.notifyItemChanged(pos)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityImageToPdfBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.appBarLayout) { view, insets ->
            val statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            view.updatePadding(top = statusBars.top)
            insets
        }

        setupUI()
        
        val intentPaths = intent.getStringArrayListExtra("selectedPaths")
        if (!intentPaths.isNullOrEmpty()) {
            intentPaths.forEach { selectedItems.add(ImageItem(Uri.parse(it))) }
            editorAdapter.notifyDataSetChanged()
            updatePageIndicator()
        } else if (selectedItems.isEmpty()) {
            openPicker()
        }
    }

    private fun setupUI() {
        binding.toolbar.setNavigationOnClickListener { finish() }

        editorAdapter = EditorAdapter()
        binding.viewPager.adapter = editorAdapter
        binding.viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updatePageIndicator()
                filterAdapter.notifyDataSetChanged()
            }
        })

        filterAdapter = FilterAdapter()
        binding.rvFilters.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.rvFilters.adapter = filterAdapter

        binding.btnRotateLeft.setOnClickListener { rotateCurrentPage(-90) }
        binding.btnRotateRight.setOnClickListener { rotateCurrentPage(90) }
        binding.btnDeletePage.setOnClickListener { deleteCurrentPage() }
        binding.btnCrop.setOnClickListener { openCropEditor() }
        binding.btnOptions.setOnClickListener { showPdfOptions() }
        
        binding.btnPreview.setOnClickListener { showPreview() }
        binding.btnAddImages.setOnClickListener { openPicker() }
        binding.btnReorder.setOnClickListener { showReorderDialog() }

        binding.btnApplyToAll.setOnClickListener { applyCurrentFilterToAll() }

        binding.toggleMode.check(R.id.btnModeStandard)
        binding.toggleMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (checkedId == R.id.btnModeIdCard && isChecked) {
                editorAdapter.notifyDataSetChanged()
                Toast.makeText(this, R.string.id_card_hint, Toast.LENGTH_LONG).show()
            }
        }

        binding.togglePageMode.check(R.id.btnFitCenter)

        binding.btnDone.setOnClickListener {
            if (selectedItems.isEmpty()) return@setOnClickListener
            
            if (binding.toggleMode.checkedButtonId == R.id.btnModeIdCard && selectedItems.size != 2) {
                Toast.makeText(this, R.string.id_card_hint, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val defaultName = "PDF_${System.currentTimeMillis() / 1000}.pdf"
            
            val intent = Intent(this, io.captain.tools.ui.common.ExplorerActivity::class.java).apply {
                putExtra(io.captain.tools.ui.common.ExplorerActivity.EXTRA_MODE, io.captain.tools.ui.common.ExplorerActivity.MODE_PICK_DIRECTORY)
                putExtra("default_name", defaultName)
            }
            saveAsLauncher.launch(intent)
        }
    }

    private fun showPreview() {
        if (selectedItems.isEmpty()) return
        
        val cacheFile = File(cacheDir, "preview_temp.pdf")
        if (cacheFile.exists()) cacheFile.delete()
        
        generatePdfInternal("preview_temp.pdf", cacheDir.absolutePath, isPreview = true)
    }

    private fun openPicker() {
        val intent = Intent(this, ImagePickerActivity::class.java)
        explorerLauncher.launch(intent)
    }

    private fun openCropEditor() {
        val pos = binding.viewPager.currentItem
        if (pos in selectedItems.indices) {
            val intent = Intent(this, CropActivity::class.java).apply {
                putExtra("uri", selectedItems[pos].uri)
            }
            cropLauncher.launch(intent)
        }
    }

    private fun applyCurrentFilterToAll() {
        val pos = binding.viewPager.currentItem
        if (pos in selectedItems.indices) {
            val filter = selectedItems[pos].filter
            for (item in selectedItems) {
                item.filter = filter
            }
            editorAdapter.notifyDataSetChanged()
            Toast.makeText(this, R.string.format_success, Toast.LENGTH_SHORT).show()
        }
    }

    private var currentCompression = 80
    private var currentPageSize = "A4"

    private fun showPdfOptions() {
        val dialog = Dialog(this)
        val dialogBinding = io.captain.tools.databinding.DialogPdfOptionsBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)

        val compressionLevels = listOf("Original (100%)", "High (80%)", "Medium (50%)", "Low (30%)")
        val compressionValues = listOf(100, 80, 50, 30)
        
        val pageSizes = listOf("A4 (Default)", "Letter", "Original (Auto)")
        val pageSizeValues = listOf("A4", "Letter", "Original")

        val compAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, compressionLevels)
        dialogBinding.spinnerCompression.adapter = compAdapter
        dialogBinding.spinnerCompression.setSelection(compressionValues.indexOf(currentCompression))

        val sizeAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, pageSizes)
        dialogBinding.spinnerPageSize.adapter = sizeAdapter
        dialogBinding.spinnerPageSize.setSelection(pageSizeValues.indexOf(currentPageSize))

        dialogBinding.btnCancel.setOnClickListener { dialog.dismiss() }
        dialogBinding.btnApply.setOnClickListener {
            currentCompression = compressionValues[dialogBinding.spinnerCompression.selectedItemPosition]
            currentPageSize = pageSizeValues[dialogBinding.spinnerPageSize.selectedItemPosition]
            dialog.dismiss()
        }
        dialog.show()
    }

    private fun showReorderDialog() {
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val dialogBinding = io.captain.tools.databinding.DialogPdfReorderBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)

        dialogBinding.toolbar.setNavigationOnClickListener { dialog.dismiss() }
        dialogBinding.toolbar.title = getString(R.string.page_indicator_fmt, 1, selectedItems.size).replace("1 /", "")

        val reorderAdapter = ReorderAdapter()
        dialogBinding.rvReorder.layoutManager = LinearLayoutManager(this)
        dialogBinding.rvReorder.adapter = reorderAdapter

        val callback = object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                val fromPos = viewHolder.bindingAdapterPosition
                val toPos = target.bindingAdapterPosition
                Collections.swap(selectedItems, fromPos, toPos)
                reorderAdapter.notifyItemMoved(fromPos, toPos)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
            
            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                editorAdapter.notifyDataSetChanged()
                updatePageIndicator()
            }
        }

        ItemTouchHelper(callback).attachToRecyclerView(dialogBinding.rvReorder)
        dialog.show()
    }

    private inner class ReorderAdapter : RecyclerView.Adapter<ReorderAdapter.ViewHolder>() {
        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val ivThumbnail: ImageView = view.findViewById(R.id.ivThumbnail)
            val tvPageNum: TextView = view.findViewById(R.id.tvPageNum)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_reorder, parent, false))
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = selectedItems[position]
            holder.tvPageNum.text = getString(R.string.page_indicator_fmt, position + 1, selectedItems.size)
            Glide.with(this@ImageToPdfActivity)
                .load(item.uri)
                .transform(com.bumptech.glide.load.resource.bitmap.Rotate(item.rotation), FilterTransformation(item.uri, item.filter, item.rotation))
                .into(holder.ivThumbnail)
        }

        override fun getItemCount() = selectedItems.size
    }

    private fun updatePageIndicator() {
        val current = binding.viewPager.currentItem + 1
        val total = selectedItems.size
        binding.tvPageIndicator.text = getString(R.string.page_indicator_fmt, current, total)
        binding.tvPageIndicator.visibility = if (total > 0) View.VISIBLE else View.GONE
    }

    private fun rotateCurrentPage(degrees: Int) {
        val pos = binding.viewPager.currentItem
        if (pos in selectedItems.indices) {
            selectedItems[pos].rotation = (selectedItems[pos].rotation + degrees + 360) % 360
            editorAdapter.notifyItemChanged(pos)
            filterAdapter.notifyDataSetChanged()
        }
    }

    private fun deleteCurrentPage() {
        val pos = binding.viewPager.currentItem
        if (pos in selectedItems.indices) {
            selectedItems.removeAt(pos)
            editorAdapter.notifyItemRemoved(pos)
            updatePageIndicator()
            if (selectedItems.isEmpty()) {
                finish()
            }
        }
    }

    private fun generatePdf(fileName: String, destinationDir: String) {
        generatePdfInternal(fileName, destinationDir, isPreview = false)
    }

    private fun generatePdfInternal(fileName: String, destinationDir: String, isPreview: Boolean) {
        val progress = showLoadingDialog(this, R.string.processing)
        val isIdCardMode = binding.toggleMode.checkedButtonId == R.id.btnModeIdCard
        val scalingMode = when (binding.togglePageMode.checkedButtonId) {
            R.id.btnFitWidth -> ScalingMode.FIT_WIDTH
            R.id.btnMaximized -> ScalingMode.MAXIMIZED
            else -> ScalingMode.FIT_CENTER
        }

        TaskScheduler.submit(object : TaskScheduler.Task("Generate PDF Pro", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    val document = PdfDocument()
                    val a4Width = 595
                    val a4Height = 842
                    
                    val targetA4Width = if (currentPageSize == "Letter") 612 else 595
                    val targetA4Height = if (currentPageSize == "Letter") 792 else 842

                    if (isIdCardMode && selectedItems.size == 2) {
                        val pageInfo = PdfDocument.PageInfo.Builder(targetA4Width, targetA4Height, 1).create()
                        val page = document.startPage(pageInfo)
                        val canvas: Canvas = page.canvas

                        val borderPaint = Paint().apply {
                            color = Color.parseColor("#DDDDDD")
                            style = Paint.Style.STROKE
                            strokeWidth = 2f
                        }

                        val labelPaint = Paint().apply {
                            color = Color.GRAY
                            textSize = 12f
                            textAlign = Paint.Align.CENTER
                        }

                        for (i in 0..1) {
                            val item = selectedItems[i]
                            var bitmap = decodeSampledBitmapFromUri(item.uri, targetA4Width * 2, targetA4Height)

                            if (bitmap != null) {
                                // Apply Filter
                                val filterToApply = item.filter
                                if (filterToApply != ImageFilterEngine.FilterType.ORIGINAL) {
                                    val filtered = ImageFilterEngine.applyFilter(bitmap, filterToApply)
                                    bitmap.recycle()
                                    bitmap = filtered
                                }
                                
                                if (item.rotation != 0) {
                                    val matrix = Matrix().apply { postRotate(item.rotation.toFloat()) }
                                    val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                                    bitmap.recycle()
                                    bitmap = rotated
                                }

                                val maxWidth = targetA4Width - 120f
                                val maxHeight = (targetA4Height / 2) - 100f
                                val scale = Math.min(maxWidth / bitmap.width, maxHeight / bitmap.height)
                                
                                val bw = bitmap.width * scale
                                val bh = bitmap.height * scale
                                val x = (targetA4Width - bw) / 2
                                val y = (if (i == 0) 80f else (targetA4Height / 2) + 40f)
                                
                                canvas.drawRect(x - 5, y - 5, x + bw + 5, y + bh + 5, borderPaint)
                                val label = if (i == 0) getString(R.string.label_front) else getString(R.string.label_back)
                                canvas.drawText(label, targetA4Width / 2f, y - 20, labelPaint)

                                canvas.save()
                                canvas.translate(x, y)
                                canvas.scale(scale, scale)
                                canvas.drawBitmap(bitmap, 0f, 0f, null)
                                
                                canvas.restore()
                                bitmap.recycle()
                            }
                        }
                        document.finishPage(page)
                    } else {
                        for ((index, item) in selectedItems.withIndex()) {
                            if (isCancelled()) break
                            
                            var bitmap = decodeSampledBitmapFromUri(item.uri, targetA4Width * 2, targetA4Height * 2)

                            if (bitmap != null) {
                                val filterToApply = item.filter
                                if (filterToApply != ImageFilterEngine.FilterType.ORIGINAL) {
                                    val filtered = ImageFilterEngine.applyFilter(bitmap, filterToApply)
                                    bitmap.recycle()
                                    bitmap = filtered
                                }
                                
                                if (item.rotation != 0) {
                                    val matrix = Matrix().apply { postRotate(item.rotation.toFloat()) }
                                    val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                                    bitmap.recycle()
                                    bitmap = rotated
                                }

                                val finalWidth = if (currentPageSize == "Original") bitmap.width else targetA4Width
                                val finalHeight = if (currentPageSize == "Original") bitmap.height else targetA4Height

                                if (scalingMode == ScalingMode.FIT_WIDTH && currentPageSize != "Original") {
                                    val margin = 20f
                                    val targetWidth = finalWidth - (margin * 2)
                                    val scale = targetWidth / bitmap.width
                                    val totalHeight = bitmap.height * scale
                                    
                                    var currentY = 0f
                                    var partNum = 1
                                    while (currentY < totalHeight) {
                                        val pageHeightRemaining = finalHeight - (margin * 2)
                                        val pageInfo = PdfDocument.PageInfo.Builder(finalWidth, finalHeight, index * 100 + partNum).create()
                                        val page = document.startPage(pageInfo)
                                        val canvas = page.canvas
                                        
                                        canvas.save()
                                        canvas.translate(margin, margin)
                                        canvas.clipRect(0f, 0f, targetWidth, pageHeightRemaining)
                                        canvas.translate(0f, -currentY)
                                        canvas.scale(scale, scale)
                                        canvas.drawBitmap(bitmap, 0f, 0f, null)
                                        canvas.restore()
                                        
                                        document.finishPage(page)
                                        currentY += pageHeightRemaining
                                        partNum++
                                        if (currentY >= totalHeight) break
                                    }
                                } else {
                                    val pageInfo = PdfDocument.PageInfo.Builder(finalWidth, finalHeight, index + 1).create()
                                    val page = document.startPage(pageInfo)
                                    val canvas: Canvas = page.canvas

                                    val margin = if (scalingMode == ScalingMode.MAXIMIZED && currentPageSize != "Original") 30f else 0f
                                    val targetW = finalWidth - (margin * 2)
                                    val targetH = finalHeight - (margin * 2)

                                    val scale = Math.min(targetW / bitmap.width, targetH / bitmap.height)
                                    val xOffset = (finalWidth - bitmap.width * scale) / 2
                                    val yOffset = (finalHeight - bitmap.height * scale) / 2

                                    canvas.save()
                                    canvas.translate(xOffset, yOffset)
                                    canvas.scale(scale, scale)
                                    canvas.drawBitmap(bitmap, 0f, 0f, null)
                                    
                                    canvas.restore()
                                    document.finishPage(page)
                                }
                                bitmap.recycle()
                            }
                            System.gc() // Forced GC to help with OOM during heavy processing
                        }
                    }

                    val destFile = File(destinationDir, if (fileName.endsWith(".pdf")) fileName else "$fileName.pdf")
                    val fos = FileOutputStream(destFile)
                    
                    // Apply Compression (Simple version using quality if we were using a custom PDF lib, but PdfDocument doesn't support it directly on write)
                    // So we handle quality during decode/filter if needed, but here we just write.
                    document.writeTo(fos)
                    document.close()
                    fos.close()

                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        if (isPreview) {
                            val intent = Intent(this@ImageToPdfActivity, io.captain.tools.ui.common.PdfViewerActivity::class.java).apply {
                                putExtra("filePath", destFile.absolutePath)
                                putExtra("isPreview", true)
                            }
                            startActivity(intent)
                        } else {
                            showSuccessDialog(destFile)
                        }
                    }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(this@ImageToPdfActivity, "Failed: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        })
    }

    private fun decodeSampledBitmapFromUri(uri: Uri, reqWidth: Int, reqHeight: Int): Bitmap? {
        return try {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }

            options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight)
            options.inJustDecodeBounds = false
            
            val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            
            // Handle compression if needed by re-compressing the decoded bitmap
            if (currentCompression < 100 && bitmap != null) {
                val stream = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, currentCompression, stream)
                val byteArray = stream.toByteArray()
                val compressedBitmap = BitmapFactory.decodeByteArray(byteArray, 0, byteArray.size)
                bitmap.recycle()
                return compressedBitmap
            }
            bitmap
        } catch (e: Exception) {
            null
        }
    }

    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        val (height: Int, width: Int) = options.outHeight to options.outWidth
        var inSampleSize = 1

        if (height > reqHeight || width > reqWidth) {
            val halfHeight: Int = height / 2
            val halfWidth: Int = width / 2

            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun showSuccessDialog(file: File) {
        AlertDialog.Builder(this)
            .setTitle(R.string.build_successful_title)
            .setMessage(getString(R.string.msg_file_saved_in, file.absolutePath))
            .setPositiveButton(R.string.open) { _, _ ->
                val intent = Intent(this, io.captain.tools.ui.common.PdfViewerActivity::class.java).apply {
                    putExtra("filePath", file.absolutePath)
                }
                startActivity(intent)
                finish()
            }
            .setNeutralButton(R.string.go_to_folder) { _, _ ->
                val intent = Intent(this, MainActivity::class.java).apply {
                    putExtra("initialPath", file.parent)
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(intent)
                finish()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    data class ImageItem(
        var uri: Uri, 
        var rotation: Int = 0, 
        var filter: ImageFilterEngine.FilterType = ImageFilterEngine.FilterType.ORIGINAL
    )

    enum class ScalingMode { FIT_CENTER, FILL, FIT_WIDTH, MAXIMIZED }

    inner class EditorAdapter : RecyclerView.Adapter<EditorAdapter.ViewHolder>() {
        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val ivEditorImage: ImageView = view.findViewById(R.id.ivEditorImage)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_editor_image, parent, false))
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = selectedItems[position]
            val filterToApply = item.filter
            
            Glide.with(this@ImageToPdfActivity)
                .load(item.uri)
                .transform(com.bumptech.glide.load.resource.bitmap.Rotate(item.rotation), FilterTransformation(item.uri, filterToApply, item.rotation))
                .into(holder.ivEditorImage)
        }

        override fun getItemCount() = selectedItems.size
    }

    inner class FilterAdapter : RecyclerView.Adapter<FilterAdapter.ViewHolder>() {
        private val filterTypes = ImageFilterEngine.FilterType.values()
        private val filterNames = listOf(
            getString(R.string.filter_original),
            getString(R.string.filter_document),
            getString(R.string.filter_bw),
            getString(R.string.filter_grayscale)
        )

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val ivPreview: ImageView = view.findViewById(R.id.ivFilterPreview)
            val tvName: TextView = view.findViewById(R.id.tvFilterName)
            val card: View = view

            init {
                view.setOnClickListener {
                    val pos = bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) {
                        val currentItemPos = binding.viewPager.currentItem
                        if (currentItemPos in selectedItems.indices) {
                            selectedItems[currentItemPos].filter = filterTypes[pos]
                            editorAdapter.notifyItemChanged(currentItemPos)
                            notifyDataSetChanged()
                        }
                    }
                }
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_filter_preview, parent, false))
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val type = filterTypes[position]
            holder.tvName.text = filterNames[position]
            
            val currentItemPos = binding.viewPager.currentItem
            if (currentItemPos in selectedItems.indices) {
                val item = selectedItems[currentItemPos]
                val currentFilter = item.filter
                
                // Highlight selected filter
                val isSelected = currentFilter == type
                (holder.card as com.google.android.material.card.MaterialCardView).strokeColor = 
                    if (isSelected) 0xFF80D8FF.toInt() else 0xFF333333.toInt()
                holder.tvName.setTextColor(if (isSelected) 0xFF80D8FF.toInt() else 0xFFFFFFFF.toInt())
                
                binding.btnApplyToAll.visibility = if (currentFilter != ImageFilterEngine.FilterType.ORIGINAL) View.VISIBLE else View.GONE

                Glide.with(this@ImageToPdfActivity)
                    .load(item.uri)
                    .transform(com.bumptech.glide.load.resource.bitmap.Rotate(item.rotation), FilterTransformation(item.uri, type, item.rotation))
                    .override(100, 100)
                    .into(holder.ivPreview)
            }
        }

        override fun getItemCount() = filterNames.size
    }

    class FilterTransformation(private val uri: Uri, private val type: ImageFilterEngine.FilterType, private val rotation: Int) : BitmapTransformation() {
        override fun transform(pool: BitmapPool, toTransform: Bitmap, outWidth: Int, outHeight: Int): Bitmap {
            return ImageFilterEngine.applyFilter(toTransform, type)
        }

        override fun updateDiskCacheKey(messageDigest: MessageDigest) {
            messageDigest.update(("FilterTransformation_" + uri.toString() + "_" + type.name + "_" + rotation).toByteArray())
        }
    }
}
