package io.captain.tools.ui.editor.engine

import android.content.Context
import android.graphics.Color
import io.captain.tools.util.ZLog
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.Language
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import org.eclipse.tm4e.core.registry.IGrammarSource
import org.eclipse.tm4e.core.registry.IThemeSource
import java.io.InputStreamReader

object TextMateHub {

    private const val TAG = "TextMateHub"
    private var isInitialized = false
    private var textMateColorScheme: EditorColorScheme? = null

    @Synchronized
    fun init(context: Context) {
        if (isInitialized) return
        try {
            FileProviderRegistry.getInstance().addFileProvider(AssetsFileResolver(context.assets))

            val registry = ThemeRegistry.getInstance()
            val themeName = "mt_dark_pro.json"
            val themeSource = IThemeSource.fromInputStream(
                context.assets.open("editor/themes/$themeName"),
                themeName,
                null
            )
            registry.loadTheme(themeSource)
            registry.setTheme(themeName)

            val scheme = TextMateColorScheme.create(registry)

            applyMtManagerPalette(scheme)

            textMateColorScheme = scheme

            isInitialized = true
            ZLog.i("TextMate Theme '$themeName' Initialized Successfully.")
        } catch (e: Exception) {
            ZLog.e("Failed to initialize TextMate Theme", e)
        }
    }

    fun applyMtManagerPalette(scheme: EditorColorScheme) {
        // --- MT MANAGER STYLE GUTTER & LINE DIVIDER PALETTE ---
        scheme.setColor(EditorColorScheme.WHOLE_BACKGROUND, Color.parseColor("#FF18191B"))        // Deep dark code editor canvas
        scheme.setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, Color.parseColor("#FF222428")) // Distinct lighter charcoal gray Gutter Panel
        scheme.setColor(EditorColorScheme.LINE_NUMBER, Color.parseColor("#FF727984"))            // Muted Line Numbers
        scheme.setColor(EditorColorScheme.LINE_NUMBER_CURRENT, Color.parseColor("#FFE6EDE3"))    // Active Line Number Text
        scheme.setColor(EditorColorScheme.LINE_DIVIDER, Color.parseColor("#FF585E6A"))           // Bright, crisp gray vertical divider line
        scheme.setColor(EditorColorScheme.CURRENT_LINE, Color.parseColor("#283C4452"))          // Soft active line highlight background
        scheme.setColor(EditorColorScheme.SELECTION_INSERT, Color.parseColor("#403B82F6"))       // Selection Background
        scheme.setColor(EditorColorScheme.SELECTION_HANDLE, Color.parseColor("#FF3B82F6"))       // Selection Handle
    }

    fun getColorScheme(context: Context): EditorColorScheme {
        if (!isInitialized) init(context)
        val scheme = textMateColorScheme ?: EditorColorScheme()
        applyMtManagerPalette(scheme)
        return scheme
    }

    fun createLanguage(context: Context, extension: String): Language {
        if (!isInitialized) init(context)
        val ext = extension.lowercase().removePrefix(".")

        return try {
            val themeName = "mt_dark_pro.json"
            val themeSource = IThemeSource.fromInputStream(
                context.assets.open("editor/themes/$themeName"),
                themeName,
                null
            )

            val grammarPath = "editor/languages/smali/smali.tmLanguage.json"

            TextMateLanguage.create(
                IGrammarSource.fromInputStream(
                    context.assets.open(grammarPath),
                    grammarPath,
                    null
                ),
                InputStreamReader(context.assets.open("editor/languages/smali/language-configuration.json")),
                themeSource
            )
        } catch (e: Exception) {
            ZLog.e("TextMateHub: Failed to load language for $extension", e)
            EmptyLanguage()
        }
    }
}
