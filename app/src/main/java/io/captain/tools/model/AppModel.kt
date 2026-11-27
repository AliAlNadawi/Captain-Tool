package io.captain.tools.model

import android.content.pm.ApplicationInfo
import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class AppModel(
    @JvmField val label: String,
    @JvmField val info: ApplicationInfo,
    @JvmField var size: String,
    @JvmField var version: String,
    @JvmField var rawSize: Long = 0,
    @JvmField var installTime: Long = 0,
    @JvmField var isSplit: Boolean = false,
    @JvmField var targetSdk: Int = 0,
    @JvmField var minSdk: Int = 0,
    @JvmField var installer: String? = null,
    @JvmField var lastUpdated: Long = 0,
    @JvmField var architecture: String = "Unknown",
    @JvmField var isRunning: Boolean = false,
    @JvmField var isFrozen: Boolean = false,
    @JvmField var isDebuggable: Boolean = false,
    @JvmField var isSelected: Boolean = false // New field for UI sync
) : Parcelable {

    // Secondary constructor for Java compatibility
    constructor(label: String, info: ApplicationInfo, size: String, version: String) : this(
        label, info, size, version, 0, 0, false, 0, 0, null, 0, "Unknown", false, false, false, false
    )

    val packageName: String get() = info.packageName
}
