@file:JvmName("UIUtils")

package io.captain.tools.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

import android.graphics.Color
import android.os.Build
import android.view.Window
import androidx.core.view.WindowInsetsControllerCompat

/**
 * تحويل Drawable إلى Bitmap مع التحكم في الحجم.
 */
fun Drawable?.toBitmap(size: Int): Bitmap? {
    if (this == null) return null

    if (this is BitmapDrawable) {
        val b = bitmap
        if (b.width == size && b.height == size) return b
        return Bitmap.createScaledBitmap(b, size, size, true)
    }

    return try {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        setBounds(0, 0, size, size)
        draw(canvas)
        bitmap
    } catch (e: Throwable) {
        // Catch both OOM and Exception on old devices
        null
    }
}

/**
 * Compatible method to set status bar color.
 */
fun Window.setStatusBarColorCompat(color: Int, isLight: Boolean) {
    statusBarColor = color
    val decorView = decorView
    WindowInsetsControllerCompat(this, decorView).isAppearanceLightStatusBars = isLight
}

/**
 * Java Compatibility: UIUtils.drawableToBitmap(drawable, size)
 */
@JvmName("drawableToBitmap")
fun drawableToBitmap(drawable: Drawable?, size: Int): Bitmap? = drawable.toBitmap(size)

/**
 * Show soft keyboard for the given view.
 */
@JvmName("showKeyboard")
fun showKeyboard(view: android.view.View) {
    view.post {
        val imm = view.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.showSoftInput(view, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
    }
}

/**
 * Set card radius for MaterialCardView.
 */
@JvmName("setCardRadius")
fun setCardRadius(cardView: com.google.android.material.card.MaterialCardView, topRadius: Float, bottomRadius: Float) {
    val shapeBuilder = cardView.shapeAppearanceModel
        .toBuilder()
        .setTopLeftCornerSize(com.google.android.material.shape.AbsoluteCornerSize(topRadius))
        .setTopRightCornerSize(com.google.android.material.shape.AbsoluteCornerSize(topRadius))
        .setBottomLeftCornerSize(com.google.android.material.shape.AbsoluteCornerSize(bottomRadius))
        .setBottomRightCornerSize(com.google.android.material.shape.AbsoluteCornerSize(bottomRadius))
    cardView.shapeAppearanceModel = shapeBuilder.build()
}

