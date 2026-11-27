package io.captain.tools.util

/**
 * Utility for normalizing and formatting phone numbers for consistent file naming and lookups.
 */
object PhoneNumberManager {

    /**
     * Normalizes a phone number by removing spaces, dashes, and other non-essential characters.
     * Keeps the leading '+' for international numbers.
     */
    fun normalizePhoneNumber(rawNumber: String): String {
        if (rawNumber.isEmpty()) return "Unknown"
        
        // Remove all non-digit characters except '+' at the start
        val cleaned = rawNumber.replace(Regex("[^0-9+]"), "")
        
        return if (cleaned.startsWith("+")) {
            "+" + cleaned.substring(1).replace(Regex("[^0-9]"), "")
        } else {
            cleaned.replace(Regex("[^0-9]"), "")
        }
    }
}
