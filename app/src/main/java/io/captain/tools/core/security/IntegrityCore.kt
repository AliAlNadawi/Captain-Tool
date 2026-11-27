package io.captain.tools.core.security

import android.content.Context
import io.captain.tools.util.ZLog

/**
 * Integrity Core (Phase 1 Refactored).
 * Non-blocking system check that delegates signature identification to SignatureIdentityProvider.
 * Process killing (triggerDelayedKill) removed in favor of state observation.
 */
object IntegrityCore {

    private const val TAG = "IntegrityCore"

    @JvmStatic
    @JvmOverloads
    fun ensureIntegrity(context: Context? = null): SecurityState.Level {
        if (context != null) {
            performSystemCheck(context)
        }
        return SecurityState.Level.NORMAL
    }

    @JvmStatic
    fun performSystemCheck(context: Context) {
        val appContext = context.applicationContext
        Thread {
            try {
                val identity = io.captain.tools.core.system.session.AppSessionManager.getIdentity(appContext)
                ZLog.i("[$TAG] Signature Identity checked -> SHA256: ${identity.certificateSha256} | Variant: ${identity.variant}")
                if (!identity.isKnown && identity.variant == SignatureVariant.UNKNOWN) {
                    SecurityState.updateLevel(SecurityState.Level.TAMPERED)
                } else {
                    SecurityState.updateLevel(SecurityState.Level.NORMAL)
                }
            } catch (e: Throwable) {
                ZLog.e("[$TAG] Non-fatal exception during system check", e)
            }
        }.start()
    }
}
