package io.captain.tools.ui.editor.engine

import android.content.Context
import android.os.Bundle
import io.captain.tools.util.ZLog
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.Language
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.completion.CompletionPublisher
import io.github.rosemoe.sora.lang.format.Formatter
import io.github.rosemoe.sora.lang.smartEnter.NewlineHandler
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver
import io.github.rosemoe.sora.text.CharPosition
import io.github.rosemoe.sora.text.ContentReference
import io.github.rosemoe.sora.widget.SymbolPairMatch
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import org.eclipse.tm4e.core.registry.IGrammarSource
import org.eclipse.tm4e.core.registry.IThemeSource
import java.io.InputStreamReader

/**
 * Smali Language Provider using TextMate Engine & mt_dark_pro Theme.
 */
class SmaliLanguage : Language {

    companion object {
        private const val TAG = "SmaliLanguage"
        private var internalLanguage: TextMateLanguage? = null
        private var internalColorScheme: EditorColorScheme? = null
        private var isInitialized = false

        @JvmStatic
        @Synchronized
        fun init(context: Context) {
            if (isInitialized && internalLanguage != null) return
            try {
                // 1. Register Assets Resolver FIRST
                val registry = ThemeRegistry.getInstance()
                FileProviderRegistry.getInstance().addFileProvider(AssetsFileResolver(context.assets))

                // 2. Load Theme mt_dark_pro.json
                val themeName = "mt_dark_pro.json"
                val themeSource = IThemeSource.fromInputStream(
                    context.assets.open("editor/themes/$themeName"),
                    themeName,
                    null
                )
                registry.loadTheme(themeSource)
                registry.setTheme(themeName)

                val scheme = TextMateColorScheme.create(registry)
                TextMateHub.applyMtManagerPalette(scheme)
                internalColorScheme = scheme

                // 3. Create Language from TextMate Grammar
                val grammarSource = IGrammarSource.fromInputStream(
                    context.assets.open("editor/languages/smali/smali.tmLanguage.json"),
                    "smali.tmLanguage.json",
                    null
                )
                val configReader = InputStreamReader(context.assets.open("editor/languages/smali/language-configuration.json"))

                internalLanguage = TextMateLanguage.create(grammarSource, configReader, themeSource)

                isInitialized = true
                ZLog.i("TextMate Smali Engine Initialized Successfully!")
            } catch (e: Exception) {
                ZLog.e("Failed to initialize Smali TextMate Engine", e)
            }
        }

        @JvmStatic
        fun getColorScheme(): EditorColorScheme? {
            return internalColorScheme
        }

        @JvmStatic
        fun warmUp() {}
    }

    override fun getAnalyzeManager(): AnalyzeManager {
        return internalLanguage?.analyzeManager ?: EmptyLanguage.EmptyAnalyzeManager.INSTANCE
    }

    override fun requireAutoComplete(
        content: ContentReference,
        position: CharPosition,
        publisher: CompletionPublisher,
        extraArguments: Bundle
    ) {
        internalLanguage?.requireAutoComplete(content, position, publisher, extraArguments)
    }

    override fun getInterruptionLevel(): Int {
        return internalLanguage?.interruptionLevel ?: Language.INTERRUPTION_LEVEL_NONE
    }

    override fun getIndentAdvance(content: ContentReference, line: Int, column: Int): Int {
        return internalLanguage?.getIndentAdvance(content, line, column) ?: 0
    }

    override fun useTab(): Boolean {
        return internalLanguage?.useTab() ?: true
    }

    override fun getFormatter(): Formatter {
        return internalLanguage?.formatter ?: EmptyLanguage.EmptyFormatter.INSTANCE
    }

    override fun getSymbolPairs(): SymbolPairMatch? {
        return internalLanguage?.symbolPairs ?: EmptyLanguage.EMPTY_SYMBOL_PAIRS
    }

    override fun getNewlineHandlers(): Array<NewlineHandler>? {
        return internalLanguage?.newlineHandlers ?: arrayOf()
    }

    override fun destroy() {
    }
}
