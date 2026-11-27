package io.captain.tools.ui.editor

import com.android.tools.smali.smali.smaliFlexLexer
import com.android.tools.smali.smali.smaliParser
import org.antlr.runtime.CommonToken
import org.antlr.runtime.CommonTokenStream
import org.antlr.runtime.Token
import java.io.StringReader

class SmaliCodeSuggester(
    private val cursorIndex: Int,
    private val currentText: String,
    private val apiLevel: Int = 35
) {
    private var tokenList: List<Token> = emptyList()
    private var currentTokenIndex: Int = -1
    private var estimatedMethodRange: IntRange = IntRange.EMPTY
    var currentToken: Token? = null
    var cleanedText: String = ""

    init {
        try {
            val lexer = smaliFlexLexer(StringReader(currentText), apiLevel)
            lexer.setSuppressErrors(true)
            val tokens = CommonTokenStream(lexer)
            tokens.fill()
            tokenList = tokens.tokens ?: emptyList()

            currentTokenIndex = tokenList.indexOfLast {
                it is CommonToken &&
                        it.startIndex <= cursorIndex &&
                        it.type != smaliParser.WHITE_SPACE
            }

            if (currentTokenIndex >= 0) {
                currentToken = tokenList[currentTokenIndex]
                estimatedMethodRange = getEstimatedMethodRange(tokenList, currentTokenIndex)
                cleanedText = currentToken?.text?.let { text ->
                    text.substringAfterLast("(")
                        .substringAfterLast("{")
                        .substringBeforeLast(")")
                        .substringBeforeLast("}")
                        .substringBeforeLast(";")
                } ?: ""
            }
        } catch (e: Exception) {
            // Ignore lexer errors during suggestion
        }
    }

    fun suggest(): List<SmaliSuggestion> {
        if (cleanedText.isEmpty()) return emptyList()
        val suggestions = mutableListOf<SmaliSuggestion>()

        // 1. Directives
        if (cleanedText.startsWith(".")) {
            val directives = if (estimatedMethodRange.isEmpty()) outsideMethodDirectives else insideMethodDirectives
            directives.forEach { (directive, desc) ->
                if (directive.startsWith(cleanedText, ignoreCase = true)) {
                    suggestions.add(SmaliSuggestion(directive, desc, SmaliSuggestion.Type.DIRECTIVE))
                }
            }
        }

        // 2. Registers (v0, p1)
        if (!estimatedMethodRange.isEmpty() && (cleanedText.startsWith("v") || cleanedText.startsWith("p"))) {
            val registerCount = getRegisterCount()
            if (registerCount > 0) {
                for (i in 0 until registerCount) {
                    val reg = cleanedText.substring(0, 1) + i
                    if (reg.startsWith(cleanedText, ignoreCase = true)) {
                        suggestions.add(SmaliSuggestion(reg, "Register", SmaliSuggestion.Type.REGISTER))
                    }
                }
            }
        }

        // 3. Opcodes
        if (!estimatedMethodRange.isEmpty()) {
            dalvikOpcodes.forEach { (opcode, desc) ->
                if (opcode.startsWith(cleanedText, ignoreCase = true)) {
                    suggestions.add(SmaliSuggestion(opcode, desc, SmaliSuggestion.Type.INSTRUCTION))
                }
            }
        }

        // 4. Access Modifiers
        val prevToken = getSurroundingToken(false, currentTokenIndex)
        if (prevToken?.type in listOf(smaliParser.CLASS_DIRECTIVE, smaliParser.FIELD_DIRECTIVE, smaliParser.METHOD_DIRECTIVE, smaliParser.ACCESS_SPEC)) {
            accessList.forEach { (access, desc) ->
                if (access.startsWith(cleanedText, ignoreCase = true)) {
                    suggestions.add(SmaliSuggestion(access, desc, SmaliSuggestion.Type.ACCESS))
                }
            }
        }

        return suggestions
    }

    private fun getRegisterCount(): Int {
        if (estimatedMethodRange.isEmpty()) return 16 // Default if not found
        for (i in estimatedMethodRange) {
            val token = tokenList[i]
            if (token.type == smaliParser.REGISTERS_DIRECTIVE) {
                val next = getSurroundingToken(true, i)
                if (next?.type == smaliParser.POSITIVE_INTEGER_LITERAL) {
                    return next.text.toIntOrNull() ?: 16
                }
            }
        }
        return 16
    }

    private fun getSurroundingToken(forward: Boolean, index: Int): Token? {
        if (index < 0 || index >= tokenList.size) return null
        var current = index + if (forward) 1 else -1
        while (current in tokenList.indices) {
            val t = tokenList[current]
            if (t.type != smaliParser.WHITE_SPACE && t.type != Token.EOF) return t
            current += if (forward) 1 else -1
        }
        return null
    }

    private fun getEstimatedMethodRange(tokens: List<Token>, index: Int): IntRange {
        var start = -1
        for (i in index downTo 0) {
            if (tokens[i].type == smaliParser.METHOD_DIRECTIVE) {
                start = i
                break
            }
        }
        if (start == -1) return IntRange.EMPTY
        var end = tokens.size - 1
        for (i in index until tokens.size) {
            if (tokens[i].type == smaliParser.END_METHOD_DIRECTIVE || tokens[i].type == smaliParser.METHOD_DIRECTIVE) {
                end = i
                break
            }
        }
        return IntRange(start, end)
    }

    data class SmaliSuggestion(val text: String, val description: String, val type: Type) {
        enum class Type { INSTRUCTION, DIRECTIVE, REGISTER, ACCESS }
    }

    companion object {
        private val outsideMethodDirectives = listOf(
            ".class" to "Defines the class name",
            ".super" to "Specifies the superclass",
            ".implements" to "Specifies an interface",
            ".source" to "Specifies the source file",
            ".field" to "Declares a field",
            ".method" to "Starts a method"
        )

        private val insideMethodDirectives = listOf(
            ".registers" to "Total registers",
            ".locals" to "Local registers",
            ".param" to "Method parameter",
            ".line" to "Line number",
            ".prologue" to "Start of code",
            ".epilogue" to "End of code",
            ".catch" to "Exception handler"
        )

        private val accessList = listOf(
            "public" to "Accessible everywhere",
            "private" to "Internal only",
            "protected" to "Package/Subclass",
            "static" to "Class member",
            "final" to "Immutable",
            "constructor" to "Constructor"
        )

        private val dalvikOpcodes = mapOf(
            "goto" to "Unconditional jump",
            "return-void" to "Return from void method",
            "const/4" to "Move 4-bit literal",
            "const-string" to "Load string constant",
            "move" to "Move register content",
            "move-object" to "Move object reference",
            "invoke-virtual" to "Invoke virtual method",
            "invoke-direct" to "Invoke direct method",
            "invoke-static" to "Invoke static method",
            "invoke-super" to "Invoke superclass method",
            "invoke-interface" to "Invoke interface method",
            "new-instance" to "Create object instance",
            "check-cast" to "Type cast check",
            "iget" to "Get instance field",
            "iput" to "Put instance field",
            "sget" to "Get static field",
            "sput" to "Put static field",
            "if-eq" to "Branch if equal",
            "if-ne" to "Branch if not equal",
            "if-lt" to "Branch if less than",
            "if-ge" to "Branch if greater/equal",
            "if-gt" to "Branch if greater than",
            "if-le" to "Branch if less/equal",
            "if-eqz" to "Branch if zero",
            "if-nez" to "Branch if not zero",
            "add-int" to "Add integers",
            "sub-int" to "Subtract integers",
            "mul-int" to "Multiply integers",
            "div-int" to "Divide integers"
        )
    }
}
