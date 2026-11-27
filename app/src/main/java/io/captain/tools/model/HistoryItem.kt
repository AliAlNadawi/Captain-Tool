package io.captain.tools.model

/**
 * ÙŠÙ…Ø«Ù„ Ø¹Ù†ØµØ± ÙÙŠ ØªØ§Ø±ÙŠØ® Ø§Ù„Ø¹Ù…Ù„ÙŠØ§Øª Ø¯Ø§Ø®Ù„ Ù…Ø­Ø±Ø± Ø§Ù„Ù€ DEX.
 */
data class HistoryItem(
    @JvmField val title: String,
    @JvmField val subtitle: String,
    @JvmField val type: Int,
    @JvmField val timestamp: Long
) {
    companion object {
        const val TYPE_CLASS = 0
        const val TYPE_SEARCH = 1

        @JvmStatic
        fun fromRaw(raw: String): HistoryItem? {
            return try {
                val p = raw.split("|", limit = 4)
                HistoryItem(p[0], p[1], p[2].toInt(), p[3].toLong())
            } catch (e: Exception) {
                null
            }
        }
    }

    fun toRaw(): String {
        return "$title|$subtitle|$type|$timestamp"
    }

    override fun toString(): String {
        return title
    }
}

