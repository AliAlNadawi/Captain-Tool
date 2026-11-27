package io.captain.tools.ui.tools.cleaner

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

class CircularProgressView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x1AFFFFFF.toInt() // Subtle white/grey track
        style = Paint.Style.STROKE
        strokeWidth = 12f
        strokeCap = Paint.Cap.ROUND
    }

    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF80D8FF.toInt() // Matching colorAccent
        style = Paint.Style.STROKE
        strokeWidth = 12f
        strokeCap = Paint.Cap.ROUND
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x3380D8FF.toInt() // Transparent accent for glow
        style = Paint.Style.STROKE
        strokeWidth = 20f
        strokeCap = Paint.Cap.ROUND
    }

    private val oval = RectF()
    private var progress: Float = 0f
    private val startAngle = -90f

    fun setProgress(value: Float) {
        progress = value.coerceIn(0f, 100f)
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val padding = 20f
        oval.set(padding, padding, width - padding, height - padding)

        // Draw track
        canvas.drawArc(oval, 0f, 360f, false, trackPaint)

        // Draw glow and progress
        val sweepAngle = (progress / 100f) * 360f
        if (sweepAngle > 0) {
            canvas.drawArc(oval, startAngle, sweepAngle, false, glowPaint)
            canvas.drawArc(oval, startAngle, sweepAngle, false, progressPaint)
        }
    }
}
