package io.captain.tools.model

/**
 * نموذج بيانات لحزمة APK داخل ملف APKS/XAPK.
 */
data class SplitItem @JvmOverloads constructor(
    @JvmField val name: String,
    @JvmField val size: Long,
    @JvmField val type: String,
    @JvmField val isRecommended: Boolean,
    @JvmField var isSelected: Boolean = isRecommended,
)

