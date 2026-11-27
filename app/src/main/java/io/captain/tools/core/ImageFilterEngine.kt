package io.captain.tools.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint

object ImageFilterEngine {

    enum class FilterType {
        ORIGINAL,
        DOCUMENT,
        BW,
        GRAYSCALE
    }

    fun applyFilter(source: Bitmap, type: FilterType): Bitmap {
        if (type == FilterType.ORIGINAL) return source

        val config = source.config ?: Bitmap.Config.ARGB_8888
        val result = Bitmap.createBitmap(source.width, source.height, config)
        val canvas = Canvas(result)
        val paint = Paint()

        val cm = ColorMatrix()
        when (type) {
            FilterType.GRAYSCALE -> {
                cm.setSaturation(0f)
            }
            FilterType.BW -> {
                // High contrast Grayscale
                val contrast = 2.0f
                val translate = -128f * contrast + 128f
                cm.set(floatArrayOf(
                    contrast, 0f, 0f, 0f, translate,
                    0f, contrast, 0f, 0f, translate,
                    0f, 0f, contrast, 0f, translate,
                    0f, 0f, 0f, 1f, 0f
                ))
                val gray = ColorMatrix()
                gray.setSaturation(0f)
                cm.postConcat(gray)
            }
            FilterType.DOCUMENT -> {
                // Magic Color: Professional document enhancement
                val contrast = 1.6f
                val brightness = 40f
                cm.set(floatArrayOf(
                    contrast, 0f, 0f, 0f, brightness,
                    0f, contrast, 0f, 0f, brightness,
                    0f, 0f, contrast, 0f, brightness,
                    0f, 0f, 0f, 1f, 0f
                ))
            }
            else -> {}
        }

        paint.colorFilter = ColorMatrixColorFilter(cm)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return result
    }
}
