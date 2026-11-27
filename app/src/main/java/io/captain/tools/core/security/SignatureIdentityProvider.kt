package io.captain.tools.core.security

import android.content.Context
import io.captain.tools.core.system.session.AppSessionManager

/**
 * Transparent delegation wrapper for AppSessionManager.
 */
object SignatureIdentityProvider {

    @JvmStatic
    fun getIdentity(context: Context): SignatureIdentity {
        return AppSessionManager.getIdentity(context)
    }
}
