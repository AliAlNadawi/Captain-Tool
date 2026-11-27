package io.captain.tools.core.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Legacy Security State wrapper aligned with IntegrityStateManager for backward compatibility.
 */
object SecurityState {

    enum class Level {
        NORMAL,     // Full access
        SUSPICIOUS, // Monitor closely, possible debugger
        TAMPERED    // Structural modification detected
    }

    private val _currentState = MutableStateFlow(Level.NORMAL)
    val currentState: StateFlow<Level> = _currentState.asStateFlow()

    /**
     * Updates the current security level.
     */
    fun updateLevel(level: Level) {
        _currentState.value = level
    }

    /**
     * Helper to check if system state is TAMPERED or UNTRUSTED.
     */
    fun isTampered(): Boolean {
        return _currentState.value == Level.TAMPERED || io.captain.tools.core.system.session.ApplicationLifecycleContext.currentState == IntegrityState.UNTRUSTED
    }
}
