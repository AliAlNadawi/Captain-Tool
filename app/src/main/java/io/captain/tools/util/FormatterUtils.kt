package io.captain.tools.util

import java.text.DecimalFormat
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

/**
 * Central Utility for formatting data across the application.
 * Follows the DRY (Don't Repeat Yourself) principle.
 */
object FormatterUtils {

    private val units = arrayOf("B", "KB", "MB", "GB", "TB")

    /**
     * Formats a byte size into a human-readable string (e.g., 1.5 MB).
     */
    @JvmStatic
    fun formatFileSize(size: Long): String {
        if (size <= 0) return "0 B"
        val digitGroups = (log10(size.toDouble()) / log10(1024.0)).toInt().coerceAtMost(units.size - 1)
        return DecimalFormat("#,##0.#").format(size / 1024.0.pow(digitGroups.toDouble())) + " " + units[digitGroups]
    }

    /**
     * Formats a byte size with specific decimal precision.
     */
    @JvmStatic
    fun formatFileSizeCustom(size: Long, pattern: String = "#,##0.00"): String {
        if (size <= 0) return "0 B"
        val digitGroups = (log10(size.toDouble()) / log10(1024.0)).toInt().coerceAtMost(units.size - 1)
        return DecimalFormat(pattern).format(size / 1024.0.pow(digitGroups.toDouble())) + " " + units[digitGroups]
    }

    /**
     * Formats duration in milliseconds to HH:mm:ss format.
     */
    @JvmStatic
    fun formatDuration(ms: Long): String {
        val totalSecs = ms / 1000
        val hours = totalSecs / 3600
        val mins = (totalSecs % 3600) / 60
        val secs = totalSecs % 60
        return if (hours > 0) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }
}
