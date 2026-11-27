package io.captain.tools.model

import java.util.LinkedHashMap

/**
 * محرك ARSC - نماذج البيانات.
 */

data class ArscPackage(
    @JvmField var id: Int,
    @JvmField var name: String
) {
    @JvmField var startOffset: Int = -1
    @JvmField var size: Int = 0
    @JvmField val types: LinkedHashMap<String, ArscType> = LinkedHashMap()
}

data class ArscType(
    @JvmField var name: String,
    @JvmField var id: Int,
    @JvmField var parent: ArscPackage
) {
    @JvmField var isExpanded: Boolean = false
    @JvmField val configs: MutableList<ArscConfig> = mutableListOf()
}

data class ArscConfig(
    @JvmField var name: String,
    @JvmField var parent: ArscType
) {
    @JvmField val entries: MutableList<ArscEntry> = mutableListOf()
    @JvmField var startOffset: Int = -1
    @JvmField var chunkSize: Int = 0
    @JvmField var sourceConfig: ArscConfig? = null // For copies
}

data class ArscEntry(
    @JvmField var name: String,
    @JvmField var localIndex: Int,
    @JvmField var parent: ArscConfig
) {
    @JvmField var value: String? = null
    @JvmField var rawDataType: Int = 0
    @JvmField var rawDataValue: Int = 0
    @JvmField var valueOffset: Int = -1

    fun resourceId(): Int {
        val pkgId = parent.parent.parent.id
        val typeId = parent.parent.id
        return (pkgId shl 24) or (typeId shl 16) or localIndex
    }
}
