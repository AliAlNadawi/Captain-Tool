package io.captain.tools.ui.editor.engine

import android.os.Bundle
import io.github.rosemoe.sora.lang.Language
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager
import io.github.rosemoe.sora.lang.completion.CompletionCancelledException
import io.github.rosemoe.sora.lang.completion.CompletionPublisher
import io.github.rosemoe.sora.lang.format.Formatter
import io.github.rosemoe.sora.lang.smartEnter.NewlineHandler
import io.github.rosemoe.sora.lang.styling.MappedSpans
import io.github.rosemoe.sora.lang.styling.Span
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.text.CharPosition
import io.github.rosemoe.sora.text.Content
import io.github.rosemoe.sora.text.ContentReference
import io.github.rosemoe.sora.text.TextRange
import io.github.rosemoe.sora.widget.SymbolPairMatch
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

/**
 * Base language implementation in Kotlin.
 */
open class TextLanguage : Language {

    override fun getAnalyzeManager(): AnalyzeManager {
        return object : SimpleAnalyzeManager<Any?>() {
            override fun analyze(text: StringBuilder, delegate: Delegate<Any?>): Styles {
                val styles = Styles()
                val builder = MappedSpans.Builder()
                val lines = text.toString().split("\n")
                for (i in lines.indices) {
                    builder.add(i, Span.obtain(0, io.github.rosemoe.sora.lang.styling.TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL)))
                }
                styles.spans = builder.build()
                return styles
            }
        }
    }

    override fun getInterruptionLevel(): Int = Language.INTERRUPTION_LEVEL_NONE

    @Throws(CompletionCancelledException::class)
    override fun requireAutoComplete(
        content: ContentReference,
        position: CharPosition,
        publisher: CompletionPublisher,
        extraArguments: Bundle
    ) {
    }

    override fun getIndentAdvance(content: ContentReference, line: Int, column: Int): Int = 0

    override fun useTab(): Boolean = true

    override fun getFormatter(): Formatter {
        return object : Formatter {
            override fun format(text: Content, cursorRange: TextRange) {}
            override fun formatRegion(text: Content, rangeToFormat: TextRange, cursorRange: TextRange) {}
            override fun setReceiver(receiver: Formatter.FormatResultReceiver?) {}
            override fun isRunning(): Boolean = false
            override fun destroy() {}
        }
    }

    override fun getSymbolPairs(): SymbolPairMatch {
        return SymbolPairMatch().apply {
            putPair('(', SymbolPairMatch.SymbolPair("(", ")"))
            putPair('[', SymbolPairMatch.SymbolPair("[", "]"))
            putPair('{', SymbolPairMatch.SymbolPair("{", "}"))
            putPair('"', SymbolPairMatch.SymbolPair("\"", "\""))
            putPair('\'', SymbolPairMatch.SymbolPair("'", "'"))
            putPair('<', SymbolPairMatch.SymbolPair("<", ">"))
        }
    }

    override fun getNewlineHandlers(): Array<NewlineHandler>? = null

    override fun destroy() {}
}
