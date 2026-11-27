package io.captain.tools.ui.editor.engine

import java.util.regex.Pattern

/**
 * SmaliSymbolParser - Extracts methods, fields, and labels from Smali files
 * to populate the editor's Symbol Bar for quick navigation.
 */
object SmaliSymbolParser {

    data class Symbol(val name: String, val line: Int, val type: SymbolType)
    
    enum class SymbolType {
        METHOD, FIELD, LABEL, ANNOTATION
    }

    private val METHOD_PATTERN = Pattern.compile("^\\.method\\s+.*\\s+(\\S+)\\(", Pattern.MULTILINE)
    private val FIELD_PATTERN = Pattern.compile("^\\.field\\s+.*\\s+(\\S+):", Pattern.MULTILINE)
    private val LABEL_PATTERN = Pattern.compile("^\\s+(:\\S+)", Pattern.MULTILINE)

    fun parse(content: String): List<Symbol> {
        val symbols = mutableListOf<Symbol>()
        val lines = content.split("\n")
        
        for (i in lines.indices) {
            val line = lines[i].trim()
            
            when {
                line.startsWith(".method") -> {
                    val matcher = METHOD_PATTERN.matcher(lines[i])
                    if (matcher.find()) {
                        symbols.add(Symbol(matcher.group(1) ?: "method", i, SymbolType.METHOD))
                    }
                }
                line.startsWith(".field") -> {
                    val matcher = FIELD_PATTERN.matcher(lines[i])
                    if (matcher.find()) {
                        symbols.add(Symbol(matcher.group(1) ?: "field", i, SymbolType.FIELD))
                    }
                }
                line.startsWith(":") -> {
                    val matcher = LABEL_PATTERN.matcher(lines[i])
                    if (matcher.find()) {
                        symbols.add(Symbol(matcher.group(1) ?: ":label", i, SymbolType.LABEL))
                    }
                }
            }
        }
        return symbols
    }
}
