package io.captain.tools.ui.editor.engine

import android.content.Context
import io.github.rosemoe.sora.lang.Language
import java.io.File
import java.util.Locale

object AdvancedLanguageFactory {

    fun createLanguage(context: Context, file: File): Language {
        val ext = file.extension.lowercase(Locale.ROOT)
        return TextMateHub.createLanguage(context, ext)
    }

    fun createLanguage(context: Context, fileName: String): Language {
        val ext = fileName.substringAfterLast('.', "")
        return TextMateHub.createLanguage(context, ext)
    }
}
