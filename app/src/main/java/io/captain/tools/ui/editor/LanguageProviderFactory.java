package io.captain.tools.ui.editor;

import android.content.Context;
import io.github.rosemoe.sora.lang.Language;
import io.captain.tools.ui.editor.engine.TextMateHub;

/**
 * Maps file extensions to Sora Editor Language implementations using TextMate Engine.
 */
public class LanguageProviderFactory {

    public static Language getLanguage(Context context, String fileName) {
        if (fileName == null) return TextMateHub.INSTANCE.createLanguage(context, "txt");
        return TextMateHub.INSTANCE.createLanguage(context, fileName);
    }
}
