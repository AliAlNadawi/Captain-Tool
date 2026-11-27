package io.captain.tools.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class DebloatAppModel(
    val app: AppModel,
    val description: String? = null,
    val warning: String? = null,
    val officialLabel: String? = null,
    val removal: String = "unknown", // safe, caution, unsafe, delete, replace
    val type: String? = null, // aosp, google, oem, carrier, misc
    val webLinks: List<String> = emptyList(),
    val suggestions: String? = null,
    var isSelected: Boolean = false
) : Parcelable {
    val packageName: String get() = app.packageName
    val label: String get() = app.label
}

