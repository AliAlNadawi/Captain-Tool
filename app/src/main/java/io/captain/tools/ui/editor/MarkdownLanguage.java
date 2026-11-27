package io.captain.tools.ui.editor;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.captain.tools.ui.editor.engine.CaptainEditorView;
import io.github.rosemoe.sora.lang.Language;
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager;
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager;
import io.github.rosemoe.sora.lang.completion.CompletionPublisher;
import io.github.rosemoe.sora.lang.format.Formatter;
import io.github.rosemoe.sora.lang.smartEnter.NewlineHandler;
import io.github.rosemoe.sora.lang.styling.Span;
import io.github.rosemoe.sora.lang.styling.Styles;
import io.github.rosemoe.sora.lang.styling.MappedSpans;
import io.github.rosemoe.sora.text.CharPosition;
import io.github.rosemoe.sora.text.Content;
import io.github.rosemoe.sora.text.ContentReference;
import io.github.rosemoe.sora.text.TextRange;
import io.github.rosemoe.sora.widget.SymbolPairMatch;
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme;

public class MarkdownLanguage implements Language {

    private final MarkdownAnalyzeManager analyzeManager = new MarkdownAnalyzeManager();

    @NonNull
    @Override
    public AnalyzeManager getAnalyzeManager() {
        return analyzeManager;
    }

    @Override
    public int getInterruptionLevel() {
        return INTERRUPTION_LEVEL_SLIGHT;
    }

    @Override
    public void requireAutoComplete(@NonNull ContentReference content, @NonNull CharPosition position, @NonNull CompletionPublisher publisher, @NonNull Bundle extra) {
    }

    @Override
    public int getIndentAdvance(@NonNull ContentReference content, int line, int column) {
        return 0;
    }

    @Override
    public boolean useTab() {
        return false;
    }

    @NonNull
    @Override
    public Formatter getFormatter() {
        return new Formatter() {
            @Override public void format(@NonNull Content text, @NonNull TextRange range) {}
            @Override public void formatRegion(@NonNull Content text, @NonNull TextRange range, @NonNull TextRange region) {}
            @Override public void setReceiver(FormatResultReceiver receiver) {}
            @Override public boolean isRunning() { return false; }
            @Override public void destroy() {}
        };
    }

    @Override
    public SymbolPairMatch getSymbolPairs() {
        return null;
    }

    @Nullable
    @Override
    public NewlineHandler[] getNewlineHandlers() {
        return null;
    }

    @Override
    public void destroy() {
    }

    private static class MarkdownAnalyzeManager extends SimpleAnalyzeManager<Object> {
        private static final Pattern PATTERN = Pattern.compile(
                "(^#{1,6}.*)|" +                                // 1: Headers
                "(\\*{2}.*?\\*{2}|_{2}.*?_{2})|" +              // 2: Bold
                "(\\*(?!\\*).*?\\*|_(?!_).*?_)|" +              // 3: Italic
                "(\\[.*?\\]\\(.*?\\))|" +                       // 4: Links
                "(^\\s*[\\*\\-\\+]\\s+|\\d+\\.\\s+)|" +         // 5: Lists
                "(^>.*)|" +                                     // 6: Quotes
                "(`.*?`|(?s)```.*?```)|" +                      // 7: Code
                "(\\b(?:Keyword|الكلمة المفتاحية):\\s*\\**.*?\\**)" // 8: Result Highlight
        );

        @Override
        protected Styles analyze(StringBuilder text, Delegate<Object> delegate) {
            Styles styles = new Styles();
            MappedSpans.Builder builder = new MappedSpans.Builder();
            
            int line = 0;
            int lineStart = 0;
            int len = text.length();
            
            for (int i = 0; i <= len; i++) {
                if (delegate.isCancelled()) return null;
                
                boolean isEnd = (i == len);
                boolean isNewline = (!isEnd && text.charAt(i) == '\n');
                
                if (isNewline || isEnd) {
                    String lineText = text.substring(lineStart, i);
                    Matcher m = PATTERN.matcher(lineText);
                    
                    int lastAddedEnd = 0;
                    boolean found = false;
                    
                    while (m.find()) {
                        if (m.start() > lastAddedEnd) {
                            builder.add(line, Span.obtain(lastAddedEnd, EditorColorScheme.TEXT_NORMAL));
                        }
                        
                        int colorType = EditorColorScheme.TEXT_NORMAL;
                        if (m.group(1) != null) colorType = CaptainEditorView.COLOR_MD_HEADER;
                        else if (m.group(2) != null) colorType = CaptainEditorView.COLOR_MD_BOLD;
                        else if (m.group(3) != null) colorType = CaptainEditorView.COLOR_MD_ITALIC;
                        else if (m.group(4) != null) colorType = CaptainEditorView.COLOR_MD_LINK;
                        else if (m.group(5) != null) colorType = EditorColorScheme.KEYWORD;
                        else if (m.group(6) != null) colorType = EditorColorScheme.COMMENT;
                        else if (m.group(7) != null) colorType = CaptainEditorView.COLOR_INSTRUCTION;
                        else if (m.group(8) != null) colorType = CaptainEditorView.COLOR_MD_KEYWORD;
                        
                        builder.add(line, Span.obtain(m.start(), colorType));
                        lastAddedEnd = m.end();
                        found = true;
                    }
                    
                    if (!found || lastAddedEnd < lineText.length()) {
                        builder.add(line, Span.obtain(lastAddedEnd, EditorColorScheme.TEXT_NORMAL));
                    }
                    
                    line++;
                    lineStart = i + 1;
                }
            }

            styles.spans = builder.build();
            return styles;
        }
    }
}
