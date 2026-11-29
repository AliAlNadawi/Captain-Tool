package io.captain.tools.util

import android.content.Context
import android.widget.ArrayAdapter
import android.view.LayoutInflater
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.google.android.material.textfield.TextInputLayout
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.core.archive.ArchiveEngine

import io.captain.tools.data.repository.FileRepository
import io.captain.tools.model.FileModel
import android.app.NotificationChannel
import android.app.NotificationManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.google.android.material.snackbar.Snackbar
import io.captain.tools.util.ZLog
import io.captain.tools.ui.main.FileFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import java.io.File
import java.util.*

/**
 * واجهة لفصل FileOperationManager عن MainActivity وفقاً لقواعد AI_RULES.md (منع الربط المحكم).
 */
interface FileOperationHost {
    fun notifyDirectoryChanged(path: String)
    fun markApkAsModified(apkPath: String)
    fun showSignApkDialog(apkPath: String, keyProfile: String, pane: FileFragment)
    fun requestPasswordForArchive(zipFile: File, subPath: String, onPasswordEntered: (String) -> Unit)
}

/**
 * Manager to handle UI-bound file operations, decoupling MainActivity from direct Repository calls and Dialog management.
 */
class FileOperationManager(private val context: Context, private val repository: FileRepository) {

    private val settings = SettingsManager(context)
    private val operationHost: FileOperationHost?
        get() = context as? FileOperationHost


    fun deleteFiles(items: List<FileModel>, pane: FileFragment) {

        if (items.isEmpty()) return

        val isInternal = items.any { it.path.contains("!") }
        
        if (isInternal) {
            context.showApkDeleteDialog(items.size) {
                performPermanentDelete(items, pane)
            }
        } else {
            context.showDeleteConfirmationDialog(items) { permanent ->
                if (permanent) {
                    performPermanentDelete(items, pane)
                } else {
                    TrashManager.moveToTrash(context, items)
                    Toast.makeText(context, R.string.trash_move_success, Toast.LENGTH_SHORT).show()
                    pane.clearSelection()
                    pane.refresh()
                }
            }
        }
    }

    private fun performPermanentDelete(items: List<FileModel>, pane: FileFragment) {
        val progressDialog = showLoadingDialog(context, R.string.processing)
        val password = pane.viewModel.zipPassword ?: ""

        repository.deleteItems(items, password, object : FileRepository.FileOperationCallback {
            override fun onProgress(current: Long, total: Long, name: String) {
                TaskScheduler.runOnMain {
                    val percent = if (total > 0 && current >= 0) ((current * 100 / total).toInt()) else -1
                    progressDialog.updateLoading(name, percent)
                }
            }

            override fun onSuccess(successCount: Int) {
                TaskScheduler.runOnMain {
                    progressDialog.dismiss()
                    pane.clearSelection()
                    pane.refresh()
                    
                    pane.getCurrentDir()?.absolutePath?.let {
                        operationHost?.notifyDirectoryChanged(it)
                    }

                    // Mark APK as modified if needed (Sovereign level logic)
                    items.firstOrNull { it.path.contains("!") }?.let {
                        val apkPath = it.path.split("!")[0]
                        operationHost?.markApkAsModified(apkPath)
                    }
                    
                    Toast.makeText(context, R.string.deleted_successfully, Toast.LENGTH_SHORT).show()
                }
            }

            override fun onFailure(e: Exception) {
                TaskScheduler.runOnMain {
                    progressDialog.dismiss()
                    Toast.makeText(context, context.getString(R.string.error_prefix, e.message), Toast.LENGTH_SHORT).show()
                }
            }
        })
    }

    fun cleanFolders(items: List<FileModel>, pane: FileFragment) {
        val title = R.string.clean_folder
        val containsSensitive = items.any { isSensitiveFolder(it.path) }
        val isCritical = containsSensitive

        val message = if (items.size == 1) {
            val item = items[0]
            if (isSensitiveFolder(item.path)) {
                context.getString(R.string.clean_sensitive_warning, item.name)
            } else {
                context.getString(R.string.clean_folder_confirm_single, item.name)
            }
        } else {
            if (containsSensitive) {
                context.getString(R.string.clean_sensitive_multiple_warning)
            } else {
                context.getString(R.string.clean_folder_confirm, items.size)
            }
        }

        context.showModernAlertInternal(title, message, R.string.yes, isCritical) {
            val progressDialog = showLoadingDialog(context, R.string.processing)
            repository.cleanFolders(items, object : FileRepository.FileOperationCallback {
                override fun onProgress(current: Long, total: Long, name: String) {
                    TaskScheduler.runOnMain {
                        updateLoadingDialog(progressDialog, context.getString(R.string.processing) + " ($current/$total)", ((current * 100 / total).toInt()))
                    }
                }
                override fun onSuccess(successCount: Int) {
                    TaskScheduler.runOnMain {
                        progressDialog.dismiss()
                        pane.clearSelection()
                        pane.refresh()
                        
                        pane.getCurrentDir()?.absolutePath?.let {
                            operationHost?.notifyDirectoryChanged(it)
                        }

                        Toast.makeText(context, R.string.clean_folder_success, Toast.LENGTH_SHORT).show()
                    }
                }

                override fun onFailure(e: Exception) {
                    TaskScheduler.runOnMain {
                        progressDialog.dismiss()
                        Toast.makeText(context, context.getString(R.string.error_prefix, e.message), Toast.LENGTH_SHORT).show()
                    }
                }
            })
        }
    }

    private fun isSensitiveFolder(path: String): Boolean {
        val lower = path.lowercase()
        return lower.contains("/android/data") || 
               lower.contains("/android/obb") || 
               lower.contains("/dcim") || 
               lower.contains("/pictures") ||
               lower.equals("/system") ||
               lower.equals("/data") ||
               lower.equals("/vendor") ||
               lower.equals("/etc")
    }

    fun copyMoveFiles(items: List<FileModel>, sourcePane: FileFragment, targetPane: FileFragment?, isCopy: Boolean) {
        val targetDir = targetPane?.currentDir
        val sourceDir = sourcePane.currentDir

        if (targetDir == null) {
            Toast.makeText(context, R.string.err_target_pane_not_available, Toast.LENGTH_SHORT).show()
            return
        }

        val targetZipPath = targetPane?.getZipPath()
        if (targetZipPath != null) {
            performCopyIntoZip(items, targetDir, targetZipPath, targetPane, isCopy)
            return
        }

        if (items.size == 1 && sourceDir?.absolutePath == targetDir.absolutePath) {
            val item = items[0]
            showEditTextDialog(
                context,
                if (isCopy) R.string.copy_to_other_side else R.string.move_to_other_side,
                R.string.file_name_hint,
                generateUniqueName(targetDir, item.name),
                validation = { input ->
                    if (input.isBlank()) context.getString(R.string.err_invalid_value)
                    else if (File(targetDir, input).exists()) context.getString(R.string.error_file_exists)
                    else null
                }
            ) { newName ->
                startCopyMoveTask(items, targetDir, sourcePane, targetPane, isCopy, mapOf(item.path to newName))
            }
            return
        }

        val conflicts = items.filter { File(targetDir, it.name).exists() }
        val resolutionMap = mutableMapOf<String, String>()

        if (conflicts.isNotEmpty()) {
            resolveConflicts(conflicts, targetDir, isCopy, 0, null) { finalMap ->
                if (finalMap == null) return@resolveConflicts
                resolutionMap.putAll(finalMap)
                startCopyMoveTask(items, targetDir, sourcePane, targetPane, isCopy, resolutionMap)
            }
        } else {
            startCopyMoveTask(items, targetDir, sourcePane, targetPane, isCopy, resolutionMap)
        }
    }

    private fun resolveConflicts(
        conflicts: List<FileModel>,
        targetDir: File,
        isCopy: Boolean,
        index: Int,
        globalStrategy: ConflictStrategy?,
        onComplete: (Map<String, String>?) -> Unit
    ) {
        if (index >= conflicts.size) {
            onComplete(mutableMapOf())
            return
        }

        val current = conflicts[index]
        val existing = FileModel(File(targetDir, current.name))

        if (globalStrategy != null) {
            val resolution = handleStrategy(current, targetDir, globalStrategy)
            resolveConflicts(conflicts, targetDir, isCopy, index + 1, globalStrategy) { rest ->
                if (rest == null) onComplete(null)
                else onComplete(mutableMapOf(current.path to resolution).apply { putAll(rest) })
            }
            return
        }

        showConflictDialog(context, current, existing, isCopy) { strategy, applyToAll ->
            val resolution = handleStrategy(current, targetDir, strategy)
            val newGlobalStrategy = if (applyToAll) strategy else null
            
            resolveConflicts(conflicts, targetDir, isCopy, index + 1, newGlobalStrategy) { rest ->
                if (rest == null) onComplete(null)
                else onComplete(mutableMapOf(current.path to resolution).apply { putAll(rest) })
            }
        }
    }

    private fun handleStrategy(file: FileModel, targetDir: File, strategy: ConflictStrategy): String {
        return when (strategy) {
            ConflictStrategy.REPLACE -> file.name
            ConflictStrategy.SKIP -> "SKIP_TOKEN"
            ConflictStrategy.KEEP_BOTH -> generateUniqueName(targetDir, file.name)
        }
    }

    private fun startCopyMoveTask(
        items: List<FileModel>,
        targetDir: File,
        sourcePane: FileFragment,
        targetPane: FileFragment,
        isCopy: Boolean,
        resolutionMap: Map<String, String>
    ) {
        val title = if (isCopy) context.getString(R.string.copy_to_other_side) else context.getString(R.string.move_to_other_side)

        // تشغيل الخدمة الأمامية (Foreground Service) لضمان عدم توقف النقل عند قفل الشاشة أو الخروج
        io.captain.tools.core.system.FileTransferService.start(context, isCopy, items.size)

        val dualProgress = showDualProgressDialog(context, title) {
            io.captain.tools.core.system.FileTransferService.requestCancel()
        }

        val callback = object : FileRepository.FileOperationCallback {
            override fun onDetailedProgress(info: io.captain.tools.core.system.FileTransferEngine.ProgressInfo) {
                TaskScheduler.runOnMain {
                    dualProgress.updateProgress(info)
                }
            }

            override fun onProgress(current: Long, total: Long, name: String) {
                // Handled in onDetailedProgress with full accuracy
            }

            override fun onSuccess(successCount: Int) {
                TaskScheduler.runOnMain {
                    io.captain.tools.core.system.FileTransferService.stop(context)
                    dualProgress.dismiss()
                    
                    sourcePane.clearSelection()
                    sourcePane.refresh()
                    targetPane.refresh()
                    
                    sourcePane.getCurrentDir()?.absolutePath?.let { operationHost?.notifyDirectoryChanged(it) }
                    targetPane.getCurrentDir()?.absolutePath?.let { operationHost?.notifyDirectoryChanged(it) }

                    val total = items.size
                    val skipped = total - successCount
                    val msg = if (isCopy) {
                        if (skipped > 0) context.getString(R.string.items_copied_skipped, successCount, skipped)
                        else context.getString(R.string.copied_successfully, successCount)
                    } else {
                        if (skipped > 0) context.getString(R.string.items_moved_skipped, successCount, skipped)
                        else context.getString(R.string.moved_successfully, successCount)
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }

            override fun onFailure(e: Exception) {
                TaskScheduler.runOnMain {
                    io.captain.tools.core.system.FileTransferService.stop(context)
                    dualProgress.dismiss()
                    val isCancelled = e is java.util.concurrent.CancellationException || io.captain.tools.core.system.FileTransferService.isCancelledRequested
                    if (isCancelled) {
                        sourcePane.refresh()
                        targetPane.refresh()
                        Toast.makeText(context, "تم إلغاء عملية النقل وتنظيف الملفات الجزئية", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, context.getString(R.string.error_prefix, e.message), Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        val password = sourcePane.getViewModel().zipPassword ?: ""
        if (isCopy) repository.copyItems(items, targetDir, password, resolutionMap, callback)
        else repository.moveItems(items, targetDir, password, resolutionMap, callback)
    }

    fun renameFile(model: FileModel, pane: FileFragment) {
        val zipPath = pane.getZipPath()
        val currentZipFile = pane.getCurrentDir()

        if (zipPath != null && currentZipFile != null && currentZipFile.name.lowercase().endsWith(".apk")) {
            context.showApkRenameDialog(model.name) { newName ->
                performZipRename(model, newName, pane)
            }
        } else {
            showEditTextDialog(context, R.string.rename, R.string.file_name_hint, model.name, object : OnTextEnteredListener {
                override fun onTextEntered(newName: String) {
                    if (zipPath != null && currentZipFile != null) {
                        try {
                            performZipRename(model, newName, pane)
                            pane.refresh()
                            pane.getCurrentDir()?.absolutePath?.let {
                                operationHost?.notifyDirectoryChanged(it)
                            }
                        } catch (e: Exception) {
                            Toast.makeText(context, context.getString(R.string.rename_failed) + ": " + e.message, Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                            try {
                                if (model.path.contains("!")) {
                                    val password = pane.getViewModel().zipPassword ?: ""
                                    repository.renameZipItem(model.path, newName, password)
                                } else {
                                    val file = model.realFile ?: File(model.path)
                                    repository.renameItem(file, newName)
                                }
                                TaskScheduler.runOnMain {
                                    pane.refresh()
                                    pane.getCurrentDir()?.absolutePath?.let {
                                        operationHost?.notifyDirectoryChanged(it)
                                    }
                                }
                            } catch (e: Exception) {
                                TaskScheduler.runOnMain {
                                    Toast.makeText(context, context.getString(R.string.rename_failed) + ": " + e.message, Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                }
            })
        }
    }

    private fun performZipRename(model: FileModel, newName: String, pane: FileFragment) {
        val zipFile = pane.getCurrentDir() ?: return
        val password = pane.getViewModel().zipPassword
        val oldEntryName = model.path.substringAfter("!")
        
        val parentPath = if (oldEntryName.contains("/")) oldEntryName.substringBeforeLast("/") + "/" else ""
        val newEntryName = parentPath + newName
        
        TaskScheduler.submit(object : TaskScheduler.Task("Zip Rename", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    val startTime = System.currentTimeMillis()
                    var success = false
                    if (password == null && oldEntryName.length == newEntryName.length) {
                        if (io.captain.tools.core.NativeEngine.nativeSurgicalRename(zipFile.absolutePath, oldEntryName, newEntryName)) {
                            io.captain.tools.util.ZLog.d("[RENAME_FINISH] Completed SURGICALLY (Instant) in ${System.currentTimeMillis() - startTime}ms")
                            success = true
                        }
                    }
                    
                    if (!success) {
                        ArchiveEngine.renameEntry(zipFile, oldEntryName, newEntryName, password)
                    }

                    TaskScheduler.runOnMain {
                        pane.getViewModel().invalidateZipCache(zipFile.absolutePath)
                        pane.refresh()
                        operationHost?.markApkAsModified(zipFile.absolutePath)
                    }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain { Toast.makeText(context, "Rename failed: ${e.message}", Toast.LENGTH_SHORT).show() }
                }
            }
        })
    }

    private fun checkAndShowSignPrompt(zipFile: File, pane: FileFragment) {
        if (!zipFile.name.lowercase().endsWith(".apk")) return
        val host = operationHost ?: return
        host.markApkAsModified(zipFile.absolutePath)
        
        AlertDialog.Builder(context, R.style.CustomAlertDialog)
            .setTitle("تنبيه التعديل")
            .setMessage("هذا الملف تم تعديله أو إضافته. هل تريد الحفظ والتوقيع؟")
            .setPositiveButton("نعم") { _, _ ->
                host.showSignApkDialog(zipFile.absolutePath, "Default", pane)
            }
            .setNegativeButton("لاحقاً", null)
            .show()
    }

    fun createItem(parent: File, pane: FileFragment, isDirectory: Boolean) {
        val title = if (isDirectory) R.string.new_folder else R.string.new_file
        val hint = if (isDirectory) R.string.folder_name_hint else R.string.file_name_hint
        val zipPath = pane.getZipPath()

        showEditTextDialog(context, title, hint, null, object : OnTextEnteredListener {
            override fun onTextEntered(name: String) {
                if (zipPath != null) {
                    performZipCreate(parent, zipPath, name, isDirectory, pane)
                } else {
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                        try {
                            repository.createItem(parent, name, isDirectory)
                            TaskScheduler.runOnMain {
                                pane.refresh()
                                operationHost?.notifyDirectoryChanged(parent.absolutePath)
                            }
                        } catch (e: Exception) {
                            TaskScheduler.runOnMain {
                                Toast.makeText(context, context.getString(R.string.error_prefix, e.message), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }
        })
    }

    private fun performZipCreate(zipFile: File, zipPath: String, name: String, isDirectory: Boolean, pane: FileFragment) {
        val entryName = zipPath + name + (if (isDirectory) "/" else "")
        val password = pane.getViewModel().zipPassword
        
        TaskScheduler.submit(object : TaskScheduler.Task("Zip Create", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    val content = if (isDirectory) ByteArray(0) else "".toByteArray()
                    ArchiveEngine.updateEntry(zipFile, entryName, content, password)
                    TaskScheduler.runOnMain {
                        pane.getViewModel().invalidateZipCache(zipFile.absolutePath)
                        pane.refresh()
                        checkAndShowSignPrompt(zipFile, pane)
                    }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain { Toast.makeText(context, "Create failed: ${e.message}", Toast.LENGTH_SHORT).show() }
                }
            }
        })
    }

    fun compressFiles(items: List<FileModel>, pane: FileFragment) {
        val v = LayoutInflater.from(context).inflate(R.layout.dialog_compress, null)
        val dialog = AlertDialog.Builder(context, R.style.CustomAlertDialog).setView(v).create()

        val etName = v.findViewById<EditText>(R.id.etArchiveName)
        val spFormat = v.findViewById<Spinner>(R.id.spFormat)
        val spLevel = v.findViewById<Spinner>(R.id.spLevel)
        val spMethod = v.findViewById<Spinner>(R.id.spMethod)
        val spEncryption = v.findViewById<Spinner>(R.id.spEncryption)
        val spSplit = v.findViewById<Spinner>(R.id.spSplit)
        val etPassword = v.findViewById<EditText>(R.id.etPassword)
        val cbDelete = v.findViewById<CheckBox>(R.id.cbDeleteAfter)
        val cbEncryptHeaders = v.findViewById<CheckBox>(R.id.cbEncryptHeaders)
        val cbRecovery = v.findViewById<CheckBox>(R.id.cbRecoveryRecord)
        val tvVault = v.findViewById<TextView>(R.id.tvPasswordVault)
        val vault = PasswordVault(context)

        spFormat.adapter = ArrayAdapter.createFromResource(context, R.array.archive_formats, android.R.layout.simple_spinner_dropdown_item)
        spLevel.adapter = ArrayAdapter.createFromResource(context, R.array.compression_levels, android.R.layout.simple_spinner_dropdown_item)
        spMethod.adapter = ArrayAdapter.createFromResource(context, R.array.compression_methods, android.R.layout.simple_spinner_dropdown_item)
        spEncryption.adapter = ArrayAdapter.createFromResource(context, R.array.encryption_methods, android.R.layout.simple_spinner_dropdown_item)
        spSplit.adapter = ArrayAdapter.createFromResource(context, R.array.split_sizes, android.R.layout.simple_spinner_dropdown_item)

        spLevel.setSelection(3) 
        etName.setText(items[0].name)

        spFormat.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                val format = spFormat.selectedItem.toString().lowercase()
                val is7z = format == "7z"
                val isZip = format == "zip"
                val isZstd = format.endsWith(".zst")

                v.findViewById<View>(R.id.layoutMethod).visibility = if (is7z || isZstd) View.VISIBLE else View.GONE
                v.findViewById<View>(R.id.layoutEncryption).visibility = if (is7z || isZip) View.VISIBLE else View.GONE
                v.findViewById<View>(R.id.layoutSplit).visibility = if (is7z || isZip) View.VISIBLE else View.GONE
                v.findViewById<View>(R.id.layoutLevel).visibility = if (format == "tar") View.GONE else View.VISIBLE

                val isEncrypted = spEncryption.selectedItemPosition > 0
                cbEncryptHeaders.visibility = if (isEncrypted && (format == "7z" || format == "zip")) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        spEncryption.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                val isEncrypted = position > 0
                v.findViewById<View>(R.id.tilPassword).visibility = if (isEncrypted) View.VISIBLE else View.GONE
                tvVault.visibility = if (isEncrypted && vault.getPasswords().isNotEmpty()) View.VISIBLE else View.GONE
                
                val format = spFormat.selectedItem.toString().lowercase()
                cbEncryptHeaders.visibility = if (isEncrypted && (format == "7z" || format == "zip")) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        tvVault.setOnClickListener {
            val passwords = vault.getPasswords().toTypedArray()
            AlertDialog.Builder(context, R.style.CustomAlertDialog).setTitle(R.string.password_vault).setItems(passwords) { _, which -> etPassword.setText(passwords[which]) }.show()
        }

        v.findViewById<View>(R.id.btnCancel).setOnClickListener { dialog.dismiss() }
        v.findViewById<View>(R.id.btnOk).setOnClickListener {
            val name = etName.text.toString().trim()
            if (name.isEmpty()) return@setOnClickListener
            
            val format = spFormat.selectedItem.toString()
            val level = spLevel.selectedItemPosition
            val method = spMethod.selectedItemPosition
            val encryption = spEncryption.selectedItem.toString()
            val splitSize = spSplit.selectedItem.toString()
            val password = etPassword.text.toString()
            val deleteAfter = cbDelete.isChecked
            val encryptHeaders = cbEncryptHeaders.isChecked
            val addRecovery = cbRecovery.isChecked

            if (password.isNotEmpty()) vault.savePassword(password)

            val targetZip = File(items[0].realFile?.parentFile, "$name.${format.lowercase()}")
            dialog.dismiss()
            
            val params = android.os.Bundle().apply {
                putStringArrayList("filePaths", ArrayList(items.map { it.path }))
                putString("archivePath", targetZip.absolutePath)
                putString("format", format)
                putInt("level", level)
                putInt("method", method)
                putString("encryption", encryption)
                putString("password", password)
                putString("splitSize", splitSize)
                putBoolean("deleteAfter", deleteAfter)
                putBoolean("encryptHeaders", encryptHeaders)
                putBoolean("addRecovery", addRecovery)
            }

            val progressDialog = showLoadingDialog(context, R.string.compressing)
            io.captain.tools.core.system.WorkerManager.executeRemoteTask("COMPRESS", params, object : io.captain.tools.core.system.WorkerManager.TaskCallback() {
                override fun onProgress(current: Long, total: Long, msg: String?) {
                    TaskScheduler.runOnMain {
                        val percent = if (total > 0) (current * 100 / total) else -1
                        updateLoadingDialog(progressDialog, msg ?: context.getString(R.string.compressing), percent.toInt())
                    }
                }
                override fun onSuccess(result: android.os.Bundle?) {
                    TaskScheduler.runOnMain {
                        progressDialog.dismiss()
                        pane.refresh()
                        pane.getCurrentDir()?.absolutePath?.let { operationHost?.notifyDirectoryChanged(it) }
                        Toast.makeText(context, R.string.saved_successfully, Toast.LENGTH_SHORT).show()
                    }
                }
                override fun onFailure(error: String?) {
                    TaskScheduler.runOnMain {
                        progressDialog.dismiss()
                        Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                    }
                }
            })
        }
        dialog.show()
        dialog.window?.let { window ->
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window.setLayout((context.resources.displayMetrics.widthPixels * 0.92).toInt(), android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    fun extractZip(model: FileModel, destDir: File, pane: FileFragment, password: String? = null) {
        val zipFile = model.realFile ?: File(model.path)
        val is7z = zipFile.name.lowercase().endsWith(".7z")
        val isZip = zipFile.name.lowercase().endsWith(".zip")

        if (password == null) {
            if (isZip) {
                try {
                    if (net.lingala.zip4j.ZipFile(zipFile).isEncrypted) {
                        operationHost?.requestPasswordForArchive(zipFile, "") { pwd: String -> extractZip(FileModel(zipFile), destDir, pane, pwd) }
                        return
                    }
                } catch (ignored: Exception) {}
            } else if (is7z) {
                try {
                    org.apache.commons.compress.archivers.sevenz.SevenZFile.Builder().setFile(zipFile).get().use {  }
                } catch (e: Exception) {
                    if (e.message?.contains("password", ignoreCase = true) == true || e is org.apache.commons.compress.PasswordRequiredException) {
                        operationHost?.requestPasswordForArchive(zipFile, "") { pwd: String -> extractZip(FileModel(zipFile), destDir, pane, pwd) }
                        return
                    }
                }
            }
        }

        val progressDialog = showLoadingDialog(context, R.string.extracting)
        val params = android.os.Bundle().apply {
            putString("zipPath", zipFile.absolutePath)
            putString("destPath", destDir.absolutePath)
            putString("password", password)
        }

        io.captain.tools.core.system.WorkerManager.executeRemoteTask("EXTRACT", params, object : io.captain.tools.core.system.WorkerManager.TaskCallback() {
            override fun onProgress(current: Long, total: Long, msg: String?) {
                TaskScheduler.runOnMain {
                    val percent = if (total > 0) (current * 100 / total) else -1
                    updateLoadingDialog(progressDialog, msg ?: context.getString(R.string.extracting), percent.toInt())
                }
            }
            override fun onSuccess(result: android.os.Bundle?) {
                TaskScheduler.runOnMain {
                    progressDialog.dismiss()
                    pane.refresh()
                    operationHost?.notifyDirectoryChanged(destDir.absolutePath)
                    Toast.makeText(context, R.string.saved_successfully, Toast.LENGTH_SHORT).show()
                }
            }
            override fun onFailure(error: String?) {
                TaskScheduler.runOnMain {
                    progressDialog.dismiss()
                    Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                }
            }
        })
    }

    fun extractItemsFromZip(items: List<FileModel>, destDir: File, pane: FileFragment, password: String? = null) {
        val progressDialog = showLoadingDialog(context, R.string.extract_items)
        val finalPassword = password ?: ""
        repository.extractZipItems(items, destDir, finalPassword, object : FileRepository.FileOperationCallback {
            override fun onProgress(current: Long, total: Long, name: String) {
                TaskScheduler.runOnMain { updateLoadingDialog(progressDialog, context.getString(R.string.extract_items) + " $current/$total", ((current * 100 / total).toInt())) }
            }
            override fun onSuccess(successCount: Int) {
                TaskScheduler.runOnMain {
                    progressDialog.dismiss()
                    operationHost?.notifyDirectoryChanged(destDir.absolutePath)
                    Toast.makeText(context, R.string.saved_successfully, Toast.LENGTH_SHORT).show()
                }
            }
            override fun onFailure(e: Exception) {
                TaskScheduler.runOnMain {
                    progressDialog.dismiss()
                    Toast.makeText(context, e.message, Toast.LENGTH_SHORT).show()
                }
            }
        })
    }

    fun addItemsToArchive(items: List<FileModel>, archiveFile: File, targetPane: FileFragment) {
        val targetZipPath = targetPane.getZipPath() ?: ""
        performCopyIntoZip(items, archiveFile, targetZipPath, targetPane, true)
    }

    private fun performCopyIntoZip(items: List<FileModel>, zipFile: File, targetZipPath: String, targetPane: FileFragment, isCopy: Boolean) {
        val filesToAdd = items.mapNotNull { it.realFile }
        if (filesToAdd.isEmpty()) return
        val password = targetPane.getViewModel().zipPassword
        if (zipFile.name.lowercase().endsWith(".apk")) {
            context.showApkAddDialog(filesToAdd.size) {
                executeCopyIntoZip(zipFile, filesToAdd, targetZipPath, password, targetPane)
            }
        } else {
            executeCopyIntoZip(zipFile, filesToAdd, targetZipPath, password, targetPane)
        }
    }

    private fun executeCopyIntoZip(zipFile: File, filesToAdd: List<File>, targetZipPath: String, password: String?, targetPane: FileFragment) {
        TaskScheduler.submit(object : TaskScheduler.Task("Copy Into Zip", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    ArchiveEngine.addFilesToArchive(zipFile, filesToAdd, targetZipPath, password)
                    TaskScheduler.runOnMain {
                        targetPane.getViewModel().invalidateZipCache(zipFile.absolutePath)
                        targetPane.refresh()
                        operationHost?.markApkAsModified(zipFile.absolutePath)
                    }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain { Toast.makeText(context, "Copy failed: ${e.message}", Toast.LENGTH_SHORT).show() }
                }
            }
        })
    }

    fun addToVault(items: List<FileModel>, sourcePane: FileFragment, isCopy: Boolean) {
        val progressDialog = showLoadingDialog(context, R.string.processing)
        val vaultManager = io.captain.tools.core.security.VaultManager(context)
        TaskScheduler.submit(object : TaskScheduler.Task("Add to Vault", TaskScheduler.Priority.HIGH, "VAULT_TASK") {
            override fun onExecute() {
                var count = 0
                items.forEach { item ->
                    if (isCancelled()) return@forEach
                    TaskScheduler.runOnMain { updateLoadingDialog(progressDialog, item.name, (count * 100 / items.size)) }
                    try {
                        val file = item.realFile ?: File(item.path)
                        if (file.exists()) {
                            val fileToLock = if (isCopy) {
                                val tempFile = File(context.cacheDir, "vault_copy_${UUID.randomUUID()}")
                                if (file.isDirectory) file.copyRecursively(tempFile) else file.copyTo(tempFile)
                                tempFile
                            } else file
                            if (vaultManager.lock(fileToLock).isSuccess) count++
                            else if (isCopy) fileToLock.deleteRecursively()
                        }
                    } catch (e: Exception) { ZLog.e("VAULT: Lock failed for ${item.name}", e) }
                }
                TaskScheduler.runOnMain {
                    progressDialog.dismiss()
                    if (count > 0) {
                        if (!isCopy) {
                            sourcePane.clearSelection()
                            sourcePane.refresh()
                            sourcePane.getCurrentDir()?.absolutePath?.let { operationHost?.notifyDirectoryChanged(it) }
                        }
                        Toast.makeText(context, R.string.vault_lock_success, Toast.LENGTH_SHORT).show()
                    } else Toast.makeText(context, R.string.error_title, Toast.LENGTH_SHORT).show()
                }
            }
        })
    }
}
