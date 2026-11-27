package io.captain.tools.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class AppOpModel(
    val name: String,
    val description: String,
    val code: Int,
    var mode: Int = -1 // 0: allow, 1: ignore, 2: deny, etc.
) : Parcelable
