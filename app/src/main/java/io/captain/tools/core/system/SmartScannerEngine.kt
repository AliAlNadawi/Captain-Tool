package io.captain.tools.core.system

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import io.captain.tools.core.NativeEngine
import android.util.Log
import io.captain.tools.R
import kotlinx.coroutines.*
import java.io.File

class SmartScannerEngine(private val context: Context) {

    data class DocCategory(
        val id: String,
        val titleRes: Int,
        val iconRes: Int,
        val extensions: Set<String>,
        val files: MutableList<File> = mutableListOf()
    )

    private val categories = mutableListOf(
        DocCategory("pdf", R.string.tab_pdf, R.drawable.ic_doc_pdf, setOf("pdf")),
        DocCategory("text", R.string.tab_text, R.drawable.ic_text_file, setOf("txt", "log")),
        DocCategory("python", R.string.tab_python, R.drawable.ic_doc_code, setOf("py")),
        DocCategory("java", R.string.tab_java, R.drawable.ic_doc_code, setOf("java")),
        DocCategory("web", R.string.tab_web, R.drawable.ic_doc_code, setOf("html", "css", "js")),
        DocCategory("scripts", R.string.tab_scripts, R.drawable.ic_doc_code, setOf("sh", "bat", "php", "sql")),
        DocCategory("word", R.string.tab_word, R.drawable.ic_doc_word, setOf("doc", "docx", "odt")),
        DocCategory("kotlin", R.string.tab_kotlin, R.drawable.ic_doc_code, setOf("kt")),
        DocCategory("cpp", R.string.tab_cpp, R.drawable.ic_doc_code, setOf("cpp", "h", "hpp", "c")),
        DocCategory("others", R.string.tab_others, R.drawable.ic_file, emptySet())
    )

    private val extensionToCategoryMap = mutableMapOf<String, DocCategory>()

    init {
        categories.forEach { cat ->
            cat.extensions.forEach { ext ->
                extensionToCategoryMap[ext.lowercase()] = cat
            }
        }
    }

    fun getInitialCategories(): List<DocCategory> {
        categories.forEach { it.files.clear() }
        return categories.toList()
    }

    suspend fun scanDocumentsProgressive(onUpdate: () -> Unit): List<DocCategory> = coroutineScope {
        val foundPaths = mutableSetOf<String>()

        // 1. MediaStore Scan (Fast DB)
        val mediaStoreJob = launch(Dispatchers.IO) {
            scanWithMediaStore(foundPaths)
            withContext(Dispatchers.Main) { onUpdate() }
        }

        // 2. Native C++ Priority Folders
        val nativePriorityJob = launch(Dispatchers.IO) {
            scanPriorityFolders(foundPaths)
            withContext(Dispatchers.Main) { onUpdate() }
        }

        mediaStoreJob.join()
        nativePriorityJob.join()

        // 3. Full Deep Scan (Slower, in background)
        val nativeFullJob = launch(Dispatchers.IO) {
            scanWithNativeSearchFull(foundPaths, onUpdate)
        }

        categories.filter { it.files.isNotEmpty() }
    }

    private fun scanWithMediaStore(foundPaths: MutableSet<String>) {
        val projection = arrayOf(MediaStore.Files.FileColumns.DATA)
        val selection = "${MediaStore.Files.FileColumns.SIZE} > 0"
        try {
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                projection, selection, null, null
            )?.use { cursor ->
                val dataIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA)
                while (cursor.moveToNext()) {
                    val path = cursor.getString(dataIndex) ?: continue
                    val ext = path.substringAfterLast('.').lowercase()
                    extensionToCategoryMap[ext]?.let { addFileIfNew(path, it, foundPaths) }
                }
            }
        } catch (e: Exception) { io.captain.tools.util.ZLog.e("SmartScanner: MediaStore failed", e) }
    }

    private fun scanPriorityFolders(foundPaths: MutableSet<String>) {
        val root = Environment.getExternalStorageDirectory().absolutePath
        val allDocExtensions = extensionToCategoryMap.keys
        val multiQuery = allDocExtensions.joinToString("|") { "*.$it" }
        val priorityFolders = listOf("Download", "Documents", "Telegram", "WhatsApp/Media")

        priorityFolders.forEach { folder ->
            val folderPath = File(root, folder).absolutePath
            if (File(folderPath).exists()) {
                NativeEngine.nativeStartSearch(folderPath, multiQuery, true, false, 0, 0, "", false, false, object : NativeEngine.SearchCallback {
                    override fun onMatchFound(path: String, size: Long, lastModified: Long, isDir: Boolean) {
                        if (!isDir) {
                            val ext = path.substringAfterLast('.').lowercase()
                            extensionToCategoryMap[ext]?.let { addFileIfNew(path, it, foundPaths) }
                        }
                    }
                    override fun onProgress(p: String, c: Int) {}
                    override fun onFinished() {}
                })
            }
        }
    }

    private suspend fun scanWithNativeSearchFull(foundPaths: MutableSet<String>, onUpdate: () -> Unit) {
        val root = Environment.getExternalStorageDirectory().absolutePath
        val allDocExtensions = extensionToCategoryMap.keys
        val multiQuery = allDocExtensions.joinToString("|") { "*.$it" }
        
        var lastNotifyTime = System.currentTimeMillis()

        NativeEngine.nativeStartSearch(root, multiQuery, true, false, 0, 0, "", false, false, object : NativeEngine.SearchCallback {
            override fun onMatchFound(path: String, size: Long, lastModified: Long, isDir: Boolean) {
                if (!isDir) {
                    val ext = path.substringAfterLast('.').lowercase()
                    val cat = extensionToCategoryMap[ext] ?: if (isOtherDocType(ext)) categories.find { it.id == "others" } else null
                    cat?.let { 
                        if (addFileIfNew(path, it, foundPaths)) {
                            val now = System.currentTimeMillis()
                            if (now - lastNotifyTime > 500) {
                                GlobalScope.launch(Dispatchers.Main) { onUpdate() }
                                lastNotifyTime = now
                            }
                        }
                    }
                }
            }
            override fun onProgress(p: String, c: Int) {}
            override fun onFinished() { GlobalScope.launch(Dispatchers.Main) { onUpdate() } }
        })
    }

    private fun addFileIfNew(path: String, category: DocCategory, foundPaths: MutableSet<String>): Boolean {
        synchronized(foundPaths) {
            if (foundPaths.add(path)) {
                val file = File(path)
                if (file.exists()) {
                    category.files.add(file)
                    return true
                }
            }
        }
        return false
    }

    suspend fun scanLargeFilesProgressive(onUpdate: (File) -> Unit) = withContext(Dispatchers.IO) {
        val root = Environment.getExternalStorageDirectory().absolutePath
        val minSize = 50L * 1024 * 1024 

        NativeEngine.nativeStartSearch(root, "*", true, true, minSize, 0, "", false, false, object : NativeEngine.SearchCallback {
            override fun onMatchFound(path: String, size: Long, lastModified: Long, isDir: Boolean) {
                if (!isDir) {
                    GlobalScope.launch(Dispatchers.Main) { onUpdate(File(path)) }
                }
            }
            override fun onProgress(p: String, c: Int) {}
            override fun onFinished() {}
        })
    }

    private fun isOtherDocType(ext: String): Boolean {
        return setOf("xml", "json", "md", "csv", "rtf", "properties", "conf", "yaml", "yml", "ini", "log", "bak").contains(ext)
    }
}
