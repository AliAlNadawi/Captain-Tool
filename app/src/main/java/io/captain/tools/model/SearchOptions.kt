package io.captain.tools.model

/**
 * World-Class Engineering: Model for search parameters.
 * Shared between MainActivity and SearchManager.
 */
data class SearchOptions(
    val query: String,
    val searchSubdirs: Boolean = true,
    val advancedSearch: Boolean = false,
    val minSize: Long = -1,
    val maxSize: Long = -1,
    val textToFind: String = "",
    val matchCase: Boolean = false,
    val isRegex: Boolean = false
)
