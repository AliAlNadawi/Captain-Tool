package io.captain.tools.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class DexSearchResult(
    @JvmField val dexPath: String,
    @JvmField val classDescriptor: String,
    @JvmField val results: MutableList<LineContext> = mutableListOf()
) : Parcelable {

    @Parcelize
    data class LineContext(
        @JvmField val text: String,
        @JvmField val lineNumber: Int
    ) : Parcelable
}

@Parcelize
data class DexSearchOptions(
    @JvmField val query: String,
    @JvmField val searchSmali: Boolean = true,
    @JvmField val searchClasses: Boolean = false,
    @JvmField val searchMethods: Boolean = false,
    @JvmField val searchFields: Boolean = false,
    @JvmField val searchStrings: Boolean = false,
    @JvmField val excludeLibs: Boolean = false,
    @JvmField val skipUnimportant: Boolean = false,
    @JvmField val skipLargeFiles: Boolean = false,
    @JvmField val skipLargeStrings: Boolean = false,
    @JvmField val matchCase: Boolean = false,
    @JvmField val exactMatch: Boolean = false,
    @JvmField val includeFragments: Boolean = false,
    @JvmField val isRegex: Boolean = false,
    @JvmField val incremental: Boolean = false
) : Parcelable
