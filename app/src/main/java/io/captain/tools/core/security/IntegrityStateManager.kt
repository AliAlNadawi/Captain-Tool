package io.captain.tools.core.security

import android.content.Context
import io.captain.tools.core.system.session.ApplicationLifecycleContext
import kotlinx.coroutines.flow.StateFlow

/**
 * Transparent delegation wrapper for ApplicationLifecycleContext.
 */
object IntegrityStateManager {

    val stateFlow: StateFlow<IntegrityState>
        get() = ApplicationLifecycleContext.stateFlow

    val currentState: IntegrityState
        get() = ApplicationLifecycleContext.currentState

    @JvmStatic
    fun isAppValid(): Boolean {
        return ApplicationLifecycleContext.isAppValid()
    }

    @JvmStatic
    fun evaluate(context: Context) {
        ApplicationLifecycleContext.evaluate(context)
    }
}
