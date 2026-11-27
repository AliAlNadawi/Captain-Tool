package io.captain.tools.core.security

/**
 * Represents the build and signature variant categorization.
 */
enum class SignatureVariant {
    DEBUG,
    PRODUCTION,
    PLAY_SIGNING,
    UNKNOWN
}

/**
 * Data model representing the application signature identity.
 */
data class SignatureIdentity(
    val certificateSha256: String,
    val isKnown: Boolean,
    val variant: SignatureVariant
)
