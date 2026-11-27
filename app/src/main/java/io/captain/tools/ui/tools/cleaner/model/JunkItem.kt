package io.captain.tools.ui.tools.cleaner.model

import java.io.File

data class JunkItem(
    val file: File,
    val type: JunkType,
    var isSelected: Boolean = true,
    var isDeleted: Boolean = false
) {
    val name: String get() = file.name
    val path: String get() = file.absolutePath
    val size: Long get() = if (file.isDirectory) 0 else file.length()
}

enum class JunkType {
    EMPTY_FOLDER,
    TEMP_FILE,
    LOG_FILE,
    OLD_APK,
    CACHE_FILE,
    LARGE_FILE,
    DUPLICATE,
    RESIDUAL,
    APP_CACHE,
    WHATSAPP,
    TELEGRAM
}
