package io.captain.tools.core

import io.captain.tools.core.system.TaskScheduler
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Environment
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfCreatorEngine {

    data class PdfTemplate(
        val name: String,
        val showBorder: Boolean = false,
        val headerText: String? = null,
        val footerText: String? = null,
        val showPageNumbers: Boolean = true,
        val margin: Float = 50f,
        val pageWidthPoints: Int = 595, // Default A4
        val pageHeightPoints: Int = 842,
        val headerLogo: Bitmap? = null
    )

    /**
     * Compatibility wrapper for simple text PDF creation
     */
    fun createPdfFromText(
        context: Context,
        text: String,
        fileName: String,
        fontSize: Float = 14f,
        isPortrait: Boolean = true,
        onComplete: (File?) -> Unit
    ) {
        createPdfFromRichText(
            context,
            text,
            fileName,
            PdfTemplate("Simple"),
            fontSize,
            isPortrait,
            null,
            Layout.Alignment.ALIGN_NORMAL,
            onComplete
        )
    }

    fun createPdfFromRichText(
        context: Context,
        content: CharSequence, // Supports Spanned/Rich Text
        fileName: String,
        template: PdfTemplate,
        fontSize: Float = 14f,
        isPortrait: Boolean = true,
        destinationDir: File? = null,
        alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
        onComplete: (File?) -> Unit
    ) {
        TaskScheduler.submit(object : TaskScheduler.Task("Generate Rich PDF", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    val document = PdfDocument()
                    
                    val pageWidth = if (isPortrait) template.pageWidthPoints else template.pageHeightPoints
                    val pageHeight = if (isPortrait) template.pageHeightPoints else template.pageWidthPoints
                    
                    val textPaint = TextPaint().apply {
                        this.textSize = fontSize * context.resources.displayMetrics.density
                        isAntiAlias = true
                        color = Color.BLACK
                    }

                    val metaPaint = Paint().apply {
                        this.textSize = 10f * context.resources.displayMetrics.density
                        isAntiAlias = true
                        color = Color.GRAY
                    }

                    val borderPaint = Paint().apply {
                        color = Color.LTGRAY
                        style = Paint.Style.STROKE
                        strokeWidth = 1f
                    }

                    // Use StaticLayout.Builder to preserve spans (colors, styles)
                    val margin = template.margin
                    val contentWidth = pageWidth - (margin * 2)
                    
                    // Determine alignment: priority to user selection, fallback to RTL detection
                    val finalAlignment = if (alignment != Layout.Alignment.ALIGN_NORMAL) {
                        alignment
                    } else {
                        val isRtl = content.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' }
                        if (isRtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
                    }

                    // Create StaticLayout using the Builder to properly handle Spanned content
                    val staticLayout = StaticLayout.Builder.obtain(content, 0, content.length, textPaint, contentWidth.toInt())
                        .setAlignment(finalAlignment)
                        .setLineSpacing(0f, 1.2f)
                        .setIncludePad(true)
                        .build()
                    
                    val headerHeight = if (template.headerText != null) 40f else 0f
                    val footerHeight = if (template.footerText != null || template.showPageNumbers) 40f else 0f
                    val maxContentHeight = pageHeight - (margin * 2) - headerHeight - footerHeight
                    
                    var pageNumber = 1
                    var currentLine = 0
                    val lineCount = staticLayout.lineCount

                    while (currentLine < lineCount || pageNumber == 1) {
                        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                        val page = document.startPage(pageInfo)
                        val canvas: Canvas = page.canvas
                        
                        // Draw Template: Border
                        if (template.showBorder) {
                            canvas.drawRect(margin - 10, margin - 10, pageWidth - margin + 10, pageHeight - margin + 10, borderPaint)
                        }

                        // Draw Template: Header
                        template.headerText?.let {
                            canvas.drawText(it, margin, margin, metaPaint)
                        }

                        template.headerLogo?.let { logo: Bitmap ->
                            val logoWidth = 100f
                            canvas.drawBitmap(logo, null, android.graphics.RectF(pageWidth - margin - logoWidth, margin - 10f, pageWidth - margin, margin + 40f), null)
                        }
                        
                        // Calculate lines for this page
                        val startY = staticLayout.getLineTop(currentLine)
                        var endLine = currentLine
                        while (endLine < lineCount && (staticLayout.getLineBottom(endLine) - startY) <= maxContentHeight) {
                            endLine++
                        }
                        
                        // If no line fits, force at least one
                        if (endLine == currentLine && currentLine < lineCount) endLine++

                        // Draw Content with clipping for pagination
                        canvas.save()
                        canvas.translate(margin, margin + headerHeight)
                        
                        val clipBottom = if (endLine < lineCount) (staticLayout.getLineBottom(endLine - 1) - startY).toFloat() else maxContentHeight
                        canvas.clipRect(0f, 0f, contentWidth, clipBottom)
                        
                        canvas.translate(0f, -startY.toFloat())
                        staticLayout.draw(canvas)
                        canvas.restore()
                        
                        // Draw Template: Footer
                        val footerY = pageHeight - margin + 10
                        template.footerText?.let {
                            canvas.drawText(it, margin, footerY, metaPaint)
                        }
                        
                        if (template.showPageNumbers) {
                            val pageStr = "Page $pageNumber"
                            val pageStrWidth = metaPaint.measureText(pageStr)
                            canvas.drawText(pageStr, (pageWidth - pageStrWidth) / 2, footerY, metaPaint)
                        }
                        
                        document.finishPage(page)
                        currentLine = endLine
                        pageNumber++
                        
                        if (currentLine >= lineCount && pageNumber > 1) break
                    }
                    
                    val finalFileName = if (fileName.endsWith(".pdf", true)) fileName else "$fileName.pdf"
                    val finalFile = if (destinationDir != null) {
                        if (!destinationDir.exists()) destinationDir.mkdirs()
                        File(destinationDir, finalFileName)
                    } else {
                        val baseDir = File(Environment.getExternalStorageDirectory(), "z/documents")
                        if (!baseDir.exists()) baseDir.mkdirs()
                        File(baseDir, finalFileName)
                    }

                    // Delete existing file to avoid corruption
                    if (finalFile.exists()) finalFile.delete()

                    val outputStream = FileOutputStream(finalFile)
                    document.writeTo(outputStream)
                    document.close()
                    outputStream.close()
                    
                    TaskScheduler.runOnMain { onComplete(finalFile) }
                } catch (e: Exception) {
                    io.captain.tools.util.ZLog.e("Error generating PDF: ${e.message}", e)
                    TaskScheduler.runOnMain { onComplete(null) }
                }
            }
        })
    }
}
