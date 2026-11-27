package io.captain.tools.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import io.captain.tools.R
import io.captain.tools.model.InfoModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

object ReportGenerator {

    suspend fun generatePdfReport(context: Context): File? = withContext(Dispatchers.IO) {
        ZLog.i("ReportGenerator: PDF generation disabled.")
        return@withContext null
    }

    private fun drawTextAligned(canvas: Canvas, text: String, x: Float, y: Float, paint: TextPaint, width: Float, isRtl: Boolean) {
        if (isRtl) {
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText(text, x + width, y, paint)
        } else {
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(text, x, y, paint)
        }
    }

    suspend fun generateTextReport(context: Context): String = withContext(Dispatchers.IO) {
        return@withContext "Report generation disabled."
    }
}
