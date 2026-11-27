package io.captain.tools.ui.tools

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import io.captain.tools.core.ImageFilterEngine
import io.captain.tools.databinding.ActivityCropBinding
import java.io.File
import java.io.FileOutputStream

class CropActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCropBinding
    private var sourceUri: Uri? = null
    private var currentBitmap: Bitmap? = null
    private var rotationDegrees = 0f
    private var currentFilter = ImageFilterEngine.FilterType.ORIGINAL

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityCropBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.appBarLayout) { view, insets ->
            val statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            view.updatePadding(top = statusBars.top)
            insets
        }

        sourceUri = intent.getParcelableExtra("uri")
        if (sourceUri == null) {
            finish()
            return
        }

        loadSourceBitmap()

        binding.toolbar.setNavigationOnClickListener { finish() }
        
        binding.btnRotateLeft.setOnClickListener { rotateImage(-90f) }
        binding.btnRotateRight.setOnClickListener { rotateImage(90f) }
        
        binding.filterOriginal.setOnClickListener { applyFilter(ImageFilterEngine.FilterType.ORIGINAL) }
        binding.filterDocument.setOnClickListener { applyFilter(ImageFilterEngine.FilterType.DOCUMENT) }
        binding.filterGrayscale.setOnClickListener { applyFilter(ImageFilterEngine.FilterType.GRAYSCALE) }
        binding.filterBW.setOnClickListener { applyFilter(ImageFilterEngine.FilterType.BW) }

        binding.btnSaveCrop.setOnClickListener {
            saveCroppedImage()
        }
    }

    private fun loadSourceBitmap() {
        try {
            val inputStream = contentResolver.openInputStream(sourceUri!!)
            currentBitmap = BitmapFactory.decodeStream(inputStream)
            inputStream?.close()
            
            updatePreview()
        } catch (e: Exception) {
            Toast.makeText(this, "Failed to load image", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun rotateImage(degrees: Float) {
        rotationDegrees = (rotationDegrees + degrees) % 360f
        updatePreview()
    }

    private fun applyFilter(type: ImageFilterEngine.FilterType) {
        currentFilter = type
        updatePreview()
    }

    private fun updatePreview() {
        val bitmap = currentBitmap ?: return
        
        var processed = if (currentFilter != ImageFilterEngine.FilterType.ORIGINAL) {
            ImageFilterEngine.applyFilter(bitmap, currentFilter)
        } else {
            bitmap
        }

        if (rotationDegrees != 0f) {
            val matrix = Matrix().apply { postRotate(rotationDegrees) }
            processed = Bitmap.createBitmap(processed, 0, 0, processed.width, processed.height, matrix, true)
        }

        binding.ivCropSource.setImageBitmap(processed)
        
        binding.ivCropSource.post {
            val drawable = binding.ivCropSource.drawable
            if (drawable != null) {
                val drawableWidth = drawable.intrinsicWidth.toFloat()
                val drawableHeight = drawable.intrinsicHeight.toFloat()
                val viewWidth = binding.ivCropSource.width.toFloat()
                val viewHeight = binding.ivCropSource.height.toFloat()

                val scale = Math.min(viewWidth / drawableWidth, viewHeight / drawableHeight)
                val displayedWidth = drawableWidth * scale
                val displayedHeight = drawableHeight * scale
                val left = (viewWidth - displayedWidth) / 2
                val top = (viewHeight - displayedHeight) / 2
                
                binding.cropOverlay.setImageRect(RectF(left, top, left + displayedWidth, top + displayedHeight))
            }
        }
    }

    private fun saveCroppedImage() {
        try {
            val bitmap = currentBitmap ?: return
            
            // 1. Apply Filter
            var processed = if (currentFilter != ImageFilterEngine.FilterType.ORIGINAL) {
                ImageFilterEngine.applyFilter(bitmap, currentFilter)
            } else {
                bitmap
            }

            // 2. Apply Rotation
            if (rotationDegrees != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDegrees) }
                processed = Bitmap.createBitmap(processed, 0, 0, processed.width, processed.height, matrix, true)
            }

            // 3. Apply Crop
            val overlayRect = binding.cropOverlay.getCropRect()
            
            val drawable = binding.ivCropSource.drawable
            val drawableWidth = drawable.intrinsicWidth.toFloat()
            val drawableHeight = drawable.intrinsicHeight.toFloat()
            val viewWidth = binding.ivCropSource.width.toFloat()
            val viewHeight = binding.ivCropSource.height.toFloat()
            
            val scale = Math.min(viewWidth / drawableWidth, viewHeight / drawableHeight)
            val displayedWidth = drawableWidth * scale
            val displayedHeight = drawableHeight * scale
            val left = (viewWidth - displayedWidth) / 2
            val top = (viewHeight - displayedHeight) / 2
            
            val displayRect = RectF(left, top, left + displayedWidth, top + displayedHeight)

            val bitmapLeft = ((overlayRect.left - displayRect.left) / displayRect.width() * processed.width).toInt().coerceIn(0, processed.width)
            val bitmapTop = ((overlayRect.top - displayRect.top) / displayRect.height() * processed.height).toInt().coerceIn(0, processed.height)
            val bitmapWidth = (overlayRect.width() / displayRect.width() * processed.width).toInt().coerceIn(1, processed.width - bitmapLeft)
            val bitmapHeight = (overlayRect.height() / displayRect.height() * processed.height).toInt().coerceIn(1, processed.height - bitmapTop)

            val croppedBitmap = Bitmap.createBitmap(processed, bitmapLeft, bitmapTop, bitmapWidth, bitmapHeight)
            
            val resultFile = File(cacheDir, "edited_${System.currentTimeMillis()}.jpg")
            val fos = FileOutputStream(resultFile)
            croppedBitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
            fos.close()
            
            val resultIntent = Intent()
            resultIntent.putExtra("croppedUri", Uri.fromFile(resultFile).toString())
            setResult(Activity.RESULT_OK, resultIntent)
            finish()
        } catch (e: Exception) {
            Toast.makeText(this, "Save failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
