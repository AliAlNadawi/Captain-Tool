package io.captain.tools.core.editor

import android.content.Context
import io.captain.tools.util.ZLog
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.*
import java.util.regex.Pattern

/**
 * Advanced Translation Helper for ARSC and XML files.
 * Implementation: Captain's Way (Line-based & Cumulative Dictionary).
 */
object ManualTranslationHelper {

    private val Z_DIR = File(android.os.Environment.getExternalStorageDirectory(), "Z")
    private val MEMORY_DIR = File(Z_DIR, "Translated")
    private val BATCH_DIR = File(Z_DIR, "Batch_Translation")
    
    private const val CAPTAIN_DICT_NAME = "Captain_Translation.txt"
    
    private val AI_PROMPT = """
        # [AI TRANSLATION COMMAND]
        # 1. Ask the user for the target language.
        # 2. Translate the following strings into that language.
        # 3. Output ONLY the translated lines in the format: Number-Translation
        # 4. Do NOT add any comments, explanations, or quotes.
        # 5. Start working IMMEDIATELY after the user provides the language.
        # ------------------------------------------------------------
    """.trimIndent()

    init {
        if (!MEMORY_DIR.exists()) MEMORY_DIR.mkdirs()
        if (!BATCH_DIR.exists()) BATCH_DIR.mkdirs()
    }

    fun getCaptainDictionaryFile() = File(MEMORY_DIR, CAPTAIN_DICT_NAME)

    /**
     * Loads the cumulative dictionary.
     * Format: ORIGINAL/TRANSLATED
     */
    fun loadCaptainDictionary(): Map<String, String> {
        val dictionary = mutableMapOf<String, String>()
        val file = getCaptainDictionaryFile()
        if (file.exists()) {
            file.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                reader.forEachLine { line ->
                    if (line.contains("/")) {
                        val parts = line.split("/", limit = 2)
                        if (parts.size == 2) {
                            dictionary[parts[0].trim()] = parts[1].trim()
                        }
                    }
                }
            }
        }
        return dictionary
    }

    /**
     * Updates the cumulative dictionary without duplicates.
     */
    fun updateCaptainDictionary(original: String, translated: String) {
        val o = original.trim()
        val t = translated.trim()
        if (o.isEmpty() || t.isEmpty() || o == t) return

        val currentDict = loadCaptainDictionary()
        if (currentDict[o] == t) return

        val file = getCaptainDictionaryFile()
        file.appendText("$o/$t\n", StandardCharsets.UTF_8)
    }

    /**
     * Smart Auto-Translate for ARSC: Applications matches from Captain's Dictionary.
     */
    fun autoTranslateFromMemory(config: io.captain.tools.model.ArscConfig, modifiedStrings: MutableMap<Int, String>): Int {
        val dictionary = loadCaptainDictionary()
        if (dictionary.isEmpty()) return 0
        
        var count = 0
        for (entry in config.entries) {
            if (entry.rawDataType == 0x03 && entry.value != null) {
                val original = entry.value!!.trim()
                val translation = dictionary[original]
                if (translation != null && translation != entry.value) {
                    entry.value = translation
                    modifiedStrings[entry.rawDataValue] = translation
                    count++
                }
            }
        }
        return count
    }

    /**
     * Captain's Export for ARSC: LineNumber-OriginalText with AI Prompt.
     * Uses entry index as the line number for matching.
     */
    fun exportArscConfig(context: Context, config: io.captain.tools.model.ArscConfig): File {
        val outputFile = File(BATCH_DIR, "Translate_${config.parent.name}_${config.name}.txt")
        
        outputFile.printWriter(StandardCharsets.UTF_8).use { out ->
            out.println(AI_PROMPT)
            
            for ((index, entry) in config.entries.withIndex()) {
                if (entry.rawDataType == 0x03 && passesCaptainShield(entry.value)) {
                    // We use the list index + 1 as the reference number
                    out.println("${index + 1}-${entry.value!!}")
                }
            }
        }
        return outputFile
    }

    /**
     * Captain's Import for ARSC: Supports LineNumber-Trans and Original/Trans.
     */
    fun importArscTranslation(config: io.captain.tools.model.ArscConfig, file: File, modifiedStrings: MutableMap<Int, String>): String {
        if (!file.exists()) return "File not found"
        
        var applied = 0
        val dictionaryUpdate = mutableMapOf<String, String>()

        try {
            file.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                reader.forEachLine { line ->
                    if (line.startsWith("#") || line.isBlank()) return@forEachLine
                    
                    if (line.contains("-")) {
                        val parts = line.split("-", limit = 2)
                        val num = parts[0].trim().toIntOrNull()
                        if (num != null && num > 0 && num <= config.entries.size && parts.size == 2) {
                            val entry = config.entries[num - 1]
                            val original = entry.value ?: ""
                            val translation = parts[1].trim()
                            
                            if (translation.isNotEmpty() && translation != original) {
                                entry.value = translation
                                modifiedStrings[entry.rawDataValue] = translation
                                applied++
                                dictionaryUpdate[original] = translation
                            }
                        }
                    } else if (line.contains("/")) {
                        val parts = line.split("/", limit = 2)
                        if (parts.size == 2) {
                            val o = parts[0].trim()
                            val t = parts[1].trim()
                            for (entry in config.entries) {
                                if (entry.rawDataType == 0x03 && entry.value == o) {
                                    entry.value = t
                                    modifiedStrings[entry.rawDataValue] = t
                                    applied++
                                }
                            }
                            dictionaryUpdate[o] = t
                        }
                    }
                }
            }
            
            dictionaryUpdate.forEach { (o, t) -> updateCaptainDictionary(o, t) }
            return "Import Success: Applied $applied translations."
        } catch (e: Exception) {
            return "Import Error: ${e.message}"
        }
    }

    private fun passesCaptainShield(text: String?): Boolean {
        if (text == null || text.isBlank()) return false
        val t = text.trim()
        
        // 1. Basic filter (not code/ref)
        if (t.startsWith("@") || t.startsWith("?") || t.length < 2) return false
        
        // 2. Strict Sentence Count (max 7)
        val sentences = t.split(Regex("[.!?]+")).filter { it.isNotBlank() }
        if (sentences.size > 7) return false
        
        // 3. Strict Sentence Length (max 25 chars)
        for (s in sentences) {
            if (s.trim().length > 25) return false
        }
        
        return true
    }

    private val XML_STRING_PATTERN = Pattern.compile("<string\\s+name=\"([^\"]+)\"[^>]*>(.*?)</string>", Pattern.DOTALL)

    /**
     * Captain's Export: LineNumber-OriginalText with AI Prompt and Strict Filtering.
     */
    fun exportNumberedStringsToFile(context: Context, fileModel: io.captain.tools.model.FileModel): File? {
        try {
            val file = fileModel.realFile ?: File(fileModel.path)
            val lines = file.readLines(StandardCharsets.UTF_8)
            
            val outputFile = File(BATCH_DIR, "Translate_${fileModel.name}.txt")
            outputFile.printWriter(StandardCharsets.UTF_8).use { out ->
                out.println(AI_PROMPT)
                
                lines.forEachIndexed { index, line ->
                    val lineNumber = index + 1
                    val matcher = XML_STRING_PATTERN.matcher(line)
                    if (matcher.find()) {
                        val originalText = xmlUnescape(matcher.group(2) ?: "")
                        if (passesCaptainShield(originalText)) {
                            out.println("$lineNumber-$originalText")
                        }
                    }
                }
            }
            return outputFile
        } catch (e: Exception) {
            ZLog.e("Captain Export failed: ${e.message}")
            return null
        }
    }

    /**
     * Captain's Hybrid Import: Supports LineNumber-Trans and Original/Trans Dictionary.
     */
    fun applyNumberedTranslationFromFile(context: Context, fileModel: io.captain.tools.model.FileModel, translatedFile: File): String? {
        try {
            val xmlFile = fileModel.realFile ?: File(fileModel.path)
            val xmlLines = xmlFile.readLines(StandardCharsets.UTF_8).toMutableList()
            
            val lineTranslations = mutableMapOf<Int, String>()
            val dictionaryTranslations = mutableMapOf<String, String>()
            
            translatedFile.readLines(StandardCharsets.UTF_8).forEach { line ->
                if (line.startsWith("#") || line.isBlank()) return@forEach
                
                if (line.contains("-")) {
                    // Line-based: 6-Translated
                    val parts = line.split("-", limit = 2)
                    val num = parts[0].trim().toIntOrNull()
                    if (num != null && parts.size == 2) {
                        lineTranslations[num] = parts[1].trim()
                    }
                } else if (line.contains("/")) {
                    // Dictionary-based: Original/Translated
                    val parts = line.split("/", limit = 2)
                    if (parts.size == 2) {
                        dictionaryTranslations[parts[0].trim()] = parts[1].trim()
                    }
                }
            }

            var appliedCount = 0
            
            // 1. Process Line-based first (Surgical)
            lineTranslations.forEach { (lineNum, translated) ->
                val idx = lineNum - 1
                if (idx >= 0 && idx < xmlLines.size) {
                    val originalLine = xmlLines[idx]
                    val matcher = XML_STRING_PATTERN.matcher(originalLine)
                    if (matcher.find()) {
                        val originalText = xmlUnescape(matcher.group(2) ?: "")
                        val escapedTrans = xmlEscape(translated)
                        xmlLines[idx] = originalLine.replace(">${matcher.group(2)}<", ">$escapedTrans<")
                        appliedCount++
                        updateCaptainDictionary(originalText, translated)
                    }
                }
            }

            // 2. Process Dictionary-based (Global)
            if (dictionaryTranslations.isNotEmpty()) {
                xmlLines.indices.forEach { i ->
                    val matcher = XML_STRING_PATTERN.matcher(xmlLines[i])
                    if (matcher.find()) {
                        val originalText = xmlUnescape(matcher.group(2) ?: "")
                        val translation = dictionaryTranslations[originalText]
                        if (translation != null) {
                            val escapedTrans = xmlEscape(translation)
                            xmlLines[i] = xmlLines[i].replace(">${matcher.group(2)}<", ">$escapedTrans<")
                            appliedCount++
                            updateCaptainDictionary(originalText, translation)
                        }
                    }
                }
            }

            xmlFile.writeText(xmlLines.joinToString("\n"), StandardCharsets.UTF_8)
            return "Applied $appliedCount translations. Dictionary Updated."
        } catch (e: Exception) {
            return "Import Error: ${e.message}"
        }
    }

    fun xmlEscape(s: String): String {
        if (s.isEmpty()) return ""
        val sb = StringBuilder()
        for (c in s) {
            when (c) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '\"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                '\\' -> sb.append("\\\\") // Escape backslashes for Smali/Strings
                '\n' -> sb.append("\\n")
                '\t' -> sb.append("\\t")
                else -> {
                    if (c.code < 0x20 || c.code > 0x7E) {
                        // Keep non-ascii as is for ARSC (which handles UTF-8)
                        // but ensure they don't break XML structure
                        sb.append(c)
                    } else {
                        sb.append(c)
                    }
                }
            }
        }
        return sb.toString()
    }

    fun xmlUnescape(s: String): String {
        if (s.isEmpty()) return ""
        return s.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("\\n", "\n")
            .replace("\\t", "\t")
            .replace("\\\\", "\\")
    }
}
