package io.captain.tools.model

/**
 * Model representing a single piece of device information.
 * [type] determines how the item is rendered: 0=Standard, 1=Permission, 2=FeatureCheck
 */
data class InfoModel(
    val label: String,
    val value: String = "",
    val type: Int = TYPE_STANDARD,
    val permission: String? = null,
    val isSupported: Boolean = false,
    val extra: String? = null, // For Codename/Release date in version card
    val iconRes: Int = 0,       // To display dynamic OS logo
    val pkgName: String? = null // For usage apps to load icon/name
) {
    companion object {
        const val TYPE_STANDARD = 0
        const val TYPE_PERMISSION = 1
        const val TYPE_FEATURE = 2
        const val TYPE_HEADER = 3
        const val TYPE_VERSION_CARD = 4
        const val TYPE_SENSOR_LIVE = 5
        const val TYPE_SENSOR_TEST = 6
    }
}

