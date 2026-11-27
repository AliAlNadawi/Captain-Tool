package io.captain.tools.ui.editor.engine

import android.content.Context
import io.captain.tools.util.ZLog
import io.github.rosemoe.sora.lang.completion.CompletionItem
import io.github.rosemoe.sora.lang.completion.SimpleCompletionItem
import io.github.rosemoe.sora.text.ContentReference
import org.json.JSONArray
import org.json.JSONObject

/**
 * CaptainCompletionProvider - Provides intelligent suggestions for Smali, ARM, and other languages.
 * Synthesis of MH-TextEditor's database and Sora's completion engine.
 */
class CaptainCompletionProvider(private val context: Context) {

    private val smaliKeywords = mutableListOf<CompletionItem>()
    private val generalSnippets = mutableListOf<CompletionItem>()

    init {
        loadSmaliDatabase()
        loadGeneralSnippets()
    }

    private fun loadSmaliDatabase() {
        try {
            val jsonStr = context.assets.open("smali_instructions.json").bufferedReader().use { it.readText() }
            val array = JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                val name = array.optString(i)
                if (name.isNotEmpty()) {
                    smaliKeywords.add(SimpleCompletionItem(name, "Smali Instruction", name.length, "Smali Instruction"))
                }
            }
        } catch (e: Exception) {
            ZLog.e("CaptainCompletionProvider: Failed to load smali instructions", e)
        }
    }

    private fun loadGeneralSnippets() {
        // Essential Modding Snippets
        generalSnippets.add(SimpleCompletionItem(".method public constructor <init>()V", "Default Constructor", 36, "Snippet"))
        generalSnippets.add(SimpleCompletionItem(".method public static", "Static Method Template", 21, "Snippet"))
        generalSnippets.add(SimpleCompletionItem("invoke-static {p0}, Landroid/widget/Toast;->makeText(Landroid/content/Context;Ljava/lang/CharSequence;I)Landroid/widget/Toast;", "Toast Snippet", 112, "Snippet"))
    }

    fun getSuggestions(fileName: String, prefix: String): List<CompletionItem> {
        val ext = fileName.substringAfterLast(".", "").lowercase()
        val results = mutableListOf<CompletionItem>()

        if (ext == "smali") {
            results.addAll(smaliKeywords.filter { it.label.startsWith(prefix, ignoreCase = true) })
        }
        
        results.addAll(generalSnippets.filter { it.label.startsWith(prefix, ignoreCase = true) })

        return results
    }
}
