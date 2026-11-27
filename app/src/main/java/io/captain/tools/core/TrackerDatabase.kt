package io.captain.tools.core

object TrackerDatabase {
    val trackers = mapOf(
        "com.google.android.gms.ads" to "Google AdMob",
        "com.google.firebase.analytics" to "Firebase Analytics",
        "com.facebook.ads" to "Facebook Ads",
        "com.appsflyer" to "AppsFlyer",
        "com.adjust.sdk" to "Adjust",
        "com.unity3d.ads" to "Unity Ads",
        "com.ironsource" to "ironSource",
        "com.applovin" to "AppLovin",
        "com.mbridge.msdk" to "Mintegral",
        "com.vungle.warren" to "Vungle",
        "com.flurry" to "Flurry",
        "com.mixpanel" to "Mixpanel",
        "io.branch" to "Branch",
        "com.crashlytics" to "Crashlytics",
        "com.bugsnag" to "Bugsnag"
    )

    fun isTracker(className: String): String? {
        val normalized = className.replace("/", ".").removePrefix("L")
        for ((pkg, name) in trackers) {
            if (normalized.startsWith(pkg)) {
                return name
            }
        }
        return null
    }
}
