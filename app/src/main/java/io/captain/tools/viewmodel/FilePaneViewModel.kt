package io.captain.tools.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Parcelable
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.captain.tools.core.archive.ArchiveEngine
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.model.FileModel

import io.captain.tools.data.local.db.AppDatabase
import io.captain.tools.data.local.db.FolderCacheDao
import io.captain.tools.util.*
import io.captain.tools.core.archive.ArchiveCacheManager
import io.captain.tools.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.lifecycle.SavedStateHandle
import java.util.*
import javax.inject.Inject

@HiltViewModel
class FilePaneViewModel @Inject constructor(
    application: Application,
    private val folderCacheDao: FolderCacheDao,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {
    private val _fileList = MutableLiveData<List<FileModel>>()
    val fileList: LiveData<List<FileModel>> = _fileList

    // New reactive counts for toolbar accuracy
    data class FileStats(val folders: Int, val files: Int)
    private val _fileStats = MutableLiveData<FileStats>(FileStats(0, 0))
    val fileStats: LiveData<FileStats> = _fileStats

    private val _folderCount = MutableLiveData<Int>(0)
    val folderCount: LiveData<Int> = _folderCount

    private val _fileCount = MutableLiveData<Int>(0)
    val fileCount: LiveData<Int> = _fileCount

    private val _currentPathLabel = MutableLiveData<String?>()
    val currentPathLabel: LiveData<String> = _currentPathLabel as LiveData<String>

    private val _isLoading = MutableLiveData<Boolean?>()
    val isLoading: LiveData<Boolean> = _isLoading as LiveData<Boolean>

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    private val _requestSaf = MutableLiveData<Uri?>()
    val requestSaf: LiveData<Uri?> = _requestSaf

    private val _recoverableAuthIntent = MutableLiveData<Intent?>()
    val recoverableAuthIntent: LiveData<Intent?> = _recoverableAuthIntent

    private val _passwordRequired = MutableLiveData<Boolean?>()
    val passwordRequired: LiveData<Boolean> = _passwordRequired as LiveData<Boolean>

    var currentDir: File? = null
    var zipPath: String? = null
    var zipPassword: String? = null
    var isInitialLoadDone = false

    fun hasLoaded(): Boolean = isInitialLoadDone

    var lastNavigatedFromPath: String? = null
        private set
    private val scrollStateMap: MutableMap<String, Parcelable> = HashMap()

    internal var fullFileList: List<FileModel> = ArrayList()
    private var loadedCount = 0
    private val CHUNK_SIZE = 500
    private var isLoadingMore = false

    private var currentFilterQuery = ""

    private class ZipCache(val path: String, val headers: List<ArchiveEntryModel>, val lastModified: Long)
    private class ZipTree(val path: String, val lastModified: Long, val tree: Map<String, List<FileModel>>)

    data class ArchiveEntryModel(val fileName: String, val isDirectory: Boolean, val uncompressedSize: Long, val compressedSize: Long)

    private var zipCache: ZipCache? = null
    private var zipTreeCache: ZipTree? = null

    /**
     * PRO-FIX: Invalidate in-memory and disk persistent cache to force reload after internal modifications.
     */
    fun invalidateZipCache(archivePath: String) {
        ZLog.d("CACHE: Invalidating in-memory & persistent ZIP cache for $archivePath")
        if (zipCache?.path == archivePath) {
            zipCache = null
            zipTreeCache = null
        }
        ArchiveCacheManager.removeEntry(getApplication(), archivePath)
    }



    fun saveScrollState(path: String?, state: Parcelable?) {
        if (path != null && state != null) {
            scrollStateMap[path] = state
            ZLog.d("SCROLL_STATE: Saved for $path")
        }
    }

    fun getScrollState(path: String?): Parcelable? {
        val state = if (path != null) scrollStateMap[path] else null
        if (state != null) ZLog.d("SCROLL_STATE: Restoring for $path")
        return state
    }
    
    fun clearScrollState(path: String?) {
        if (path != null) {
            scrollStateMap.remove(path)
            ZLog.d("SCROLL_STATE: Explicitly cleared for $path")
        }
    }

    fun setLastNavigatedFrom(path: String?) {
        lastNavigatedFromPath = path
    }

    val currentPathKey: String?
        get() {
            val dir = currentDir ?: return null
            var key = dir.absolutePath
            if (zipPath != null) key += "!$zipPath"
            return key
        }

    fun loadFiles(dir: File?) {
        var targetDir = dir

        if (targetDir == null || (!targetDir.exists() && !targetDir.absolutePath.isDataOrObb()) || (targetDir.exists() && !targetDir.isDirectory)) {
            targetDir = Config.getSafeRoot()
        }

        val finalTargetDir = targetDir
        
        val oldDir = currentDir
        val isRefresh = oldDir != null && finalTargetDir.absolutePath == oldDir.absolutePath
        val isGoingUp = oldDir != null && finalTargetDir == oldDir.parentFile
        val isGoingDown = oldDir != null && finalTargetDir.absolutePath.startsWith(oldDir.absolutePath) && !isRefresh

        if (isGoingUp) {
            lastNavigatedFromPath = oldDir.absolutePath
            ZLog.d("NAV: UP to ${finalTargetDir.absolutePath}, highlighting $lastNavigatedFromPath")
        } else if (isGoingDown) {
            scrollStateMap.remove(finalTargetDir.absolutePath)
            lastNavigatedFromPath = null
            ZLog.d("NAV: DOWN to ${finalTargetDir.absolutePath}, cleared scroll state")
        } else if (isRefresh) {
            // lastNavigatedFromPath = null // Don't clear it during refresh to avoid losing highlights
            ZLog.d("NAV: REFRESH in ${finalTargetDir.absolutePath}, keeping current UI state")
        } else {
            lastNavigatedFromPath = null
            ZLog.d("NAV: JUMP to ${finalTargetDir.absolutePath}")
        }

        if (!isRefresh) {
            currentDir = finalTargetDir
            zipPath = null
            savedStateHandle["saved_dir_path"] = finalTargetDir.absolutePath
            savedStateHandle["saved_zip_path"] = null as String?
            savedStateHandle["saved_zip_password"] = null as String?
            loadedCount = 0
            fullFileList = ArrayList()
            _isLoading.postValue(true)
            _currentPathLabel.postValue(finalTargetDir.absolutePath)
            
            // Phase 1: Try to load from database cache first for instant UI feedback
            viewModelScope.launch(Dispatchers.IO) {
                val cached = folderCacheDao.getFolderCache(finalTargetDir.absolutePath)
                if (cached != null) {
                    ZLog.d("CACHE: Found metadata for ${finalTargetDir.absolutePath}")
                    // Note: We don't replace the full list yet because we don't store individual files, 
                    // but we could use this to show the "Folder: X Files: Y" label instantly in the Activity.
                }
            }
        } else {
            // Even if refresh, ensure path label is up to date (but usually it is)
            _currentPathLabel.postValue(finalTargetDir.absolutePath)
        }

        TaskScheduler.submit(object : TaskScheduler.Task("Load Files", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    val settings = io.captain.tools.util.SettingsManager(getApplication())
                    val showHidden = settings.isShowHiddenFilesEnabled
                    val files = currentDir?.listFiles()
                    val allModels: MutableList<FileModel> = ArrayList()
                    
                    if (files != null) {
                        val tempModels: MutableList<FileModel> = ArrayList(files.size)
                        for (f in files) {
                            val name = f.name
                            if (!showHidden && name.startsWith(".") && name != "..") continue
                            val lowerName = name.lowercase(Locale.ROOT)
                            if (!f.isDirectory && (lowerName.endsWith(".proto") || lowerName.endsWith(".properties"))) continue
                            val isDir = f.isDirectory
                            val m = FileModel(f, name, isDir, if (isDir) -1 else f.length())
                            
                            // NFile Logic: Calculate folder item count and cache it
                            if (isDir && settings.isShowFolderContentsCountEnabled) {
                                m.itemCount = f.list()?.size ?: 0
                            }
                            m.isArchive = isArchive(name)
                            
                            m.sortPriority = getSortPriority(name, isDir)
                            if (lastNavigatedFromPath != null && f.absolutePath == lastNavigatedFromPath) m.isHighlighted = true
                            tempModels.add(m)
                        }
                        
                        // Phase 1: Update cache for this folder
                        viewModelScope.launch(Dispatchers.IO) {
                            val cache = io.captain.tools.data.local.db.FolderCacheEntity(
                                path = finalTargetDir.absolutePath,
                                size = -1, // Calculating full size is heavy, we'll do it on demand
                                itemCount = tempModels.size,
                                lastModified = finalTargetDir.lastModified()
                            )
                            folderCacheDao.insertFolderCache(cache)
                        }

                        tempModels.sortWith { a, b ->
                            if (a.sortPriority != b.sortPriority) a.sortPriority - b.sortPriority 
                            else NATURAL_SORT_COMPARATOR.compare(a.name, b.name)
                        }
                        allModels.addAll(tempModels)
                    } else if (Build.VERSION.SDK_INT >= 29 && currentDir!!.absolutePath.isDataOrObb()) {
                        if (io.captain.tools.core.system.shizuku.ShizukuManager.isAvailable()) {
                            loadFromShizuku(allModels, currentDir!!.absolutePath, showHidden, settings)
                        } else {
                            loadFromSaf(allModels)
                        }
                    }
                    
                    fullFileList = allModels
                    val toLoad = Math.min(CHUNK_SIZE, fullFileList.size)
                    val initialList = ArrayList(fullFileList.subList(0, toLoad))
                    
                    // Pre-calculate counts for toolbar (Zero-Lag accuracy)
                    var dCount = 0
                    var fCount = 0
                    fullFileList.forEach { if (it.name != "..") { if (it.isDirectory) dCount++ else fCount++ } }

                    TaskScheduler.runOnMain {
                        _fileStats.value = FileStats(dCount, fCount)
                        _folderCount.value = dCount
                        _fileCount.value = fCount
                        _fileList.value = initialList
                        loadedCount = initialList.size
                        isInitialLoadDone = true
                    }
                } catch (e: Exception) {
                    io.captain.tools.util.ZLog.e("FilePaneViewModel: Error loading", e)
                    _errorMessage.postValue("Failed to load files: ${e.message}")
                } finally {
                    _isLoading.postValue(false)
                }
            }
        })
    }

    private fun getSortPriority(name: String, isDirectory: Boolean): Int {
        val lowerName = name.lowercase(Locale.ROOT)
        if (isDirectory) {
            val extStorage = Environment.getExternalStorageDirectory()
            if (name == Config.APP_FOLDER_NAME && currentDir != null && (currentDir == extStorage || currentDir?.parentFile == extStorage)) return -1
            return 0
        }
        return when {
            lowerName == "androidmanifest.xml" -> 1
            lowerName == "resources.arsc" -> 2
            lowerName.startsWith("classes") && lowerName.endsWith(".dex") -> 3
            else -> 10
        }
    }

    fun loadZipContents(zipFile: File, subPath: String, password: String? = null) {
        val effectivePassword = password ?: zipPassword
        
        // --- PRO-FIX: Pre-emptive check for encrypted headers (Stage 1) ---
        if (effectivePassword == null && ArchiveEngine.isHeaderEncrypted(zipFile)) {
            ZLog.d("ARCHIVE: Header encryption detected for ${zipFile.name}. Prompting for password.")
            _passwordRequired.postValue(true)
            return
        }

        val oldZipPath = zipPath
        val oldDir = currentDir
        
        // Transactional State Preparation (Local variables)
        val targetZipFile = zipFile
        val targetZipSubPath = if (subPath.isNotEmpty() && !subPath.endsWith("/")) "$subPath/" else subPath
        
        val parentZipPath = if (oldZipPath != null && oldZipPath.isNotEmpty()) {
             val p = if (oldZipPath.endsWith("/")) oldZipPath.substring(0, oldZipPath.length - 1) else oldZipPath
             val lastSlash = p.lastIndexOf('/')
             if (lastSlash == -1) "" else p.substring(0, lastSlash + 1)
        } else null

        val isGoingUp = oldDir == zipFile && targetZipSubPath == parentZipPath
        val isGoingDown = oldDir == zipFile && oldZipPath != null && targetZipSubPath.startsWith(oldZipPath) && targetZipSubPath != oldZipPath

        var nextNavFromPath: String? = null
        if (isGoingUp) {
            nextNavFromPath = zipFile.absolutePath + "!" + oldZipPath
            ZLog.d("NAV_ZIP: UP to $targetZipSubPath, planned highlighting $nextNavFromPath")
        } else if (isGoingDown) {
            scrollStateMap.remove(zipFile.absolutePath + "!" + targetZipSubPath)
            ZLog.d("NAV_ZIP: DOWN to $targetZipSubPath, planned scroll clear")
        }

        // We DO NOT update currentDir/zipPath yet. 
        // We only show loading.
        _isLoading.postValue(true)

        TaskScheduler.submit(object : TaskScheduler.Task("Load Zip Contents", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    // Check if Tree Index is already built for this archive
                    if (zipTreeCache != null && zipTreeCache!!.path == targetZipFile.absolutePath && zipTreeCache!!.lastModified == targetZipFile.lastModified()) {
                        ZLog.d("TREE: Using pre-built tree for ${targetZipFile.name}")
                    } else {
                        // Build or Fetch from Persistent Cache
                        val headers: List<ArchiveEntryModel>
                        if (zipCache != null && zipCache!!.path == targetZipFile.absolutePath && zipCache!!.lastModified == targetZipFile.lastModified()) {
                            headers = zipCache!!.headers
                        } else {
                            val persistentHeaders = ArchiveCacheManager.getCachedEntries(getApplication(), targetZipFile.absolutePath)
                            if (persistentHeaders != null) {
                                headers = persistentHeaders
                                zipCache = ZipCache(targetZipFile.absolutePath, headers, targetZipFile.lastModified())
                            } else {
                                try {
                                    val tempHeaders = ArchiveEngine.getArchiveEntries(targetZipFile, effectivePassword)
                                    headers = tempHeaders
                                    zipCache = ZipCache(targetZipFile.absolutePath, headers, targetZipFile.lastModified())
                                    ArchiveCacheManager.saveEntriesToCache(getApplication(), targetZipFile.absolutePath, headers)
                                } catch (e: Exception) {
                                    val msg = e.message?.lowercase() ?: ""
                                    if (msg.contains("password") || msg.contains("encrypted") || 
                                        e is org.apache.commons.compress.PasswordRequiredException || 
                                        e is net.lingala.zip4j.exception.ZipException && msg.contains("password")) {
                                        
                                        ZLog.w("ARCHIVE: Password required for ${targetZipFile.name}")
                                        _passwordRequired.postValue(true)
                                        _isLoading.postValue(false)
                                        return
                                    }
                                    throw e
                                }
                            }
                        }
                        
                        // Build Tree Map for O(1) folder access (MT Manager Style)
                        ZLog.d("TREE: Building tree index for ${targetZipFile.name}...")
                        val treeMap = buildZipTree(targetZipFile, headers)
                        zipTreeCache = ZipTree(targetZipFile.absolutePath, targetZipFile.lastModified(), treeMap)
                    }

                    // SUCCESS: Commit Transaction
                    val tree = zipTreeCache!!.tree
                    _passwordRequired.postValue(false)
                    zipPassword = effectivePassword
                    currentDir = targetZipFile
                    zipPath = targetZipSubPath
                    savedStateHandle["saved_dir_path"] = targetZipFile.absolutePath
                    savedStateHandle["saved_zip_path"] = targetZipSubPath
                    savedStateHandle["saved_zip_password"] = effectivePassword
                    lastNavigatedFromPath = nextNavFromPath
                    loadedCount = 0
                    _currentPathLabel.postValue(targetZipFile.name + (if (targetZipSubPath.isEmpty()) "" else "!$targetZipSubPath"))

                    // Instant Retrieval from Tree Map
                    val allItems = tree[targetZipSubPath] ?: emptyList()
                    
                    // Pre-calculate counts for ZIP toolbar
                    var dCount = 0
                    var fCount = 0
                    allItems.forEach { if (it.name != "..") { if (it.isDirectory) dCount++ else fCount++ } }

                    // Highlight the folder we just came out of
                    if (lastNavigatedFromPath != null) {
                        allItems.forEach { if (it.path == lastNavigatedFromPath) it.isHighlighted = true }
                    }

                    fullFileList = allItems
                    val toLoad = Math.min(CHUNK_SIZE, fullFileList.size)
                    
                    TaskScheduler.runOnMain {
                        _fileStats.value = FileStats(dCount, fCount)
                        _folderCount.value = dCount
                        _fileCount.value = fCount
                        _fileList.value = ArrayList(fullFileList.subList(0, toLoad))
                        loadedCount = toLoad
                    }
                    
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        lastNavigatedFromPath = null 
                    }, 500)
                } catch (e: Exception) {
                    ZLog.e("ARCHIVE: Error loading zip contents", e)
                    _errorMessage.postValue("Error: " + e.message)
                } finally {
                    _isLoading.postValue(false)
                }
            }
        })
    }

    /**
     * Builds a tree structure for O(1) access to ZIP folders.
     */
    private fun buildZipTree(zipFile: File, headers: List<ArchiveEntryModel>): Map<String, List<FileModel>> {
        val tree = HashMap<String, MutableList<FileModel>>()
        val addedDirs = HashSet<String>()
        
        for (header in headers) {
            val fileName = header.fileName.replace('\\', '/')
            val isDir = header.isDirectory
            
            val parts = fileName.trim('/').split('/')
            if (parts.isEmpty() || (parts.size == 1 && parts[0].isEmpty())) continue
            
            val name = parts.last()
            val parentPath = if (parts.size > 1) parts.dropLast(1).joinToString("/", postfix = "/") else ""
            
            // Add entry
            val m = FileModel(null as File?).apply {
                this.name = name
                this.isDirectory = isDir
                this.path = zipFile.absolutePath + "!" + fileName
                this.realFile = zipFile
                this.size = header.uncompressedSize
                this.sortPriority = getSortPriority(name, isDir)
            }
            tree.getOrPut(parentPath) { ArrayList() }.add(m)
            
            // Handle implicit directories
            var currentPath = ""
            for (i in 0 until parts.size - 1) {
                val dirName = parts[i]
                val dirPath = currentPath + dirName + "/"
                val dirParent = currentPath
                
                if (addedDirs.add(dirPath)) {
                    val alreadyExists = tree[dirParent]?.any { it.name == dirName && it.isDirectory } ?: false
                    if (!alreadyExists) {
                        val dm = FileModel(null as File?).apply {
                            this.name = dirName
                            this.isDirectory = true
                            this.path = zipFile.absolutePath + "!" + dirPath
                            this.realFile = zipFile
                            this.sortPriority = getSortPriority(dirName, true)
                        }
                        tree.getOrPut(dirParent) { ArrayList() }.add(dm)
                    }
                }
                currentPath = dirPath
            }
        }
        
        // Final Sort for each indexed folder (Natural Sort for DEX/Files)
        for (list in tree.values) {
            list.sortWith { a, b ->
                if (a.sortPriority != b.sortPriority) a.sortPriority - b.sortPriority 
                else NATURAL_SORT_COMPARATOR.compare(a.name, b.name)
            }
        }
        
        return tree
    }

    fun loadDexContents(dexFile: File) {
        // Feature disabled
    }

    fun loadNextChunk() {
        if (isLoadingMore || loadedCount >= fullFileList.size) return
        isLoadingMore = true
        TaskScheduler.submit(object : TaskScheduler.Task("Load Next Chunk", TaskScheduler.Priority.LOW) {
            override fun onExecute() {
                val start = loadedCount
                val end = Math.min(start + CHUNK_SIZE, fullFileList.size)
                
                if (start >= end) {
                    isLoadingMore = false
                    return
                }

                val chunk = fullFileList.subList(start, end)
                val current = ArrayList(_fileList.value ?: emptyList())
                current.addAll(chunk)
                _fileList.postValue(current)
                loadedCount = end
                isLoadingMore = false
            }
        })
    }

    fun hasHighlight(): Boolean = lastNavigatedFromPath != null

    fun clearHighlight() {
        lastNavigatedFromPath = null
    }

    private fun loadFromSaf(allModels: MutableList<FileModel>) {
        val df = getDocumentFile(getApplication(), currentDir!!)
        if (df != null && df.isDirectory) {
            val docs = df.listFiles()
            val docModels: MutableList<FileModel> = ArrayList()
            for (d in docs) {
                val m = FileModel(d)
                if (lastNavigatedFromPath != null && m.path == lastNavigatedFromPath) m.isHighlighted = true
                docModels.add(m)
            }
            docModels.sortWith { a, b ->
                if (a.isDirectory != b.isDirectory) (if (a.isDirectory) -1 else 1)
                else NATURAL_SORT_COMPARATOR.compare(a.name, b.name)
            }
            allModels.addAll(docModels)
        }
    }

    private fun loadFromShizuku(
        allModels: MutableList<FileModel>,
        path: String,
        showHidden: Boolean,
        settings: io.captain.tools.util.SettingsManager
    ) {
        try {
            val entries = io.captain.tools.core.system.shizuku.ShizukuManager.service?.listFiles(path) ?: return
            val tempModels: MutableList<FileModel> = ArrayList(entries.size)
            for (entry in entries) {
                val name = entry.name
                if (!showHidden && name.startsWith(".") && name != "..") continue
                val lowerName = name.lowercase(Locale.ROOT)
                if (!entry.isDirectory && (lowerName.endsWith(".proto") || lowerName.endsWith(".properties"))) continue
                val f = File(entry.path)
                val m = FileModel(f, name, entry.isDirectory, entry.size)
                m.dateModified = entry.lastModified
                m.isArchive = isArchive(name)
                m.sortPriority = getSortPriority(name, entry.isDirectory)
                if (lastNavigatedFromPath != null && f.absolutePath == lastNavigatedFromPath) m.isHighlighted = true
                tempModels.add(m)
            }
            tempModels.sortWith { a, b ->
                if (a.sortPriority != b.sortPriority) a.sortPriority - b.sortPriority
                else NATURAL_SORT_COMPARATOR.compare(a.name, b.name)
            }
            allModels.addAll(tempModels)
        } catch (e: Exception) {
            ZLog.e("FilePaneViewModel: Failed to load from Shizuku: " + e.message)
        }
    }

    /**
     * Filters the file list (Filter Mode).
     * @param query The search query string.
     */
    fun filter(query: String) {
        currentFilterQuery = query
        
        if (query.isNotEmpty()) {
            val filtered = fullFileList.filter { model ->
                model.name.contains(query, ignoreCase = true)
            }
            // Update the live data immediately with ALL filtered results to ensure they show up
            _fileList.postValue(filtered)
            loadedCount = filtered.size
        } else {
            // Restore full list
            val toLoad = Math.min(CHUNK_SIZE, fullFileList.size)
            _fileList.postValue(ArrayList(fullFileList.subList(0, toLoad)))
            loadedCount = toLoad
        }
    }

    fun setResults(results: List<FileModel>) {
        setResults(results, null)
    }

    fun setResults(results: List<FileModel>, query: String?) {
        fullFileList = results
        _fileList.postValue(ArrayList(results))
        loadedCount = results.size
        
        if (query != null) {
            _currentPathLabel.postValue(getApplication<android.app.Application>().getString(R.string.search_mode_prefix, query))
        }
    }



    fun filterOld(vararg extensions: String) {
        val filtered = fullFileList.filter { model ->
            if (model.isDirectory) true
            else extensions.any { ext -> model.name.lowercase(Locale.ROOT).endsWith(ext.lowercase(Locale.ROOT)) }
        }
        val toLoad = Math.min(CHUNK_SIZE, filtered.size)
        _fileList.postValue(ArrayList(filtered.subList(0, toLoad)))
        loadedCount = toLoad
    }
}
