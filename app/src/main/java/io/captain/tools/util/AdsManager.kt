package io.captain.tools.util

import android.app.Activity
import android.content.Context
import android.view.View
import android.widget.FrameLayout

/**
 * Open-source no-op AdsManager stub.
 * Captain Tools is 100% free, ad-free, and open-source.
 */
object AdsManager {

    fun loadNativeAdInDialog(context: Context, container: FrameLayout) {
        container.visibility = View.GONE
    }

    fun loadRewardedAd(context: Context, onLoaded: (() -> Unit)? = null) {
        onLoaded?.invoke()
    }

    fun showRewardedAd(
        activity: Activity,
        onRewardEarned: () -> Unit,
        onAdFailed: (String) -> Unit
    ) {
        onRewardEarned()
    }

    fun loadInterstitial(context: Context) {
        // Ad-free open-source build
    }

    fun showInterstitial(activity: Activity, onAdDismissed: () -> Unit) {
        onAdDismissed()
    }
}
