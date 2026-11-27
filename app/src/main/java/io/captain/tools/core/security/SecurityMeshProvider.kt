package io.captain.tools.core.security

import android.content.Context
import io.captain.tools.util.ZLog

/**
 * Security Mesh Provider Stub.
 * Legacy mesh disabled.
 */
object SecurityMeshProvider {

    private var isMeshVerified = true
    private var isPoisoned = false

    /**
     * Stubbed initialization.
     */
    fun initialize(context: Context) {
        isMeshVerified = true
        isPoisoned = false
        ZLog.i("Security: Legacy Mesh Provider neutralized.")
    }

    fun isVerified(): Boolean = true
    fun isPoisoned(): Boolean = false

    fun getFragments(context: Context): Array<String> {
        return arrayOf("DISABLED")
    }

    fun getPoisonMultiplier(): Int = 1
}
