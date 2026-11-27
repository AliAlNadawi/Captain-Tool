package io.captain.tools.ui.editor.engine

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.EditorRenderer

/**
 * CaptainEngine Core View - TextMate Theme & Highlighting Integration.
 * Styled to mirror MT Manager's Gutter Panel and Line Divider Line.
 */
class CaptainEditorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : CodeEditor(context, attrs, defStyleAttr) {

    companion object {
        const val COLOR_DIRECTIVE = 101
        const val COLOR_INSTRUCTION = 102
        const val COLOR_REGISTER = 103
        const val COLOR_TYPE = 104
        const val COLOR_METHOD = 105
        const val COLOR_MD_HEADER = 106
        const val COLOR_MD_BOLD = 107
        const val COLOR_MD_ITALIC = 108
        const val COLOR_MD_LINK = 109
        const val COLOR_MD_KEYWORD = 110
        const val COLOR_LABEL = 111
        const val COLOR_IMPORT = 112
        const val COLOR_ACCESS = 113
        const val COLOR_STRING = 114
        const val COLOR_NUMBER = 115
    }

    init {
        setupCaptainTheme()
        isLineNumberEnabled = true
        isHighlightCurrentLine = true
        setTextSize(14f)

        val density = context.resources.displayMetrics.density
        setDividerWidth(1.5f * density)
        setDividerMargin(0f, 0f)

        // --- SMART ADAPTIVE WORD WRAP ---
        setWordwrap(true, true, true)
        setNonPrintablePaintingFlags(nonPrintablePaintingFlags or FLAG_DRAW_SOFT_WRAP)

        // Default Typeface for correct Arabic shaping & performance
        typefaceText = Typeface.DEFAULT
        isLigatureEnabled = true

        isScalable = true
        setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)

        setLineSpacing(2f, 1.2f)

        getTextPaint().apply {
            isAntiAlias = true
            isSubpixelText = true
            isElegantTextHeight = true
            textLocale = java.util.Locale("ar")
        }

        isHighlightBracketPair = true
        setCursorAnimationEnabled(true)
        setSoftKeyboardEnabled(true)

        isStickyTextSelection = true
        setCursorWidth(2.5f * density)

        tabWidth = 4
    }

    override fun setColorScheme(colorScheme: io.github.rosemoe.sora.widget.schemes.EditorColorScheme) {
        TextMateHub.applyMtManagerPalette(colorScheme)
        super.setColorScheme(colorScheme)
    }

    fun setupCaptainTheme() {
        colorScheme = TextMateHub.getColorScheme(context)
        invalidate()
    }

    fun applyDalvikusTheme() {
        setupCaptainTheme()
    }

    override fun onCreateRenderer(): EditorRenderer {
        return CaptainRenderer(this)
    }

    inner class CaptainRenderer(editor: CodeEditor) : EditorRenderer(editor)

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN,
            android.view.MotionEvent.ACTION_POINTER_DOWN,
            android.view.MotionEvent.ACTION_MOVE -> {
                var p = parent
                while (p != null) {
                    p.requestDisallowInterceptTouchEvent(true)
                    p = p.parent
                }
            }
            android.view.MotionEvent.ACTION_UP,
            android.view.MotionEvent.ACTION_CANCEL -> {
                var p = parent
                while (p != null) {
                    p.requestDisallowInterceptTouchEvent(false)
                    p = p.parent
                }
            }
        }
        return super.onTouchEvent(event)
    }
}
