package io.captain.tools.util

import android.content.Context
import android.os.Bundle

/**
 * Open-source offline helper replacing Firebase Analytics/Crashlytics/RemoteConfig.
 * Keeps local logging via ZLog without external telemetry dependencies.
 */
object FirebaseHelper {

    fun getSecureChannelUrl(): String = "https://github.com/captain-tools/captain-tools"

    fun getSecureSupportUrl(): String = "https://github.com/captain-tools/captain-tools/issues"

    fun init(context: Context) {
        ZLog.d("FirebaseHelper: Disabled in 100% offline open-source build")
    }

    fun isProUnlockedForAll(): Boolean = true

    fun checkForUpdate(
        context: Context,
        onUpdateAvailable: (url: String, telegramUrl: String, message: String, isForce: Boolean) -> Unit
    ) {
        // Disabled in open-source build; releases are distributed via GitHub Releases.
    }

    fun logEvent(name: String, params: Bundle? = null) {
        // No-op in open-source build
    }

    fun logScreen(screenName: String) {
        // No-op in open-source build
    }

    fun logException(e: Throwable, message: String? = null) {
        ZLog.e(message ?: "Non-fatal exception", e)
    }

    fun setUserProperty(name: String, value: String) {
        // No-op in open-source build
    }
}
