package io.captain.tools.util

import android.animation.ObjectAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.util.Log
import android.provider.Settings
import io.captain.tools.util.PermissionHelper
import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.*
import com.google.android.material.button.MaterialButton
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.FileProvider
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.data.repository.ApkRepository
import io.captain.tools.model.ApkInfoModel
import io.captain.tools.model.FileModel
import io.captain.tools.ui.main.FileFragment
import net.lingala.zip4j.ZipFile
import io.captain.tools.core.signature.SignerService
import io.captain.tools.core.signature.SignatureVerifier
import io.captain.tools.model.KeyConfig
import io.captain.tools.core.system.WorkerManager
import io.captain.tools.ui.common.KeyManagementActivity
import io.captain.tools.util.Config
import io.captain.tools.core.signature.SignUtil
import io.captain.tools.util.formatSize
import io.captain.tools.util.showModernAlertInternal
import io.captain.tools.core.merger.manager.ApkMerger
import io.captain.tools.core.merger.utils.MergerFileUtils
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.*

/**
 * Manager to handle UI-bound APK operations, decoupling MainActivity from direct Repository calls and Dialog management.
 */
class ApkOperationManager(private val context: Context, private val repository: ApkRepository) {

    private val settings = SettingsManager(context)
    private val modifiedPaths: MutableSet<String> = HashSet()
    
    // MT Manager Style: Track temporary files being watched for updates
    private val watchingFiles = mutableMapOf<String, String>() // tempPath to original composite path (zip!entry)
    
    init {
        loadWatchingFiles()
    }

    private fun loadWatchingFiles() {
        val prefs = context.getSharedPreferences("watching_files", Context.MODE_PRIVATE)
        val all = prefs.all
        for ((k, v) in all) {
            if (v is String) watchingFiles[k] = v
        }
    }

    private fun saveWatchingFiles() {
        val prefs = context.getSharedPreferences("watching_files", Context.MODE_PRIVATE)
        prefs.edit().apply {
            clear()
            for ((k, v) in watchingFiles) putString(k, v)
            apply()
        }
    }

    private fun getViewModel(): io.captain.tools.viewmodel.MainViewModel? {
        return (context as? io.captain.tools.ui.main.MainActivity)?.getMainViewModel()
    }


    fun markAsModified(path: String?) {
        if (path == null) return
        
        // If the path contains "!", it's an internal file
        if (path.contains("!")) {
            val bundlePath = path.split("!", limit = 2)[0]
            modifiedPaths.add(bundlePath)
        } else {
            modifiedPaths.add(path)
        }
    }

    fun getModifiedPaths(): Set<String> = modifiedPaths
    fun getApkOpManager(): ApkOperationManager = this

    fun showApkInfoDialog(file: FileModel, activePane: FileFragment, simplified: Boolean = false) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_apk_info, null)
        val dialog = AlertDialog.Builder(context, R.style.CustomAlertDialog).setView(dialogView).create()
        
        if (simplified) {
            dialogView.findViewById<View>(R.id.btnOpen)?.visibility = View.GONE
            dialogView.findViewById<View>(R.id.btnMergeApk)?.visibility = View.GONE
            dialogView.findViewById<View>(R.id.btnQuickEdit)?.visibility = View.GONE
        }
        
        var isFirstResult = true

        val path = file.path

        // MT Manager Style: Background Warm-up (Indexing)
        // This makes "Open" feel instant as the cache will be ready.
        if (path.lowercase(Locale.ROOT).endsWith(".apk") || path.lowercase(Locale.ROOT).endsWith(".zip")) {
            io.captain.tools.core.archive.ArchiveEngine.warmUp(File(path))
        }

        repository.getApkInfo(context, path, object : ApkRepository.ApkInfoCallback {
            override fun onResult(info: ApkInfoModel) {
                TaskScheduler.runOnMain {
                    if (isFirstResult) {
                        displayApkInfoDialogInternal(info, activePane, dialogView, dialog)
                        isFirstResult = false
                    } else {
                        updateApkInfoDialog(info, dialogView)
                    }
                }
            }

            override fun onError(e: Exception) {
                TaskScheduler.runOnMain {
                    if (isFirstResult) {
                        val fallbackName = File(file.path).name
                        val fallbackModel = ApkInfoModel(
                            fallbackName,
                            "unknown.package",
                            "1.0",
                            1L,
                            null,
                            file.path,
                            if (File(file.path).exists()) File(file.path).length() else 0L
                        )
                        fallbackModel.isFallback = true
                        displayApkInfoDialogInternal(fallbackModel, activePane, dialogView, dialog)
                        isFirstResult = false
                    } else {
                        dialog.dismiss()
                    }
                }
            }
        })
    }

    private fun displayApkInfoDialogInternal(info: ApkInfoModel, activePane: FileFragment, dialogView: View, dialog: AlertDialog) {
        val tvName = dialogView.findViewById<TextView>(R.id.apkName)
        val tvVersion = dialogView.findViewById<TextView>(R.id.apkVersion)
        val ivIcon = dialogView.findViewById<ImageView>(R.id.apkIcon)

        if (info.icon != null) {
            val cachedIcon = IconCacheManager.getIcon(context, info.path)
            if (cachedIcon != null) {
                ivIcon.setImageBitmap(cachedIcon)
            } else {
                ivIcon.setImageDrawable(info.icon)
                TaskScheduler.submit(object : TaskScheduler.Task("Save Icon to Cache", TaskScheduler.Priority.LOW) {
                    override fun onExecute() {
                        drawableToBitmap(info.icon, 128)?.let { 
                            IconCacheManager.saveIcon(context, info.path, it) 
                        }
                    }
                })
            }
        } else {
            ivIcon.setImageResource(R.mipmap.ic_launcher)
        }
        
        tvName.text = info.label
        tvVersion.text = if (info.isFallback) info.size.formatSize() else info.versionName

        setupLongClickToCopy(tvName, context.getString(R.string.app_name), info.label)
        setupLongClickToCopy(tvVersion, context.getString(R.string.version_name), info.versionName)

        val rowPackage = dialogView.findViewById<View>(R.id.detailPackage)
        val rowVersionCode = dialogView.findViewById<View>(R.id.detailVersionCode)
        val rowSdk = dialogView.findViewById<View>(R.id.detailSdk)
        val rowSize = dialogView.findViewById<View>(R.id.detailSize)
        val rowComponents = dialogView.findViewById<View>(R.id.detailComponents)

        val btnQuickEdit = dialogView.findViewById<View>(R.id.btnQuickEdit)
        val btnInstall = dialogView.findViewById<View>(R.id.btnInstall)

        if (info.isFallback) {
            btnQuickEdit?.visibility = View.GONE
            btnInstall?.visibility = View.GONE
            setDetailRow(rowPackage, context.getString(R.string.package_name), "Raw Archive / Merged Chunk")
            rowVersionCode?.visibility = View.GONE
            rowSdk?.visibility = View.GONE
            setDetailRow(rowSize, context.getString(R.string.file_size), info.size.formatSize())
            rowComponents?.visibility = View.GONE
        } else {
            setDetailRow(rowPackage, context.getString(R.string.package_name), info.packageName)
            setDetailRow(rowVersionCode, context.getString(R.string.version_code), info.versionCode.toString())
            setDetailRow(rowSdk, context.getString(R.string.sdk_versions), "Min: ${info.minSdk} / Target: ${info.targetSdk}")
            setDetailRow(rowSize, context.getString(R.string.file_size), info.size.formatSize())
            setDetailRow(rowComponents, context.getString(R.string.components), "${info.activityCount} Activities / ${info.serviceCount} Services")
        }

        updateApkInfoDialog(info, dialogView)

        setupLongClickToCopy(rowPackage, context.getString(R.string.package_name), info.packageName)
        setupLongClickToCopy(rowSize, context.getString(R.string.file_size), info.size.formatSize())

        dialogView.findViewById<View>(R.id.btnOpen).setOnClickListener {
            dialog.dismiss()
            activePane.loadZipContents(File(info.path), "")
        }

        dialogView.findViewById<View>(R.id.btnQuickEdit).setOnClickListener {
            dialog.dismiss()
            val intent = Intent(context, io.captain.tools.ui.editor.ManifestQuickEditActivity::class.java).apply {
                putExtra("filePath", info.path + "!AndroidManifest.xml")
            }
            val mainActivity = context as? io.captain.tools.ui.main.MainActivity
            if (mainActivity != null) {
                mainActivity.getEditorLauncher().launch(intent)
            } else {
                context.startActivity(intent)
            }
        }

        dialogView.findViewById<View>(R.id.btnInstall).setOnClickListener {
            dialog.dismiss()
            val path = info.path
            val file = File(path)
            val isUnsigned = info.signatureScheme?.contains("Unsigned", true) == true
            
            if (modifiedPaths.contains(path) || isUnsigned) {
                AlertDialog.Builder(context, R.style.CustomAlertDialog)
                    .setTitle(R.string.modified_apk_detected)
                    .setMessage(R.string.modified_apk_install_msg)
                    .setPositiveButton(R.string.sign) { _, _ ->
                        showSignApkDialog(path, info.packageName, activePane)
                    }
                    .setNegativeButton(R.string.install_anyway) { _, _ ->
                        installApk(file)
                    }
                    .setNeutralButton(R.string.cancel, null)
                    .show()
            } else {
                installApk(file)
            }
        }

        val btnMergeApk = dialogView.findViewById<View>(R.id.btnMergeApk)
        val isSplit = info.path.lowercase().run { endsWith(".apks") || endsWith(".xapk") || endsWith(".zip") || endsWith(".aspk") }
        if (isSplit) {
            btnMergeApk.visibility = View.VISIBLE
            btnMergeApk.setOnClickListener {
                dialog.dismiss()
                performQuickMerge(info, activePane)
            }
        } else {
            btnMergeApk.visibility = View.GONE
        }

        dialog.show()
    }

    fun performQuickMerge(info: ApkInfoModel, activePane: FileFragment, signApk: Boolean = true) {
        val progressView = LayoutInflater.from(context).inflate(R.layout.dialog_merger_progress, null)
        val progressDialog = AlertDialog.Builder(context, R.style.CustomAlertDialog)
            .setView(progressView)
            .setCancelable(false)
            .create()

        val progressIndicator = progressView.findViewById<com.google.android.material.progressindicator.LinearProgressIndicator>(R.id.progressIndicator)
        val tvStatus = progressView.findViewById<TextView>(R.id.tvStatus)
        val tvDetails = progressView.findViewById<TextView>(R.id.tvDetails)

        progressDialog.show()

        val inputFile = File(info.path)
        val outputFolder = inputFile.parentFile ?: context.cacheDir

        TaskScheduler.submit(object : TaskScheduler.Task(context.getString(R.string.merger_app_name), TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                // Speed Optimization: STORE (0) compression forced inside ApkMerger
                val apkMerger = ApkMerger(context, 0, signApk, true, false)
                val success = apkMerger.process(null, android.net.Uri.fromFile(inputFile), null, true, false, null, null, object : ApkMerger.ProgressListener {
                    override fun onStatusUpdate(status: String) {
                        TaskScheduler.runOnMain { 
                            tvStatus.text = status 
                        }
                    }
                    override fun onProgress(current: Int, total: Int) {
                        TaskScheduler.runOnMain {
                            if (total > 0) {
                                progressIndicator.isIndeterminate = false
                                progressIndicator.max = total
                                progressIndicator.progress = current
                                tvDetails.text = "$current / $total"
                            } else {
                                progressIndicator.isIndeterminate = true
                            }
                        }
                    }
                })

                if (success && apkMerger.mergedFile != null) {
                    val mergedFile = apkMerger.mergedFile
                    val finalOutFile = File(outputFolder, info.packageName + "_merged.apk")
                    val unusedFile = MergerFileUtils.getUnusedFile(finalOutFile)

                    MergerFileUtils.copyFile(mergedFile, unusedFile)

                    TaskScheduler.runOnMain {
                        progressDialog.dismiss()
                        Toast.makeText(context, R.string.merger_success_saved, Toast.LENGTH_SHORT).show()
                        activePane.refresh()
                    }
                } else {
                    throw Exception("Merge failed")
                }
            }

            override fun onError(e: Exception) {
                TaskScheduler.runOnMain {
                    progressDialog.dismiss()
                    AlertDialog.Builder(context, R.style.CustomAlertDialog)
                        .setTitle("Error")
                        .setMessage(e.message)
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        })
    }

    private fun updateApkInfoDialog(info: ApkInfoModel, dialogView: View) {
        val rowSignature = dialogView.findViewById<View>(R.id.detailSignature) ?: return
        val tvSig = rowSignature.findViewById<TextView>(R.id.detailValue) ?: return

        val sig = info.signatureScheme
        if (sig == null || sig == "Loading..." || sig == "جارِ المعالجة...") {
            tvSig.text = "جارِ المعالجة..."
            tvSig.setTextColor(Color.GRAY)
        } else {
            tvSig.text = sig
            tvSig.setTextColor(if (sig.contains("Unsigned", true)) Color.RED else Color.parseColor("#4CAF50"))
        }
    }

    private fun setDetailRow(row: View, label: String, value: String) {
        row.findViewById<TextView>(R.id.detailLabel).text = label
        row.findViewById<TextView>(R.id.detailValue).text = value
    }

    private fun setupLongClickToCopy(view: View, label: String, text: String?) {
        view.setOnLongClickListener {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager?
            val clip = ClipData.newPlainText(label, text)
            if (clipboard != null) {
                clipboard.setPrimaryClip(clip)
                Toast.makeText(context, context.getString(R.string.msg_copied, text), Toast.LENGTH_SHORT).show()
            }
            true
        }
    }


    fun updateBuildFabVisibility(fab: View?, activePane: FileFragment?) {
        if (fab == null) return

        if (modifiedPaths.isEmpty()) {
            fab.visibility = View.GONE
            return
        }

        val currentVisibleDir = activePane?.currentDir?.absolutePath ?: ""

        val validApks = HashSet<String>()
        for (p in modifiedPaths) {
            if (p.lowercase(Locale.ROOT).endsWith(".apk") && File(p).exists()) {
                val apkFile = File(p)
                val apkParentDir = apkFile.parent ?: ""

                val isUserInApkFolder = currentVisibleDir == apkParentDir
                val isViewingThisApk = activePane?.currentDir?.absolutePath?.startsWith(p) == true

                if (isUserInApkFolder || isViewingThisApk) {
                    validApks.add(p)
                }
            }
        }

        if (validApks.isEmpty()) {
            fab.visibility = View.GONE
            return
        }

        val wasHidden = fab.visibility != View.VISIBLE
        fab.visibility = View.VISIBLE
        fab.setOnClickListener { showFinalizeBuildDialog(validApks, activePane, fab) }

        if (wasHidden) {
            val pulseX = ObjectAnimator.ofFloat(fab, "scaleX", 1.0f, 1.15f, 1.0f)
            val pulseY = ObjectAnimator.ofFloat(fab, "scaleY", 1.0f, 1.15f, 1.0f)
            pulseX.duration = 800
            pulseY.duration = 800
            pulseX.start()
            pulseY.start()
        }
    }

    private fun showFinalizeBuildDialog(validApks: Set<String>, activePane: FileFragment?, fab: View) {
        val targetApk = validApks.iterator().next()
        val v = LayoutInflater.from(context).inflate(R.layout.dialog_finalize_build, null)
        v.findViewById<TextView>(R.id.tvApkPath).text = File(targetApk).name

        val dialog = AlertDialog.Builder(context, R.style.CustomAlertDialog)
            .setTitle(R.string.finalize_build)
            .setView(v)
            .setPositiveButton(R.string.build_and_sign) { _, _ ->
                performFinalizeBuild(targetApk, v.findViewById<CheckBox>(R.id.cbSign).isChecked, activePane, fab)
            }
            .setNegativeButton(R.string.clear_staging) { _, _ ->
                modifiedPaths.remove(targetApk)
                updateBuildFabVisibility(fab, activePane)
            }
            .create()
        dialog.show()
    }

    private fun performFinalizeBuild(apkPath: String, sign: Boolean, activePane: FileFragment?, fab: View, installAfter: Boolean = false) {
        if (sign) {
            var pkg = "unknown"
            try {
                val info = context.packageManager.getPackageArchiveInfo(apkPath, 0)
                if (info != null) pkg = info.packageName
            } catch (ignored: Exception) {
            }
            
            showSignApkDialog(apkPath, pkg, activePane)
            modifiedPaths.remove(apkPath)
            updateBuildFabVisibility(fab, activePane)
        } else {
            val progress = io.captain.tools.util.showLoadingDialog(context, R.string.processing)
            val input = File(apkPath)
            val output = File(input.parent, input.name.replace(".apk", "_aligned.apk"))

            val params = Bundle().apply {
                putString("inputPath", input.absolutePath)
                putString("outputPath", output.absolutePath)
            }

            WorkerManager.executeRemoteTask("ZIPALIGN", params, object : WorkerManager.TaskCallback() {
                override fun onSuccess(result: Bundle?) {
                    TaskScheduler.runOnMain {
                        if (context is androidx.appcompat.app.AppCompatActivity && context.isFinishing) return@runOnMain
                        progress.dismiss()
                        modifiedPaths.remove(apkPath)
                        updateBuildFabVisibility(fab, activePane)
                        Toast.makeText(context, R.string.build_success, Toast.LENGTH_SHORT).show()
                        activePane?.refresh()
                        if (installAfter) installApk(output)
                    }
                }

                override fun onFailure(error: String?) {
                    TaskScheduler.runOnMain {
                        if (context is androidx.appcompat.app.AppCompatActivity && context.isFinishing) return@runOnMain
                        progress.dismiss()
                        Toast.makeText(context, context.getString(R.string.error_prefix, error), Toast.LENGTH_SHORT).show()
                    }
                }
            })
        }
    }

    fun showSignApkDialog(apkPath: String, packageName: String, activePane: FileFragment?) {
        val v = LayoutInflater.from(context).inflate(R.layout.dialog_sign_apk, null)
        val dialog = AlertDialog.Builder(context, R.style.CustomAlertDialog).setView(v).create()

        v.findViewById<TextView>(R.id.tvPackageNameDisplay).text = packageName

        val spKey = v.findViewById<Spinner>(R.id.spinnerSigningKey)
        val availableKeys = SignerService.getAvailableKeys(context)
        val keyNames = mutableListOf<String>()
        keyNames.add(context.getString(R.string.auto_sign_default))
        for (f in availableKeys) {
            if (f.name != "default.bks") {
                keyNames.add(f.name)
            }
        }

        val keyAdapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, keyNames)
        spKey.adapter = keyAdapter

        val savedKey = SignerService.getPackageKey(context, packageName)
        var keyPos = -1
        if (savedKey != null) {
            if (savedKey == "Default") keyPos = 0
            else keyPos = keyNames.indexOf(savedKey)
        }
        if (keyPos != -1) spKey.setSelection(keyPos)
        else spKey.setSelection(0) // Default to Auto Sign

        val spScheme = v.findViewById<Spinner>(R.id.spinnerScheme)
        val schemes = arrayOf("V1 + V2 + V3", "V1 only", "V1 + V2")
        spScheme.adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, schemes)

        val savedScheme = SignerService.getPackageScheme(context, packageName)
        for (i in schemes.indices) {
            if (schemes[i] == savedScheme) {
                spScheme.setSelection(i)
                break
            }
        }

        val swRemember = v.findViewById<SwitchCompat>(R.id.switchRemember)
        swRemember.isChecked = true // Always suggest remembering for professional UX

        v.findViewById<View>(R.id.btnManageKeys).setOnClickListener {
            dialog.dismiss()
            context.startActivity(Intent(context, KeyManagementActivity::class.java))
        }

        v.findViewById<View>(R.id.btnCancelSign).setOnClickListener { dialog.dismiss() }
        v.findViewById<View>(R.id.btnOkSign).setOnClickListener {
            val selectedKey = spKey.selectedItem.toString()
            val selectedScheme = spScheme.selectedItem.toString()
            val customizeV1 = v.findViewById<SwitchCompat>(R.id.switchCustomizeV1).isChecked

            // Normalize back to "Default" for persistence
            val keyToSave = if (selectedKey.contains(context.getString(R.string.auto_sign_default)) || selectedKey.contains("Auto Sign")) "Default" else selectedKey

            if (swRemember.isChecked) {
                SignerService.savePackageOptions(context, packageName, keyToSave, selectedScheme)
            }

            dialog.dismiss()
            performSignApk(apkPath, keyToSave, selectedScheme, customizeV1, activePane)
        }

        dialog.show()
        dialog.window?.let { window ->
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window.setLayout((context.resources.displayMetrics.widthPixels * 0.90).toInt(), android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    fun performSilentSign(apkPath: String, activePane: FileFragment?) {
        var pkg = "unknown"
        try {
            val info = context.packageManager.getPackageArchiveInfo(apkPath, 0)
            if (info != null) pkg = info.packageName
        } catch (ignored: Exception) {}

        val savedKey = SignerService.getPackageKey(context, pkg) ?: "Default"
        val savedScheme = SignerService.getPackageScheme(context, pkg) ?: "V1 + V2 + V3"
        
        val v = LayoutInflater.from(context).inflate(R.layout.dialog_dual_progress, null)
        val progressDialog = AlertDialog.Builder(context).setCancelable(false).setView(v).create()
        progressDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        
        val tvTitle = v.findViewById<TextView>(R.id.tvTitle)
        val progressTotal = v.findViewById<com.google.android.material.progressindicator.LinearProgressIndicator>(R.id.progressTotal)

        tvTitle.text = context.getString(R.string.sign_apk)
        progressTotal.isIndeterminate = true
        progressDialog.show()

        val input = File(apkPath)
        // val tempOutput = File(input.parent, input.name + ".tmp_signed") // Not needed anymore as we sign in-place with temp support in SignerService

        val config = KeyConfig()
        if (savedKey == "Default") {
            config.isDefault = true
        } else {
            config.isDefault = false
            config.keyFile = File(Environment.getExternalStorageDirectory(), Config.DIR_KEYS + "/" + savedKey)
            val meta = SignerService.getKeyMetadata(context, savedKey)
            if (meta != null) {
                config.password = meta.password
                config.alias = meta.alias
                config.aliasPassword = meta.aliasPassword
            } else {
                config.password = "password"
                config.alias = if (savedKey.contains(".")) savedKey.substring(0, savedKey.lastIndexOf('.')) else savedKey
                config.aliasPassword = "password"
            }
        }

        config.v1Enabled = savedScheme.contains("V1")
        config.v2Enabled = savedScheme.contains("V2")
        config.v3Enabled = savedScheme.contains("V3")

        repository.signApk(input, input, config, object : ApkRepository.ApkOperationCallback {
            override fun onProgress(c: Long, t: Long, n: String) {
                TaskScheduler.runOnMain {
                    tvTitle.text = n
                    if (t > 0) {
                        progressTotal.isIndeterminate = false
                        progressTotal.setProgress((c * 100 / t).toInt(), true)
                    }
                }
            }
            override fun onSuccess(count: Int) {
                TaskScheduler.runOnMain {
                    progressDialog.dismiss()
                    modifiedPaths.remove(apkPath)
                    activePane?.refresh()
                    Toast.makeText(context, R.string.saved_successfully, Toast.LENGTH_SHORT).show()
                }
            }

            override fun onFailure(e: Exception) {
                TaskScheduler.runOnMain {
                    progressDialog.dismiss()
                    Toast.makeText(context, context.getString(R.string.signing_failed) + ": " + e.message, Toast.LENGTH_SHORT).show()
                }
            }
        })
    }

    private fun performSignApk(apkPath: String, keyName: String, scheme: String, customizeV1: Boolean, activePane: FileFragment?) {
        val v = LayoutInflater.from(context).inflate(R.layout.dialog_dual_progress, null)
        val progressDialog = AlertDialog.Builder(context).setView(v).setCancelable(false).create()
        progressDialog.window?.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        
        val tvTitle = v.findViewById<TextView>(R.id.tvTitle)
        val tvCurrent = v.findViewById<TextView>(R.id.tvCurrentFile)
        val progressTotal = v.findViewById<com.google.android.material.progressindicator.LinearProgressIndicator>(R.id.progressTotal)

        tvTitle.text = context.getString(R.string.sign_apk)
        progressTotal.isIndeterminate = true
        progressDialog.show()

        val input = File(apkPath)
        val config = KeyConfig().apply {
            if (keyName == "Default") {
                isDefault = true
            } else {
                isDefault = false
                keyFile = File(Environment.getExternalStorageDirectory(), Config.DIR_KEYS + "/" + keyName)

                SignerService.getKeyMetadata(context, keyName)?.let {
                    password = it.password
                    alias = it.alias
                    aliasPassword = it.aliasPassword
                }
            }

            v1Enabled = scheme.contains("V1")
            v2Enabled = scheme.contains("V2")
            v3Enabled = scheme.contains("V3")
            if (customizeV1) v1Name = "ANDROID"
        }

        repository.signApk(input, input, config, object : ApkRepository.ApkOperationCallback {
            override fun onProgress(c: Long, t: Long, n: String) {
                TaskScheduler.runOnMain {
                    tvTitle.text = n
                    if (t > 0) {
                        progressTotal.isIndeterminate = false
                        progressTotal.setProgress((c * 100 / t).toInt(), true)
                    }
                }
            }
            override fun onSuccess(cnt: Int) {
                TaskScheduler.runOnMain {
                    progressDialog.dismiss()
                    modifiedPaths.remove(apkPath)
                    activePane?.refresh()
                    Toast.makeText(context, R.string.saved_successfully, Toast.LENGTH_LONG).show()
                }
            }
            override fun onFailure(e: Exception) {
                TaskScheduler.runOnMain {
                    progressDialog.dismiss()
                    Toast.makeText(context, context.getString(R.string.signing_failed) + ": " + e.message, Toast.LENGTH_LONG).show()
                }
            }
        })
    }


    fun showUpdateDialog(originalPath: String, tempPath: String, activePane: FileFragment?) {
        showBatchUpdateDialog(mapOf(originalPath to tempPath), activePane)
    }

    fun showBatchUpdateDialog(buildMap: Map<String, String>, activePane: FileFragment?) {
        if (buildMap.isEmpty()) return
        
        val v = LayoutInflater.from(context).inflate(R.layout.dialog_update_with_sign, null)
        val dialog = AlertDialog.Builder(context, R.style.CustomAlertDialog).setView(v).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))

        val tvMsg = v.findViewById<TextView>(R.id.tvMessage)
        val btnOk = v.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnOk)
        val btnCancel = v.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnCancel)

        if (buildMap.size == 1) {
            val originalPath = buildMap.keys.first()
            tvMsg.text = "File \"${File(originalPath).name}\" has been modified. Do you want to update it?"
        } else {
            tvMsg.text = "You have ${buildMap.size} modified files. Do you want to update them in the APK?"
        }

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnOk.setOnClickListener {
            dialog.dismiss()
            // Pro-fix: No auto-sign here, it's handled at install time now.
            performFinalBatchUpdate(buildMap, false, activePane)
        }
        dialog.show()
        dialog.window?.setLayout((context.resources.displayMetrics.widthPixels * 0.90).toInt(), android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun performFinalBatchUpdate(buildMap: Map<String, String>, sign: Boolean, activePane: FileFragment?) {
        val v = LayoutInflater.from(context).inflate(R.layout.dialog_dual_progress, null)
        val progressDialog = AlertDialog.Builder(context).setView(v).setCancelable(false).create()
        progressDialog.window?.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        
        val tvTitle = v.findViewById<TextView>(R.id.tvTitle)
        val tvCurrent = v.findViewById<TextView>(R.id.tvCurrentFile)
        val progressCurrent = v.findViewById<com.google.android.material.progressindicator.LinearProgressIndicator>(R.id.progressCurrent)
        val progressTotal = v.findViewById<com.google.android.material.progressindicator.LinearProgressIndicator>(R.id.progressTotal)

        tvTitle.text = "Updating..."
        progressTotal.setProgress(0)
        progressCurrent.isIndeterminate = true
        
        progressDialog.show()

        // We assume all files in buildMap belong to the same APK for now (standard IDE behavior)
        // If not, we'd need to group them.
        val firstOriginal = buildMap.keys.first()
        val parts = firstOriginal.split("!", limit = 2)
        
        if (parts.size < 2) {
             // Handle standalone files (less likely for batch, but possible)
             TaskScheduler.submit(object : TaskScheduler.Task("Batch Save Files", TaskScheduler.Priority.CRITICAL) {
                override fun onExecute() {
                    for ((original, temp) in buildMap) {
                        File(temp).copyTo(File(original), overwrite = true)
                    }
                    TaskScheduler.runOnMain {
                        progressDialog.dismiss()
                        activePane?.refresh()
                        Toast.makeText(context, "Saved successfully!", Toast.LENGTH_SHORT).show()
                    }
                }
                override fun onError(e: Exception) {
                    TaskScheduler.runOnMain {
                        progressDialog.dismiss()
                        Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            })
            return
        }

        val apkFile = File(parts[0])
        val entryMap = mutableMapOf<String, File>()
        for ((original, temp) in buildMap) {
            val p = original.split("!", limit = 2)
            if (p.size == 2) entryMap[p[1]] = File(temp)
        }

        repository.updateZipEntries(apkFile, entryMap, object : ApkRepository.ApkOperationCallback {
            override fun onProgress(c: Long, t: Long, n: String) {
                TaskScheduler.runOnMain {
                    tvTitle.text = "Updating ($c/$t)"
                    tvCurrent.text = n
                    if (t > 0) {
                        progressTotal.isIndeterminate = false
                        progressTotal.setProgress((c * 100 / t).toInt(), true)
                    }
                }
            }
            override fun onSuccess(count: Int) {
                if (sign) {
                    TaskScheduler.runOnMain {
                        tvTitle.text = "Signing..."
                        tvCurrent.text = apkFile.name
                        progressCurrent.isIndeterminate = true
                        progressTotal.setProgress(100, true)
                    }
                    
                    // Unified: Use ApkRepository which uses SignerService
                    val pkg = "unknown" // We could fetch this but let's assume default for now
                    val savedKey = SignerService.getPackageKey(context, pkg) ?: "Default"
                    val savedScheme = SignerService.getPackageScheme(context, pkg) ?: "V1 + V2 + V3"

                    val config = KeyConfig().apply {
                        if (savedKey == "Default") {
                            isDefault = true
                        } else {
                            isDefault = false
                            keyFile = File(Environment.getExternalStorageDirectory(), Config.DIR_KEYS + "/" + savedKey)
                            SignerService.getKeyMetadata(context, savedKey)?.let {
                                password = it.password
                                alias = it.alias
                                aliasPassword = it.aliasPassword
                            }
                        }
                        v1Enabled = savedScheme.contains("V1")
                        v2Enabled = savedScheme.contains("V2")
                        v3Enabled = savedScheme.contains("V3")
                    }

                    repository.signApk(apkFile, apkFile, config, object : ApkRepository.ApkOperationCallback {
                        override fun onProgress(c: Long, t: Long, n: String) {
                            TaskScheduler.runOnMain {
                                tvTitle.text = "Finalizing: $n"
                                if (t > 0) {
                                    progressTotal.isIndeterminate = false
                                    progressTotal.setProgress((c * 100 / t).toInt(), true)
                                }
                            }
                        }
                        override fun onSuccess(cnt: Int) {
                            TaskScheduler.runOnMain {
                                progressDialog.dismiss()
                                activePane?.refresh()
                                Toast.makeText(context, "Update success (Signed)!", Toast.LENGTH_SHORT).show()
                            }
                        }
                        override fun onFailure(e: Exception) {
                            TaskScheduler.runOnMain {
                                progressDialog.dismiss()
                                Toast.makeText(context, "Signing Failed: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    })
                } else {
                    TaskScheduler.runOnMain {
                        progressDialog.dismiss()
                        activePane?.refresh()
                        Toast.makeText(context, "Update success!", Toast.LENGTH_SHORT).show()
                    }
                }
                // Clean up temporary DEX files from RAM/disk
                for (tempFile in entryMap.values) {
                    try { if (tempFile.exists()) tempFile.delete() } catch (ignored: Exception) {}
                }
            }

            override fun onFailure(e: Exception) {
                TaskScheduler.runOnMain {
                    progressDialog.dismiss()
                    Toast.makeText(context, "Failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
                // Clean up temporary DEX files from RAM/disk
                for (tempFile in entryMap.values) {
                    try { if (tempFile.exists()) tempFile.delete() } catch (ignored: Exception) {}
                }
            }
        })
    }

    fun startModificationWatch(tempPath: String, originalPath: String, activePane: FileFragment?) {
        watchingFiles[tempPath] = originalPath
        saveWatchingFiles()
    }

    fun checkPendingModifications(activePane: FileFragment?) {
        val toRemove = mutableListOf<String>()
        for ((tempPath, originalPath) in watchingFiles) {
            val tempFile = File(tempPath)
            if (tempFile.exists()) {
                showUpdateDialog(originalPath, tempPath, activePane)
                toRemove.add(tempPath)
            }
        }
        toRemove.forEach { watchingFiles.remove(it) }
        saveWatchingFiles()
    }

    fun installApk(file: File) {
        val lowerName = file.name.lowercase()
        if (lowerName.endsWith(".apks") || lowerName.endsWith(".xapk")) {
            installSplitApk(file)
        } else {
            checkInstallPermissionAndProceed(file)
        }
    }

    private fun installSplitApk(file: File) {
        val progress = io.captain.tools.util.showLoadingDialog(context, R.string.processing)
        TaskScheduler.submit(object : TaskScheduler.Task("Install Split APK", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    val tempDir = File(context.cacheDir, "split_apk_temp_" + System.currentTimeMillis())
                    if (!tempDir.exists()) tempDir.mkdirs()
                    
                    // 1. Extract all APKs from the container (APKS or XAPK are just ZIPs)
                    val zipFile = ZipFile(file)
                    zipFile.extractAll(tempDir.absolutePath)
                    
                    val apkFiles = tempDir.listFiles { _, name -> name.lowercase().endsWith(".apk") }
                    if (apkFiles.isNullOrEmpty()) {
                        throw Exception("No APK files found in the package")
                    }

                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        performSessionInstall(apkFiles.toList())
                    }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        })
    }

    private fun performSessionInstall(apkFiles: List<File>) {
        if (io.captain.tools.core.system.shizuku.ShizukuManager.isAvailable()) {
            performShizukuInstall(apkFiles)
        } else {
            performSessionInstallFallback(apkFiles)
        }
    }

    private fun performShizukuInstall(apkFiles: List<File>) {
        val progress = io.captain.tools.util.showLoadingDialog(context, R.string.processing)
        TaskScheduler.submit(object : TaskScheduler.Task("Shizuku Install", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    val service = io.captain.tools.core.system.shizuku.ShizukuManager.service
                    val result = if (apkFiles.size == 1) {
                        service?.installPackage(apkFiles[0].absolutePath, 0) ?: -1
                    } else {
                        service?.installSplitPackages(apkFiles.map { it.absolutePath }, 0) ?: -1
                    }

                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        if (result == 0) {
                            Toast.makeText(context, R.string.install_success, Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Shizuku install failed (code: $result), falling back...", Toast.LENGTH_SHORT).show()
                            if (apkFiles.size == 1) standardInstallApk(apkFiles[0])
                            else performSessionInstallFallback(apkFiles)
                        }
                    }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(context, "Shizuku install error: ${e.message}", Toast.LENGTH_SHORT).show()
                        if (apkFiles.size == 1) standardInstallApk(apkFiles[0])
                        else performSessionInstallFallback(apkFiles)
                    }
                }
            }
        })
    }

    private fun performSessionInstallFallback(apkFiles: List<File>) {
        if (!PermissionHelper.canInstallPackages(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            context.startActivity(intent)
            Toast.makeText(context, R.string.rationale_install_packages, Toast.LENGTH_LONG).show()
            return
        }

        try {
            val packageInstaller = context.packageManager.packageInstaller
            val params = android.content.pm.PackageInstaller.SessionParams(
                android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL
            )
            val sessionId = packageInstaller.createSession(params)
            val session = packageInstaller.openSession(sessionId)

            for (apkFile in apkFiles) {
                val out = session.openWrite(apkFile.name, 0, apkFile.length())
                val input = apkFile.inputStream()
                input.copyTo(out)
                session.fsync(out)
                input.close()
                out.close()
            }

            // Android 14+ Security: Intent must be explicit and PendingIntent must handle mutability correctly
            val intent = Intent(context, io.captain.tools.core.system.InstallReceiver::class.java).apply {
                action = "io.captain.tools.ACTION_INSTALL_COMMIT"
                setPackage(context.packageName) // Make it explicit
            }
            
            val pendingIntent = android.app.PendingIntent.getBroadcast(
                context, sessionId, intent, 
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    android.app.PendingIntent.FLAG_MUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
                } else {
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT
                }
            )
            
            session.commit(pendingIntent.intentSender)
            session.close()
        } catch (e: Exception) {
            io.captain.tools.util.ZLog.e("Session Install Failed: " + e.message, e)
            Toast.makeText(context, "Session Install Failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun checkInstallPermissionAndProceed(file: File) {
        if (settings.isApkInstallVerificationEnabled) {
            val progress = showLoadingDialog(context, R.string.verifying_pkg)
            
            TaskScheduler.submit(object : TaskScheduler.Task("Verify Install", TaskScheduler.Priority.HIGH) {
                override fun onExecute() {
                    val pm = context.packageManager
                    val pkgInfo = pm.getPackageArchiveInfo(file.absolutePath, 0)
                    
                    if (pkgInfo != null) {
                        val packageName = pkgInfo.packageName
                        if (isAppInstalled(packageName)) {
                            val apkFingerprint = SignatureVerifier.getApkSignatureFingerprint(file)
                            val installedFingerprint = SignatureVerifier.getInstalledAppSignatureFingerprint(context, packageName)

                            if (apkFingerprint != null && installedFingerprint != null && apkFingerprint != installedFingerprint) {
                                TaskScheduler.runOnMain {
                                    progress.dismiss()
                                    showSignatureMismatchDialog(file, packageName)
                                }
                                return
                            }
                        }
                    }
                    
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        proceedWithInstall(file)
                    }
                }
                
                override fun onError(e: Exception) {
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        proceedWithInstall(file)
                    }
                }
            })
        } else {
            proceedWithInstall(file)
        }
    }

    private fun isAppInstalled(packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun showSignatureMismatchDialog(file: File, packageName: String) {
        val v = LayoutInflater.from(context).inflate(R.layout.dialog_modern_alert, null)
        val dialog = AlertDialog.Builder(context, R.style.CustomAlertDialog).setView(v).create()

        v.findViewById<TextView>(R.id.tvAlertTitle).setText(R.string.warning)
        v.findViewById<TextView>(R.id.tvAlertMessage).setText(R.string.sig_inconsistent_msg)

        val btnOk = v.findViewById<MaterialButton>(R.id.btnPositive)
        btnOk.setText(R.string.ok)
        btnOk.setOnClickListener {
            dialog.dismiss()
            uninstallAndThenInstall(file, packageName)
        }

        val btnCancel = v.findViewById<MaterialButton>(R.id.btnNegative)
        btnCancel.setText(R.string.cancel)
        btnCancel.setOnClickListener { dialog.dismiss() }

        val btnDirect = v.findViewById<MaterialButton>(R.id.btnNeutral)
        btnDirect.visibility = View.VISIBLE
        btnDirect.setText(R.string.install_directly)
        btnDirect.setOnClickListener {
            dialog.dismiss()
            proceedWithInstall(file)
        }

        dialog.show()
        dialog.window?.let { window ->
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window.setLayout((context.resources.displayMetrics.widthPixels * 0.92).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun uninstallAndThenInstall(file: File, packageName: String) {
        val progress = showLoadingDialog(context, R.string.processing)

        TaskScheduler.submit(object : TaskScheduler.Task("Uninstall and Install", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    TaskScheduler.runOnMain {
                        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))
                        context.startActivity(intent)
                    }

                    TaskScheduler.runOnMain {
                        progress.dismiss()
                    }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        })
    }

    private fun proceedWithInstall(file: File) {
        if (io.captain.tools.core.system.shizuku.ShizukuManager.isAvailable()) {
            performShizukuInstall(listOf(file))
        } else {
            standardInstallApk(file)
        }
    }

    private fun standardInstallApk(file: File) {
        try {
            val intent = Intent(Intent.ACTION_VIEW)
            val data: Uri = FileProvider.getUriForFile(context, context.packageName + ".provider", file)
            intent.setDataAndType(data, "application/vnd.android.package-archive")
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, context.getString(R.string.installer_error, e.message), Toast.LENGTH_SHORT).show()
        }
    }

    fun restoreZapk(file: File, password: String?, pane: FileFragment?) {
        val destDir = File(context.cacheDir, "restore_${System.currentTimeMillis()}")
        if (!destDir.exists()) destDir.mkdirs()

        val dialog = io.captain.tools.util.showLoadingDialog(context, R.string.processing)
        dialog.show()

        TaskScheduler.submit(object : TaskScheduler.Task("Restore ZAPK", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    io.captain.tools.core.archive.ArchiveEngine.extract(file, destDir, password)
                    
                    val apkFile = destDir.listFiles()?.find { it.name == "base.apk" || it.name == "merged.apk" }
                    if (apkFile != null) {
                        TaskScheduler.runOnMain {
                            dialog.dismiss()
                            installApk(apkFile)
                        }
                    } else {
                        throw Exception("No valid APK found in backup")
                    }

                    // Restore finished
                } catch (e: Exception) {
                    TaskScheduler.runOnMain {
                        dialog.dismiss()
                        Toast.makeText(context, "Restore failed: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        })
    }
}
