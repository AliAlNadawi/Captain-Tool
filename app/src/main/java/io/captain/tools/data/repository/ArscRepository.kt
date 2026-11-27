package io.captain.tools.data.repository

import android.content.Context
import android.net.Uri
import com.reandroid.arsc.chunk.TableBlock
import com.reandroid.arsc.io.BlockReader
import com.reandroid.arsc.value.ResConfig
import io.captain.tools.ZApp
import io.captain.tools.core.editor.ARSCContext
import io.captain.tools.core.editor.ArscNativeBridge
import io.captain.tools.model.ArscConfig
import io.captain.tools.model.ArscEntry
import io.captain.tools.model.ArscPackage
import io.captain.tools.model.ArscType
import io.captain.tools.util.ZLog
import dagger.hilt.android.qualifiers.ApplicationContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.FileHeader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.*
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ArscRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val apkRepository: ApkRepository
) {

    private var currentTable: TableBlock? = null
    private var nativeBridge: ArscNativeBridge? = null

    // ─── Legacy constructor للـ non-DI cases (يستخدم فقط من ArscEditorActivity القديم) ───
    constructor() : this(ZApp.getContext(), ApkRepository())

    // ─────────────────────────────────────────────
    //  Native Bridge
    // ─────────────────────────────────────────────

    fun openNative(path: String) {
        nativeBridge?.release()
        nativeBridge = null

        try {
            if (path.startsWith("content://")) {
                nativeBridge = ArscNativeBridge.openUri(context, Uri.parse(path))
                ZLog.d("ArscRepo: Opened native via content URI")
                return
            }

            if (path.contains("!")) {
                // استخراج مؤقت ثم فتح native — يعمل الآن بدلاً من التعطيل
                val parts = path.split("!", limit = 2)
                val tempFile = extractEntryToCache(File(parts[0]), parts[1])
                if (tempFile != null) {
                    nativeBridge = ArscNativeBridge.open(tempFile.absolutePath)
                    ZLog.d("ArscRepo: Opened native via extracted temp: ${tempFile.name}")
                } else {
                    ZLog.d("ArscRepo: Extraction failed, falling back to Java engine")
                }
                return
            }

            nativeBridge = ArscNativeBridge.open(path)
            ZLog.d("ArscRepo: Opened native for direct path")
        } catch (e: Exception) {
            ZLog.e("ArscRepo: Native open failed, using Java engine", e)
            nativeBridge = null
        }
    }

    fun openNative(ctx: Context, path: String) = openNative(path)

    fun closeNative() {
        nativeBridge?.release()
        nativeBridge = null
        currentTable = null
    }

    // ─────────────────────────────────────────────
    //  قراءة الملفات (مستخرجة من ArscEditorActivity)
    // ─────────────────────────────────────────────

    fun readFileBytes(path: String): ByteArray {
        if (path.contains("!")) {
            val parts = path.split("!", limit = 2)
            return readZipEntry(File(parts[0]), parts[1])
        }
        return FileInputStream(File(path)).use { fis ->
            val buf = ByteArrayOutputStream()
            val tmp = ByteArray(65536)
            var n: Int
            while (fis.read(tmp).also { n = it } != -1) buf.write(tmp, 0, n)
            buf.toByteArray()
        }
    }

    private fun readZipEntry(archiveFile: File, entryName: String): ByteArray {
        ZipFile(archiveFile).use { zip ->
            val header: FileHeader = zip.getFileHeader(entryName)
                ?: throw Exception("Entry not found: $entryName")
            zip.getInputStream(header).use { input ->
                val buf = ByteArrayOutputStream()
                val tmp = ByteArray(65536)
                var n: Int
                while (input.read(tmp).also { n = it } != -1) buf.write(tmp, 0, n)
                return buf.toByteArray()
            }
        }
    }

    private fun extractEntryToCache(archiveFile: File, entryName: String): File? {
        return try {
            val entryFileName = File(entryName).name
            val temp = File.createTempFile("arsc_native_", "_$entryFileName", context.cacheDir)
            val data = readZipEntry(archiveFile, entryName)
            FileOutputStream(temp).use { it.write(data) }
            temp.deleteOnExit()
            temp
        } catch (e: Exception) {
            ZLog.e("ArscRepo: Failed to extract entry to cache", e)
            null
        }
    }

    // ─────────────────────────────────────────────
    //  Parse ARSC
    // ─────────────────────────────────────────────

    fun parseArscBinary(data: ByteArray): List<ArscPackage> {
        val table = TableBlock()
        table.readBytes(BlockReader(data))
        currentTable = table

        val uiPackages = mutableListOf<ArscPackage>()
        val pkgs = table.packages
        while (pkgs.hasNext()) {
            val pb = pkgs.next()
            val uiPkg = ArscPackage(pb.id, pb.name)
            for (tp in pb.listSpecTypePairs()) {
                val typeIdInt = tp.typeId.toInt() and 0xFF
                val uiType = ArscType(tp.typeName, typeIdInt, uiPkg)
                uiPkg.types[String.format(Locale.US, "%d", typeIdInt)] = uiType
                val resources = tp.resources
                while (resources.hasNext()) {
                    val re = resources.next()
                    for (e in re) {
                        if (e == null || e.isNull) continue
                        var cfg = e.resConfig.qualifiers
                        if (cfg.isNullOrEmpty()) cfg = "default"

                        val uiCfg = uiType.configs.find { it.name == cfg }
                            ?: ArscConfig(cfg, uiType).also { uiType.configs.add(it) }

                        val uiE = ArscEntry(e.name, e.id, uiCfg).apply {
                            value = e.valueAsString
                            if (e.resValue != null) {
                                rawDataType = e.resValue.type.toInt() and 0xFF
                                rawDataValue = e.resValue.data
                            } else if (e.isComplex) {
                                rawDataType = 0x01
                            }
                        }
                        uiCfg.entries.add(uiE)
                    }
                }
            }
            uiPackages.add(uiPkg)
        }
        return uiPackages
    }

    fun parseStringPool(data: ByteArray): List<String> {
        return try {
            val table = currentTable ?: TableBlock().apply { readBytes(BlockReader(data)) }
            currentTable = table
            List(table.tableStringPool.size()) { i -> table.tableStringPool.get(i).get() }
        } catch (e: Exception) {
            ZLog.e("ArscRepo: parseStringPool failed", e)
            emptyList()
        }
    }

    // ─────────────────────────────────────────────
    //  إعادة بناء ARSC (محسّنة — تعيد استخدام currentTable)
    // ─────────────────────────────────────────────

    fun rebuildArsc(
        originalData: ByteArray,
        modStrings: Map<Int, String>,
        pkgs: List<ArscPackage>
    ): ByteArray {
        // نفضّل إعادة استخدام currentTable إذا كانت مبنية من نفس البيانات
        val table = currentTable ?: run {
            val t = TableBlock()
            t.readBytes(BlockReader(originalData))
            t
        }

        val pool = table.tableStringPool

        // طبّق النصوص المعدّلة على String Pool
        for ((key, value) in modStrings) {
            if (key >= 0 && key < pool.size()) {
                pool.get(key).set(value)
            }
        }

        // طبّق التعديلات الأخرى (rawDataType / rawDataValue) على الـ entries
        for (up in pkgs) {
            val pb = table.getPackageBlockById(up.id) ?: continue
            pb.name = up.name
            for (ut in up.types.values) {
                for (uc in ut.configs) {
                    val rc = ResConfig.parse(if (uc.name == "default") "" else uc.name)
                    for (ue in uc.entries) {
                        val re = pb.getResource(ue.resourceId()) ?: continue
                        val e = re.get(rc) ?: continue
                        if (!e.isNull && e.resValue != null && e.resValue.type.toInt() != 0x03) {
                            e.resValue.setType(ue.rawDataType.toByte())
                            e.resValue.data = ue.rawDataValue
                        }
                    }
                }
            }
        }

        table.refresh()
        val os = ByteArrayOutputStream()
        table.writeBytes(os)
        return os.toByteArray()
    }

    /**
     * يكتب البيانات المُعاد بناؤها إلى مسار الهدف المناسب.
     * يُعيد المسار الفعلي للملف المكتوب.
     */
    fun writeRebuiltArsc(data: ByteArray, filePath: String, originalPath: String?): String {
        val targetFile = if (originalPath != null && originalPath.contains("!")) {
            File.createTempFile("arsc_edit_", ".arsc", context.cacheDir)
        } else {
            File(filePath)
        }
        FileOutputStream(targetFile).use { fos ->
            fos.write(data)
            fos.flush()
            fos.fd.sync()
        }
        return targetFile.absolutePath
    }

    // ─────────────────────────────────────────────
    //  إضافة / حذف موارد
    // ─────────────────────────────────────────────

    fun addResource(uiPkg: ArscPackage, typeName: String, resName: String, value: String): Boolean {
        val table = currentTable ?: return false
        val packageBlock = table.getPackageBlockById(uiPkg.id) ?: return false

        var typeId: Byte = 0
        for (ts in packageBlock.typeStringPool) {
            if (ts.get() == typeName) { typeId = ts.id.toByte(); break }
        }
        if (typeId.toInt() == 0) throw Exception("Type not found: $typeName")

        val pair = packageBlock.getSpecTypePair(typeId.toInt() and 0xFF)
        val entryId = if (pair != null) pair.highestEntryId + 1 else 0

        val entry = packageBlock.getOrCreateEntry(typeId, entryId.toShort(), ResConfig.getDefault())
        entry.setName(resName, true)
        entry.setValueAsString(value)
        table.refreshFull()
        return true
    }

    fun deleteResource(uiEntry: ArscEntry): Boolean {
        val table = currentTable ?: return false
        val pb = table.getPackageBlockById(uiEntry.parent.parent.parent.id) ?: return false
        val re = pb.getResource(uiEntry.resourceId())
        if (re != null) {
            for (e in re) e?.setNull(true)
            table.refreshFull()
            return true
        }
        return false
    }

    // ─────────────────────────────────────────────
    //  Package Info
    // ─────────────────────────────────────────────

    fun generatePackageInfoXml(uiPkg: ArscPackage): String? {
        val table = currentTable ?: return null
        val pkg = table.getPackageBlockById(uiPkg.id) ?: return null
        val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        sb.append("<package id=\"0x").append(Integer.toHexString(pkg.id))
            .append("\" name=\"").append(pkg.name).append("\">\n")
        pkg.libraryBlock?.forEach { lib ->
            sb.append("    <library id=\"0x").append(Integer.toHexString(lib.id))
                .append("\" name=\"").append(lib.name).append("\" />\n")
        }
        sb.append("</package>")
        return sb.toString()
    }

    // ─────────────────────────────────────────────
    //  ARSCContext
    // ─────────────────────────────────────────────

    fun buildContext(data: ByteArray): ARSCContext {
        val ctx = ARSCContext()
        try {
            val t = TableBlock()
            t.readBytes(BlockReader(data))
            val pkgs = t.packages
            while (pkgs.hasNext()) {
                val p = pkgs.next()
                val resources = p.resources
                while (resources.hasNext()) {
                    val r = resources.next()
                    ctx.addResource(r.resourceId, r.type, r.name)
                }
            }
        } catch (e: Exception) {
            ZLog.e("ArscRepo: Context Error", e)
        }
        return ctx
    }

    // ─────────────────────────────────────────────
    //  تحديث ZIP Entry (للـ APK surgical update)
    // ─────────────────────────────────────────────

    fun updateArscInApkSync(apk: File, name: String, src: File, pwd: String?): Boolean {
        return apkRepository.updateZipEntrySync(apk, name, src, pwd)
    }
}
