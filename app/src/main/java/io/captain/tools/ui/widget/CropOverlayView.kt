package io.captain.tools.ui.widget

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

class CropOverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val cropRect = RectF()
    private val paint = Paint().apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    private val cornerPaint = Paint().apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val overlayPaint = Paint().apply {
        color = Color.parseColor("#88000000")
        style = Paint.Style.FILL
    }

    private var lastX = 0f
    private var lastY = 0f
    private var activeCorner = -1 // 0: Top-Left, 1: Top-Right, 2: Bottom-Right, 3: Bottom-Left, 4: Center (Move)

    private val cornerSize = 40f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Initialize crop rect to 80% of view size
        val marginW = w * 0.1f
        val marginH = h * 0.1f
        cropRect.set(marginW, marginH, w - marginW, h - marginH)
    }

    private var imageRect: RectF? = null

    fun setImageRect(rect: RectF) {
        imageRect = rect
        cropRect.set(rect)
        // Shrink a bit for better UX
        cropRect.inset(rect.width() * 0.1f, rect.height() * 0.1f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        
        val bounds = imageRect ?: RectF(0f, 0f, width.toFloat(), height.toFloat())

        // Draw darkened overlay (clipped to image bounds if available)
        canvas.save()
        canvas.clipRect(bounds)
        
        canvas.drawRect(bounds.left, bounds.top, bounds.right, cropRect.top, overlayPaint)
        canvas.drawRect(bounds.left, cropRect.bottom, bounds.right, bounds.bottom, overlayPaint)
        canvas.drawRect(bounds.left, cropRect.top, cropRect.left, cropRect.bottom, overlayPaint)
        canvas.drawRect(cropRect.right, cropRect.top, bounds.right, cropRect.bottom, overlayPaint)

        // Draw crop rectangle
        canvas.drawRect(cropRect, paint)

        // Draw corners
        canvas.drawRect(cropRect.left - cornerSize/2, cropRect.top - cornerSize/2, cropRect.left + cornerSize/2, cropRect.top + cornerSize/2, cornerPaint)
        canvas.drawRect(cropRect.right - cornerSize/2, cropRect.top - cornerSize/2, cropRect.right + cornerSize/2, cropRect.top + cornerSize/2, cornerPaint)
        canvas.drawRect(cropRect.right - cornerSize/2, cropRect.bottom - cornerSize/2, cropRect.right + cornerSize/2, cropRect.bottom + cornerSize/2, cornerPaint)
        canvas.drawRect(cropRect.left - cornerSize/2, cropRect.bottom - cornerSize/2, cropRect.left + cornerSize/2, cropRect.bottom + cornerSize/2, cornerPaint)
        
        canvas.restore()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        val bounds = imageRect ?: RectF(0f, 0f, width.toFloat(), height.toFloat())

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                lastX = x
                lastY = y
                activeCorner = getActiveCorner(x, y)
                return activeCorner != -1
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = x - lastX
                val dy = y - lastY
                
                when (activeCorner) {
                    0 -> { cropRect.left += dx; cropRect.top += dy }
                    1 -> { cropRect.right += dx; cropRect.top += dy }
                    2 -> { cropRect.right += dx; cropRect.bottom += dy }
                    3 -> { cropRect.left += dx; cropRect.bottom += dy }
                    4 -> { cropRect.offset(dx, dy) }
                }
                
                // Constraints
                if (cropRect.left < bounds.left) cropRect.left = bounds.left
                if (cropRect.top < bounds.top) cropRect.top = bounds.top
                if (cropRect.right > bounds.right) cropRect.right = bounds.right
                if (cropRect.bottom > bounds.bottom) cropRect.bottom = bounds.bottom
                
                if (cropRect.width() < 100f) {
                    if (activeCorner == 0 || activeCorner == 3) cropRect.left = cropRect.right - 100f
                    else if (activeCorner == 1 || activeCorner == 2) cropRect.right = cropRect.left + 100f
                }
                if (cropRect.height() < 100f) {
                    if (activeCorner == 0 || activeCorner == 1) cropRect.top = cropRect.bottom - 100f
                    else if (activeCorner == 2 || activeCorner == 3) cropRect.bottom = cropRect.top + 100f
                }

                lastX = x
                lastY = y
                invalidate()
            }
        }
        return super.onTouchEvent(event)
    }

    private fun getActiveCorner(x: Float, y: Float): Int {
        val threshold = 60f
        if (Math.abs(x - cropRect.left) < threshold && Math.abs(y - cropRect.top) < threshold) return 0
        if (Math.abs(x - cropRect.right) < threshold && Math.abs(y - cropRect.top) < threshold) return 1
        if (Math.abs(x - cropRect.right) < threshold && Math.abs(y - cropRect.bottom) < threshold) return 2
        if (Math.abs(x - cropRect.left) < threshold && Math.abs(y - cropRect.bottom) < threshold) return 3
        if (cropRect.contains(x, y)) return 4
        return -1
    }

    fun getCropRect(): RectF = cropRect
}
