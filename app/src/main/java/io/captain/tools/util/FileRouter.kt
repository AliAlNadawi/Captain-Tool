package io.captain.tools.util

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.data.repository.ApkRepository
import io.captain.tools.data.repository.FileRepository
import io.captain.tools.model.ApkInfoModel
import io.captain.tools.model.FileModel
import io.captain.tools.model.SplitItem
import io.captain.tools.ui.editor.*
import java.io.File
import java.util.*
import net.lingala.zip4j.ZipFile
import io.captain.tools.ZApp
import io.captain.tools.ui.common.PdfViewerActivity
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.viewmodel.FilePaneViewModel

object FileRouter {

    @JvmStatic
    fun open(context: Context, file: FileModel, editorLauncher: ActivityResultLauncher<Intent>) {
        val lowerName = file.name.lowercase(Locale.ROOT)
        val path = file.path

        // DEX files need special handling to support Multi-DEX from the original APK
        if (lowerName.endsWith(".dex")) {
            showMultiDexDialog(context, file, editorLauncher)
            return
        }



        // MT Manager Style: If it's a ZIP/APK entry, extract it temporarily and watch it
        if (path.contains("!")) {
            extractAndOpen(context, file, editorLauncher)
            return
        }

        openLocalFile(context, file, path, editorLauncher)
    }



    private fun extractAndOpen(context: Context, file: FileModel, editorLauncher: ActivityResultLauncher<Intent>) {
        val ma = ZApp.getMainActivity() ?: return
        val progress = showLoadingDialog(context, context.getString(R.string.extracting))
        
        val tempDir = File(context.cacheDir, "editor_temp")
        if (!tempDir.exists()) tempDir.mkdirs()
        
        val tempFile = File(tempDir, file.name)
        
        TaskScheduler.submit(object : TaskScheduler.Task("Extract for Editor", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                val startTime = System.currentTimeMillis()
                try {
                    val password = ma.getActiveViewModel()?.zipPassword
                    extractZipEntry(file.path, tempFile, password)
                    
                    val duration = System.currentTimeMillis() - startTime
                    TaskScheduler.runOnMain {
                        if (duration > 150) progress.dismiss() else {
                            progress.dismiss()
                        }

                        // Open the temp file instead of composite path
                        val tempModel = FileModel(tempFile)
                        openLocalFile(context, tempModel, file.path, editorLauncher)
                    }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(context, context.getString(R.string.extraction_failed_fmt, e.message), Toast.LENGTH_SHORT).show()
                    }
                }
            }
        })
    }



    private fun openLocalFile(context: Context, file: FileModel, originalPath: String, editorLauncher: ActivityResultLauncher<Intent>) {
        val lowerName = file.name.lowercase(Locale.ROOT)
        val path = file.path

        when {
            lowerName.endsWith(".dex") -> {
                showMultiDexDialog(context, file, editorLauncher)
            }

            lowerName.endsWith(".smali") ||
                    lowerName.endsWith(".txt") ||
                    lowerName.endsWith(".md") ||
                    lowerName.endsWith(".py") ||
                    lowerName.endsWith(".java") ||
                    lowerName.endsWith(".kt") ||
                    lowerName.endsWith(".js") ||
                    lowerName.endsWith(".html") ||
                    lowerName.endsWith(".css") ||
                    lowerName.endsWith(".sh") ||
                    lowerName.endsWith(".json") ||
                    lowerName.endsWith(".yml") ||
                    lowerName.endsWith(".yaml") ||
                    lowerName.endsWith(".asm") ||
                    lowerName.endsWith(".cpp") ||
                    lowerName.endsWith(".h") ||
                    lowerName.endsWith(".hpp") ||
                    lowerName.endsWith(".c") -> {
                val intent = Intent(context, io.captain.tools.ui.editor.TextEditorActivityV2::class.java).apply {
                    putExtra("filePath", path)
                    putExtra("originalPath", originalPath)
                }
                editorLauncher.launch(intent)
            }

            lowerName == "resources.arsc" || lowerName.endsWith(".arsc") -> {
                val intent = Intent(context, ArscEditorActivity::class.java).apply {
                    putExtra("filePath", path)
                    putExtra("originalPath", originalPath)
                }
                editorLauncher.launch(intent)
            }

            lowerName.endsWith(".xml") || lowerName.endsWith(".axml") -> {
                val intent = Intent(context, XmlEditorActivity::class.java).apply {
                    putExtra("filePath", path)
                    putExtra("originalPath", originalPath)
                }
                editorLauncher.launch(intent)
            }

            lowerName.endsWith(".apks") || lowerName.endsWith(".xapk") -> {
                showSimpleSplitInstallDialog(context, file)
            }

            lowerName.endsWith(".pdf") -> {
                val intent = Intent(context, PdfViewerActivity::class.java).apply {
                    putExtra("filePath", path)
                }
                context.startActivity(intent)
            }

            isImage(lowerName) -> openViewer(context, "io.captain.tools.ui.common.ImageViewerActivity", "image_path", path)
            isVideo(lowerName) -> openViewer(context, "io.captain.tools.ui.common.VideoViewerActivity", "video_path", path)
            isAudio(lowerName) -> openViewer(context, "io.captain.tools.ui.common.AudioPlayerActivity", "audio_path", path)

            else -> {
                openWith(context, file)
            }
        }
    }

    fun showSimpleSplitInstallDialog(context: Context, file: FileModel) {
        val v = LayoutInflater.from(context).inflate(R.layout.dialog_modern_alert, null)
        val dialog = AlertDialog.Builder(context, R.style.CustomAlertDialog).setView(v).create()

        v.findViewById<TextView>(R.id.tvAlertTitle).text = file.name
        v.findViewById<TextView>(R.id.tvAlertMessage).text = context.getString(R.string.install_package)

        val btnInstall = v.findViewById<MaterialButton>(R.id.btnPositive)
        val btnCancel = v.findViewById<MaterialButton>(R.id.btnNegative)
        val btnNeutral = v.findViewById<MaterialButton>(R.id.btnNeutral)

        btnInstall.text = context.getString(R.string.install)
        btnCancel.text = context.getString(R.string.cancel)
        btnNeutral.visibility = View.VISIBLE
        btnNeutral.text = context.getString(R.string.merger_app_name)
        
        btnInstall.setOnClickListener {
            dialog.dismiss()
            val ma = ZApp.getMainActivity()
            if (ma != null) {
                ma.getApkOpManager().installApk(File(file.path))
            } else {
                installApks(context, File(file.path))
            }
        }

        btnNeutral.setOnClickListener {
            dialog.dismiss()
            val ma = ZApp.getMainActivity()
            if (ma != null) {
                val apkInfo = ApkInfoModel(file.name, "", "", 0, null, file.path, 0)
                val activePane = ma.activePane
                if (activePane != null) {
                    val options = arrayOf("دمج وتوقيع (Merge & Sign)", "دمج فقط (Merge Only)")
                    AlertDialog.Builder(context, R.style.CustomAlertDialog)
                        .setTitle("اختر طريقة الدمج")
                        .setItems(options) { _, which ->
                            val sign = (which == 0)
                            ma.getApkOpManager().performQuickMerge(apkInfo, activePane, sign)
                        }
                        .show()
                }
            } else {
                val intent = Intent(context, io.captain.tools.ui.merger.ApkMergerActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    setDataAndType(Uri.fromFile(File(file.path)), "application/octet-stream")
                }
                context.startActivity(intent)
            }
        }

        btnCancel.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun installApks(context: Context, apksFile: File) {
        val progress = showLoadingDialog(context, context.getString(R.string.installing))
        val repo = ApkRepository()
        repo.loadSplitItems(apksFile, object : ApkRepository.SplitItemsCallback {
            override fun onResult(items: List<SplitItem>) {
                items.forEach { it.isSelected = true }
                repo.installSelectedSplits(context, apksFile, items, object : ApkRepository.ApkOperationCallback {
                    override fun onProgress(c: Long, t: Long, n: String) {
                        TaskScheduler.runOnMain {
                            updateLoadingDialog(progress, n, if (t > 0) (c * 100 / t).toInt() else -1)
                        }
                    }
                    override fun onSuccess(count: Int) {
                        TaskScheduler.runOnMain { progress.dismiss() }
                    }
                    override fun onFailure(e: Exception) {
                        TaskScheduler.runOnMain {
                            progress.dismiss()
                            Toast.makeText(context, context.getString(R.string.error_prefix, e.message), Toast.LENGTH_LONG).show()
                        }
                    }
                })
            }
            override fun onError(e: Exception) {
                TaskScheduler.runOnMain {
                    progress.dismiss()
                    Toast.makeText(context, context.getString(R.string.error_prefix, e.message), Toast.LENGTH_SHORT).show()
                }
            }
        })
    }

    private fun showMultiDexDialog(context: Context, file: FileModel, editorLauncher: ActivityResultLauncher<Intent>) {
        val path = file.path
        
        TaskScheduler.submit(object : TaskScheduler.Task("Listing DEX", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                var apkPath: String? = null
                val dexEntries = mutableListOf<String>()

                if (path.contains("!")) {
                    apkPath = path.split("!")[0]
                    val nativeEntries = io.captain.tools.core.NativeEngine.nativeGetArchiveEntries(apkPath, null)
                    nativeEntries?.forEach { entryLine ->
                        val parts = entryLine.split("|")
                        if (parts.size >= 1) {
                            val name = parts[0]
                            if (name.lowercase(Locale.ROOT).endsWith(".dex") && !name.contains("/")) {
                                dexEntries.add(name)
                            }
                        }
                    }
                } else {
                    val localFile = File(path)
                    val parent = localFile.parentFile
                    parent?.listFiles()?.forEach { f ->
                        if (f.isFile && f.name.lowercase(Locale.ROOT).endsWith(".dex")) {
                            dexEntries.add(f.name)
                        }
                    }
                }

                // WORLD-CLASS NATURAL SORT: classes.dex, classes2.dex, ..., classes10.dex
                // Uses the global comparator which already handles classes.dex -> classes1.dex logic.
                dexEntries.sortWith { a, b -> NATURAL_SORT_COMPARATOR.compare(a, b) }

                TaskScheduler.runOnMain {
                    if (dexEntries.isEmpty()) {
                        Toast.makeText(context, "No DEX files found", Toast.LENGTH_SHORT).show()
                        return@runOnMain
                    }

                    val items = dexEntries.toTypedArray()
                    val checked = BooleanArray(items.size)
                    val currentFileName = if (path.contains("!")) path.substring(path.lastIndexOf("!") + 1) else File(path).name
                    
                    for (i in items.indices) {
                        if (items[i].equals(currentFileName, ignoreCase = true)) checked[i] = true
                    }

                    val finalApkPath = apkPath
                    val parentPath = if (apkPath == null) File(path).parent else null

                    val dialog = AlertDialog.Builder(context, R.style.CustomAlertDialog)
                        .setTitle(R.string.select_components)
                        .setMultiChoiceItems(items, checked) { _, which, isChecked -> 
                            checked[which] = isChecked 
                        }
                        .setPositiveButton(R.string.open) { _, _ ->
                            val selectedPaths = arrayListOf<String>()
                            for (i in items.indices) {
                                if (checked[i]) {
                                    if (finalApkPath != null) selectedPaths.add("$finalApkPath!${items[i]}")
                                    else selectedPaths.add(File(parentPath, items[i]).absolutePath)
                                }
                            }
                            if (selectedPaths.isEmpty()) return@setPositiveButton

                            val intent = Intent(context, io.captain.tools.ui.dex.DexEliteEditorActivity::class.java).apply {
                                if (selectedPaths.size == 1) putExtra("dexPath", selectedPaths[0])
                                else putStringArrayListExtra("dexPaths", selectedPaths)
                            }
                            editorLauncher.launch(intent)
                        }
                        .setNeutralButton(R.string.menu_select_all, null)
                        .setNegativeButton(R.string.cancel, null)
                        .create()

                    dialog.setOnShowListener {
                        val neutralButton = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
                        neutralButton.setOnClickListener {
                            val allChecked = checked.all { it }
                            val target = !allChecked
                            for (i in checked.indices) {
                                checked[i] = target
                                dialog.listView.setItemChecked(i, target)
                            }
                            neutralButton.text = if (target) "Deselect All" else context.getString(R.string.menu_select_all)
                        }
                    }
                    dialog.show()
                }
            }
        })
    }

    private fun openViewer(context: Context, className: String, extraKey: String, extraValue: String) {
        try {
            val cls = Class.forName(className)
            val intent = Intent(context, cls).apply {
                putExtra(extraKey, extraValue)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, R.string.err_viewer_not_ready, Toast.LENGTH_SHORT).show()
        }
    }

    private fun isImage(name: String): Boolean =
        name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") || name.endsWith(".webp") || name.endsWith(".bmp")

    private fun isVideo(name: String): Boolean =
        name.endsWith(".mp4") || name.endsWith(".mkv") || name.endsWith(".3gp") || name.endsWith(".webm")

    private fun isAudio(name: String): Boolean =
        name.endsWith(".mp3") || name.endsWith(".wav") || name.endsWith(".ogg") ||
        name.endsWith(".m4a") || name.endsWith(".aac") || name.endsWith(".flac") ||
        name.endsWith(".opus")

    @JvmStatic
    fun openWith(context: Context, file: FileModel) {
        try {
            val path = file.path
            var targetFile = File(path)
            
            if (path.contains("!")) {
                val tempDir = File(context.cacheDir, "external_open")
                if (!tempDir.exists()) tempDir.mkdirs()
                
                val fileName = if (file.name.isNotEmpty()) file.name else "temp_file"
                val tempFile = File(tempDir, fileName)
                
                val ma = ZApp.getMainActivity()
                val password = ma?.getActiveViewModel()?.zipPassword
                
                extractZipEntry(path, tempFile, password)
                targetFile = tempFile
                
                ma?.getApkOpManager()?.startModificationWatch(tempFile.absolutePath, path, ma.activePane)
            }

            if (!targetFile.exists()) {
                Toast.makeText(context, R.string.file_not_found, Toast.LENGTH_SHORT).show()
                return
            }

            val extension = MimeTypeMap.getFileExtensionFromUrl(Uri.fromFile(targetFile).toString())
            val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "*/*"

            val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", targetFile)

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            val chooser = Intent.createChooser(intent, context.getString(R.string.open_with))
            context.startActivity(chooser)
        } catch (e: Exception) {
            Toast.makeText(context, context.getString(R.string.error_prefix, e.message), Toast.LENGTH_SHORT).show()
        }
    }
}
