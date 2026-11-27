package io.captain.tools.util

import android.content.Context
import android.provider.Settings

/**
 * Data model for community/open-source configuration.
 */
data class SubscriptionConfig(
    val priceMonthlyAr: String = "0",
    val priceMonthlyEn: String = "Free",
    val price3MonthsAr: String = "0",
    val price3MonthsEn: String = "Free",
    val priceYearlyAr: String = "0",
    val priceYearlyEn: String = "Free",
    val telegramLink: String = FirebaseHelper.getSecureSupportUrl(),
    val supportEmail: String = ""
)

/**
 * Open-source feature access manager.
 * All features in Captain Tools are 100% free and unlocked for everyone.
 */
object SubscriptionManager {
    var config = SubscriptionConfig()
        private set

    fun fetchSubscriptionConfig(onComplete: () -> Unit = {}) {
        onComplete()
    }

    fun isPro(context: Context): Boolean = true

    fun syncWithFirebase(context: Context, onComplete: () -> Unit) {
        onComplete()
    }

    fun getOfflineRemainingTime(context: Context): Long = Long.MAX_VALUE

    fun shouldSync(context: Context): Boolean = false

    fun isProLocal(context: Context): Boolean = true

    fun redeemLicenseKey(context: Context, code: String, onResult: (Boolean, String?) -> Unit) {
        onResult(true, "All features are already unlocked in the open-source edition.")
    }

    fun transferAccountToCurrentDevice(context: Context, onResult: (Boolean, String?) -> Unit) {
        onResult(true, null)
    }

    fun getRemainingTimeMillis(context: Context): Long = Long.MAX_VALUE

    fun getAdCount(context: Context): Int = 0

    fun incrementAdCount(context: Context, onThreeReached: () -> Unit) {
        onThreeReached()
    }

    fun grantProTime(context: Context, hours: Long) {
        // No-op: unlocked permanently
    }

    fun logout(context: Context) {
        // No-op
    }

    fun getAndroidId(context: Context): String {
        return Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown_device"
    }
}
