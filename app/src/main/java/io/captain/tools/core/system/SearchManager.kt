package io.captain.tools.core.system

import android.os.Handler
import android.os.Looper
import io.captain.tools.core.NativeEngine
import io.captain.tools.model.FileModel
import io.captain.tools.model.SearchOptions
import java.io.File
import java.util.concurrent.Executors

object SearchManager {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    
    private val results = mutableListOf<FileModel>()
    private var isSearching = false

    interface SearchListener {
        fun onMatchFound(item: FileModel)
        fun onProgress(currentPath: String, foundCount: Int)
        fun onFinished(results: List<FileModel>)
    }

    private var listener: SearchListener? = null

    fun startSearch(rootPath: String, options: SearchOptions, listener: SearchListener) {
        if (isSearching) stopSearch()
        
        this.listener = listener
        this.results.clear()
        this.isSearching = true
        
        executor.execute {
            NativeEngine.nativeStartSearch(
                rootPath,
                options.query,
                options.searchSubdirs,
                options.advancedSearch,
                options.minSize,
                options.maxSize,
                options.textToFind,
                options.matchCase,
                options.isRegex,
                object : NativeEngine.SearchCallback {
                    override fun onMatchFound(path: String, size: Long, lastModified: Long, isDir: Boolean) {
                        val file = File(path)
                        val model = FileModel(file).apply {
                            this.name = file.name
                            this.path = path
                            this.size = size
                            this.dateModified = lastModified
                            this.isDirectory = isDir
                        }
                        results.add(model)
                        mainHandler.post { listener.onMatchFound(model) }
                    }

                    override fun onProgress(currentPath: String, foundCount: Int) {
                        mainHandler.post { listener.onProgress(currentPath, foundCount) }
                    }

                    override fun onFinished() {
                        isSearching = false
                        mainHandler.post { listener.onFinished(results.toList()) }
                    }
                }
            )
        }
    }

    fun stopSearch() {
        if (isSearching) {
            NativeEngine.nativeStopSearch()
            isSearching = false
        }
    }
    
    fun getResults(): List<FileModel> = results.toList()
    fun isSearching(): Boolean = isSearching
}
