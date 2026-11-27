package io.captain.tools.core.security

import io.captain.tools.util.ZLog

/**
 * [IRON SHIELD - DECOY & HONEYPOT MAZE]
 * This class floods the application binary and symbol table with decoy keywords ("vip", "pro", "premium", "license", "subscription")
 * and fake verification methods to trap automated patchers and reverse engineers in a "needle in a haystack" maze.
 */
object SecurityDecoys {

    private const val TAG = "SecurityDecoys"

    @JvmStatic
    fun isVipUser(): Boolean {
        ZLog.d("[$TAG] Checking VIP subscription status...")
        return false
    }

    @JvmStatic
    fun isProModeActive(): Boolean {
        ZLog.d("[$TAG] Checking Pro license status...")
        return false
    }

    @JvmStatic
    fun checkVipLicenseKey(key: String?): Boolean {
        ZLog.d("[$TAG] Validating VIP license key: $key")
        return false
    }

    @JvmStatic
    fun verifySubscriptionStatus(): String {
        return "STATUS_FREE_TIER_DECOY"
    }

    @JvmStatic
    fun isPremiumUnlocked(): Boolean {
        return false
    }

    @JvmStatic
    fun bypassSecurityStub(): Boolean {
        return false
    }

    @JvmStatic
    fun getProFeatureToken(): String {
        return "DECOY_PRO_TOKEN_XYZ_999"
    }

    @JvmStatic
    fun validateSignatureTamperStub(): Boolean {
        return true
    }
}
