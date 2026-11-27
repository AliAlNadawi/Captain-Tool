package io.captain.tools.core.security

/**
 * Represents the current system integrity state.
 */
enum class IntegrityState {
    /** Initial state before evaluation starts */
    UNKNOWN,
    /** Evaluation is currently running in background */
    VERIFYING,
    /** Signature and build variant are valid and trusted */
    VALID,
    /** Signature mismatch or untrusted variant detected */
    UNTRUSTED
}
