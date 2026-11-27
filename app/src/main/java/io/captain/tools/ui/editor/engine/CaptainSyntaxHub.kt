package io.captain.tools.ui.editor.engine

import android.content.Context
import io.github.rosemoe.sora.lang.Language

/**
 * CaptainSyntaxHub - Uses TextMateHub for rich TextMate syntax highlighting.
 */
class CaptainSyntaxHub(private val context: Context) {

    fun getLanguageForFile(fileName: String): Language {
        return TextMateHub.createLanguage(context, fileName)
    }
}
