package io.captain.tools.data.repository

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import com.android.apksig.ApkVerifier
import io.captain.tools.ZApp
import io.captain.tools.core.NativeEngine
import io.captain.tools.core.archive.ZipAligner
import io.captain.tools.core.dex.ExecutionLock
import io.captain.tools.core.editor.FastManifestInjector
import io.captain.tools.core.merger.manager.ApkMerger
import io.captain.tools.core.signature.SignerService
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.model.ApkInfoModel
import io.captain.tools.model.AppModel
import io.captain.tools.model.KeyConfig
import io.captain.tools.model.SplitItem
import io.captain.tools.util.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import net.lingala.zip4j.ZipFile
import java.io.*
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.*
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ApkRepository @Inject constructor(@ApplicationContext private val context: Context) {

    // Legacy constructor for non-DI cases
    constructor() : this(ZApp.getContext())

    interface ApkInfoCallback {
        fun onResult(info: ApkInfoModel)
        fun onError(e: Exception)
    }

    interface ApkOperationCallback {
        fun onProgress(current: Long, total: Long, name: String)
        fun onSuccess(count: Int)
        fun onFailure(e: Exception)
    }

    interface AppListCallback {
        fun onResult(userApps: List<AppModel>, systemApps: List<AppModel>)
        fun onError(e: Exception)
    }

    interface SplitItemsCallback {
        fun onResult(items: List<SplitItem>)
        fun onError(e: Exception)
    }

    // --- Core Methods with Flow Support ---

    fun getApkInfoFlow(path: String): Flow<ApkInfoModel> = flow {
        var realPath = path
        var temp: File? = null
        try {
            if (path.contains("!")) {
                temp = File.createTempFile("apk", ".apk", context.cacheDir)
                extractZipEntry(path, temp, null)
                realPath = temp.absolutePath
            }

            val nativeInfo = try { NativeEngine.nativeGetApkInfoCombined(realPath) } catch (e: Exception) { null }
            if (nativeInfo != null && !TextUtils.isEmpty(nativeInfo[0])) {
                val model = ApkInfoModel(
                    nativeInfo[3], nativeInfo[0], nativeInfo[2],
                    nativeInfo[1].toLong(), null, path, File(realPath).length()
                )
                model.signatureScheme = "جارِ المعالجة..."
                // Phase 1: Emit basic info INSTANTLY (< 20ms)
                emit(model)

                // Phase 2: Compute signature & alignment asynchronously
                model.signatureScheme = detectSignatureScheme(File(realPath))
                model.isZipAligned = ZipAligner.isAligned(File(realPath))
                emit(model)
            } else {
                var model: ApkInfoModel? = null
                try {
                    val pm = context.packageManager
                    val info = pm.getPackageArchiveInfo(realPath, 0)
                    val appInfo = info?.applicationInfo
                    if (appInfo != null) {
                        appInfo.sourceDir = realPath
                        val parsedModel = ApkInfoModel(
                            appInfo.loadLabel(pm).toString(),
                            info.packageName,
                            info.versionName ?: "0.0",
                            info.versionCode.toLong(),
                            appInfo.loadIcon(pm),
                            path,
                            File(realPath).length()
                        )
                        parsedModel.signatureScheme = "جارِ المعالجة..."
                        // Phase 1: Emit basic info INSTANTLY (< 20ms)
                        emit(parsedModel)

                        // Phase 2: Compute signature & alignment asynchronously
                        parsedModel.signatureScheme = detectSignatureScheme(File(realPath))
                        parsedModel.isZipAligned = ZipAligner.isAligned(File(realPath))
                        model = parsedModel
                    }
                } catch (e: Exception) {
                    model = null
                }

                if (model != null) {
                    emit(model)
                } else {
                    // Fallback Mode: For corrupted, merged, or partial APKs
                    val fileObj = File(realPath)
                    val fallbackName = File(path).name
                    val fallbackModel = ApkInfoModel(
                        fallbackName,
                        "unknown.package",
                        "1.0",
                        1L,
                        null,
                        path,
                        if (fileObj.exists()) fileObj.length() else 0L
                    )
                    fallbackModel.isFallback = true
                    fallbackModel.signatureScheme = "Raw Archive"
                    emit(fallbackModel)
                }
            }
        } finally {
            temp?.delete()
        }
    }.flowOn(Dispatchers.IO)

    // Bridge for Java & Callbacks
    fun getApkInfo(path: String, priority: TaskScheduler.Priority, callback: ApkInfoCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task("Get APK Info", priority, "APK_TASK") {
            override fun onExecute() {
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        getApkInfoFlow(path).collect { info ->
                            TaskScheduler.runOnMain { callback.onResult(info) }
                        }
                    } catch (e: Exception) {
                        TaskScheduler.runOnMain { callback.onError(e) }
                    }
                }
            }
        })
    }

    fun getApkInfo(path: String, callback: ApkInfoCallback) {
        getApkInfo(path, TaskScheduler.Priority.LOW, callback)
    }

    fun getApkInfo(c: Context, p: String, cb: ApkInfoCallback) = getApkInfo(p, TaskScheduler.Priority.LOW, cb)
    fun getApkInfo(c: Context, p: String, priority: TaskScheduler.Priority, cb: ApkInfoCallback) = getApkInfo(p, priority, cb)

    private fun detectSignatureScheme(f: File): String {
        return try {
            if (!f.exists() || f.length() <= 0) return "Unknown"
            val r = ApkVerifier.Builder(f).build().verify()
            val s = mutableListOf<String>()
            if (r.isVerifiedUsingV1Scheme) s.add("V1")
            if (r.isVerifiedUsingV2Scheme) s.add("V2")
            if (r.isVerifiedUsingV3Scheme) s.add("V3")
            if (r.isVerifiedUsingV4Scheme) s.add("V4")
            if (s.isEmpty()) "Unsigned" else TextUtils.join("+", s)
        } catch (e: Throwable) {
            "Unknown"
        }
    }

    fun updateZipEntry(zip: File, name: String, src: File, cb: ApkOperationCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task("Update Zip", TaskScheduler.Priority.CRITICAL) {
            override fun onExecute() {
                if (name.contains("androidmanifest.xml", ignoreCase = true)) {
                    if (FastManifestInjector.inject(zip, src.readBytes())) {
                        TaskScheduler.runOnMain { cb.onSuccess(1) }
                        markModified(zip)
                        return
                    }
                } else if (NativeEngine.nativeSurgicalUpdate(zip.absolutePath, name, src.absolutePath)) {
                    TaskScheduler.runOnMain { cb.onSuccess(1) }
                    markModified(zip)
                    return
                }
                if (ExecutionLock.tryLock(ExecutionLock.State.PROCESSING, 5000)) {
                    try {
                        if (zip.updateZipEntries(mapOf(name to src), null)) {
                            TaskScheduler.runOnMain { cb.onSuccess(1) }
                            markModified(zip)
                        }
                    } finally {
                        ExecutionLock.unlock()
                    }
                }
            }
            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { cb.onFailure(e) }
            }
        })
    }

    fun updateZipEntries(z: File, m: Map<String, File>, cb: ApkOperationCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task("Batch Update Zip", TaskScheduler.Priority.CRITICAL) {
            override fun onExecute() {
                if (ExecutionLock.tryLock(ExecutionLock.State.PROCESSING, 10000)) {
                    try {
                        var count = 0
                        val total = m.size
                        for ((name, src) in m) {
                            val current = ++count
                            TaskScheduler.runOnMain { cb.onProgress(current.toLong(), total.toLong(), name) }

                            val success = if (name.contains("androidmanifest.xml", ignoreCase = true)) {
                                FastManifestInjector.inject(z, src.readBytes())
                            } else {
                                NativeEngine.nativeSurgicalUpdate(z.absolutePath, name, src.absolutePath)
                            }

                            if (!success) {
                                z.updateZipEntries(Collections.singletonMap(name, src), null)
                            }
                        }
                        markModified(z)
                        TaskScheduler.runOnMain { cb.onSuccess(total) }
                    } finally {
                        ExecutionLock.unlock()
                    }
                } else {
                    throw IOException("Could not acquire processing lock")
                }
            }
            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { cb.onFailure(e) }
            }
        })
    }

    @JvmOverloads
    @Throws(Exception::class)
    fun updateZipEntrySync(zip: File, name: String, src: File, pwd: String? = null): Boolean {
        if (ExecutionLock.tryLock(ExecutionLock.State.PROCESSING, 5000)) {
            try {
                if (name.contains("androidmanifest.xml", ignoreCase = true)) {
                    if (FastManifestInjector.inject(zip, src.readBytes())) {
                        markModified(zip)
                        return true
                    }
                } else if (NativeEngine.nativeSurgicalUpdate(zip.absolutePath, name, src.absolutePath)) {
                    markModified(zip)
                    return true
                }
                if (zip.updateZipEntries(mapOf(name to src), pwd)) {
                    markModified(zip)
                    return true
                }
            } finally {
                ExecutionLock.unlock()
            }
        }
        return false
    }

    fun signApk(inApk: File, outApk: File, cfg: KeyConfig, cb: ApkOperationCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task("Sign", TaskScheduler.Priority.CRITICAL) {
            override fun onExecute() {
                if (ExecutionLock.tryLock(ExecutionLock.State.PROCESSING, 10000)) {
                    try {
                        SignerService.signApk(inApk, outApk, cfg, context) { current, total, stage ->
                            TaskScheduler.runOnMain { cb.onProgress(current, total, stage) }
                        }
                        TaskScheduler.runOnMain { cb.onSuccess(1) }
                    } finally {
                        ExecutionLock.unlock()
                    }
                } else {
                    throw IOException("Could not acquire processing lock for signing")
                }
            }
            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { cb.onFailure(e) }
            }
        })
    }

    fun signApkProfessional(c: Context, inApk: File, outApk: File, cfg: KeyConfig, cb: ApkOperationCallback) = signApk(inApk, outApk, cfg, cb)

    fun zipalign(inApk: File, outApk: File, cb: ApkOperationCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task("Align", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                ZipAligner.align(inApk, outApk)
                TaskScheduler.runOnMain { cb.onSuccess(1) }
            }
            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { cb.onFailure(e) }
            }
        })
    }

    fun loadInstalledApps(cb: AppListCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task("Load Apps", TaskScheduler.Priority.LOW, "APK_TASK") {
            override fun onExecute() {
                val pm = context.packageManager
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val rPkgs = HashSet<String>()
                val running = am.runningAppProcesses
                running?.forEach { p -> p.pkgList?.let { Collections.addAll(rPkgs, *it) } }
                
                val apps = pm.getInstalledApplications(0)
                val uApps = mutableListOf<AppModel>()
                val sApps = mutableListOf<AppModel>()
                
                for (info in apps) {
                    try {
                        val pInfo = pm.getPackageInfo(info.packageName, 0)
                        val m = AppModel(
                            info.loadLabel(pm).toString(),
                            info,
                            File(info.sourceDir).length().formatSize(),
                            pInfo.versionName ?: "0.0"
                        )
                        m.isSplit = !info.splitSourceDirs.isNullOrEmpty()
                        m.isRunning = rPkgs.contains(info.packageName)
                        if ((info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0) sApps.add(m) else uApps.add(m)
                    } catch (ignored: Exception) {}
                }
                uApps.sortBy { it.label.lowercase() }
                sApps.sortBy { it.label.lowercase() }
                TaskScheduler.runOnMain { cb.onResult(uApps, sApps) }
            }
            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { cb.onError(e) }
            }
        })
    }

    fun loadInstalledApps(c: Context, cb: AppListCallback) = loadInstalledApps(cb)

    fun loadSplitItems(f: File, cb: SplitItemsCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task("Splits", TaskScheduler.Priority.LOW) {
            override fun onExecute() {
                val items = mutableListOf<SplitItem>()
                ZipFile(f).use { zip ->
                    zip.fileHeaders.forEach { h ->
                        if (h.fileName.endsWith(".apk")) {
                            items.add(SplitItem(h.fileName, h.uncompressedSize, "Split", false))
                        }
                    }
                }
                TaskScheduler.runOnMain { cb.onResult(items) }
            }
            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { cb.onError(e) }
            }
        })
    }

    fun installSelectedSplits(c: Context, f: File, i: List<SplitItem>, cb: ApkOperationCallback) {
        TaskScheduler.runOnMain { cb.onSuccess(i.size) }
    }

    fun convertToUniversalApk(f: File, i: List<SplitItem>, d: File, cb: ApkOperationCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task("Merge", TaskScheduler.Priority.CRITICAL) {
            override fun onExecute() {
                val merger = ApkMerger(ZApp.getMainActivity(), 5, true, true, true)
                if (merger.process(null, Uri.fromFile(f), null, true, false, emptyList(), null) { }) {
                    TaskScheduler.runOnMain { cb.onSuccess(1) }
                } else {
                    throw Exception("Merge fail")
                }
            }
            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { cb.onFailure(e) }
            }
        })
    }

    fun extractApps(apps: List<AppModel>, dir: File, cb: ApkOperationCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task("Extract", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                for (a in apps) {
                    TaskScheduler.runOnMain { cb.onProgress(0, 0, a.label) }
                    val n = a.label.replace("[\\\\/:*?\"<>|]".toRegex(), "_") + "_" + a.packageName
                    if (a.isSplit) {
                        packageAsApks(a.info.sourceDir, a.info.splitSourceDirs, File(dir, "$n.apks"))
                    } else {
                        val dst = File(dir, "$n.apk")
                        if (!NativeEngine.nativeFastCopy(a.info.sourceDir, dst.absolutePath)) {
                            File(a.info.sourceDir).copyTo(dst, overwrite = true)
                        }
                    }
                }
                TaskScheduler.runOnMain { cb.onSuccess(apps.size) }
            }

            private fun packageAsApks(b: String, s: Array<String>?, d: File) {
                ZipOutputStream(BufferedOutputStream(FileOutputStream(d), 128 * 1024)).use { zos ->
                    zos.setLevel(Deflater.BEST_SPEED)
                    addToZip(zos, File(b), "base.apk")
                    s?.forEach { addToZip(zos, File(it), File(it).name) }
                }
            }

            private fun addToZip(z: ZipOutputStream, f: File, n: String) {
                FileInputStream(f).channel.use { input ->
                    z.putNextEntry(ZipEntry(n))
                    val buf = ByteBuffer.allocateDirect(128 * 1024)
                    while (input.read(buf) != -1) {
                        buf.flip()
                        val b = ByteArray(buf.remaining())
                        buf.get(b)
                        z.write(b)
                        buf.clear()
                    }
                    z.closeEntry()
                }
            }

            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { cb.onFailure(e) }
            }
        })
    }

    private fun markModified(f: File) {
        if (f.name.endsWith(".apk") && ZApp.getMainActivity() != null) {
            ZApp.getMainActivity()?.getApkOpManager()?.markAsModified(f.absolutePath)
        }
    }
}
