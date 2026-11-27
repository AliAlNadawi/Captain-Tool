package io.captain.tools.model

/**
 * Represents a syntax or compilation error in a Smali file.
 */
data class CompilationError(
    @JvmField val classDescriptor: String,
    @JvmField val message: String,
    @JvmField val line: Int,
    @JvmField val column: Int,
)
