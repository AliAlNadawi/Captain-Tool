package io.captain.tools.ui.editor.model

import java.io.File
import java.util.UUID

data class EditorTabModel(
    val id: String = UUID.randomUUID().toString(),
    val file: File,
    val originalPath: String? = null,
    var originalContent: String = "",
    var lastSavedContent: String = "",
    var isModified: Boolean = false,
    var cursorLine: Int = 1,
    var cursorColumn: Int = 1,
    var encoding: String = "UTF-8",
    var language: String = "Auto"
) {
    val title: String get() = file.name
    val path: String get() = file.absolutePath
}