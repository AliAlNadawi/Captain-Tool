package io.captain.tools.ui.widget

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View

class SparklineView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val dataPoints = mutableListOf<Float>()
    private var maxDataPoints = 30
    
    private val linePaint = Paint().apply {
        color = Color.CYAN
        style = Paint.Style.STROKE
        strokeWidth = 3f
        isAntiAlias = true
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    
    private val fillPaint = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = true
    }
    
    private val path = Path()
    private val fillPath = Path()

    fun setLineColor(color: Int) {
        linePaint.color = color
        fillPaint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), 
            color, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        fillPaint.alpha = 60
        invalidate()
    }

    fun addDataPoint(value: Float) {
        dataPoints.add(value)
        if (dataPoints.size > maxDataPoints) {
            dataPoints.removeAt(0)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (dataPoints.size < 2) return

        path.reset()
        fillPath.reset()

        val widthPerPoint = width.toFloat() / (maxDataPoints - 1)
        val heightFactor = height.toFloat() / 100f

        var lastX = 0f
        var lastY = height - (dataPoints[0] * heightFactor)
        
        path.moveTo(lastX, lastY)
        fillPath.moveTo(0f, height.toFloat())
        fillPath.lineTo(lastX, lastY)

        for (i in 1 until dataPoints.size) {
            val nextX = i * widthPerPoint
            val nextY = height - (dataPoints[i] * heightFactor)
            
            // Cubic bezier for smoothing
            val cp1x = lastX + (nextX - lastX) / 2f
            path.cubicTo(cp1x, lastY, cp1x, nextY, nextX, nextY)
            fillPath.cubicTo(cp1x, lastY, cp1x, nextY, nextX, nextY)
            
            lastX = nextX
            lastY = nextY
        }

        canvas.drawPath(path, linePaint)
        
        fillPath.lineTo(lastX, height.toFloat())
        fillPath.close()
        canvas.drawPath(fillPath, fillPaint)
    }
}
