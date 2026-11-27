package io.captain.tools.model

import android.graphics.drawable.Drawable

/**
 * نموذج بيانات لمعلومات ملف APK المطور.
 */
data class ApkInfoModel @JvmOverloads constructor(
    @JvmField val label: String,
    @JvmField val packageName: String,
    @JvmField val versionName: String,
    @JvmField val versionCode: Long,
    @JvmField val icon: Drawable?,
    @JvmField val path: String,
    @JvmField val size: Long,
    @JvmField var minSdk: Int = 0,
    @JvmField var targetSdk: Int = 0,
    @JvmField var activityCount: Int = 0,
    @JvmField var serviceCount: Int = 0,
    @JvmField var isZipAligned: Boolean = false,
    @JvmField var signatureScheme: String? = null,
    @JvmField var isFallback: Boolean = false
)

