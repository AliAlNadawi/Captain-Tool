package io.captain.tools.ui.main

import android.content.Context
import android.widget.Toast
import io.captain.tools.model.FileModel
import io.captain.tools.util.FileOperationManager
import java.io.File
import javax.inject.Inject

/**
 * Controller to handle file actions (clicks, long clicks) and coordinate with FileOperationManager.
 */
class FileActionController @Inject constructor(
    private val fileOperationManager: FileOperationManager
) {

    fun handleFileClick(activity: MainActivity, file: FileModel, fragment: FileFragment) {
        if (file.isDirectory) {
            if (file.path.contains("!")) {
                val internal = file.path.substringAfter("!")
                val dir = fragment.getCurrentDir()
                if (dir != null) {
                    fragment.loadZipContents(dir, internal)
                }
            } else {
                fragment.loadFiles(file.realFile)
            }
        } else {
            // Forward to MainActivity's central router
            activity.onFileClicked(file, fragment)
        }
    }

    fun handleFileLongClick(activity: MainActivity, file: FileModel, fragment: FileFragment) {
        activity.showContextMenu(file, fragment)
    }

    fun deleteSelectedFiles(fragment: FileFragment) {
        val selected = fragment.getSelectedPaths()
        if (selected.isEmpty()) return
        
        val items = fragment.getFileList().filter { selected.contains(it.path) }
        fileOperationManager.deleteFiles(items, fragment)
    }
}
