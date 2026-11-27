package io.captain.tools.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.captain.tools.core.dex.AdvancedDexEngine
import io.captain.tools.core.dex.DexParser
import io.captain.tools.core.NativeEngine
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.model.DexNode
import io.captain.tools.model.DexSearchOptions
import io.captain.tools.model.DexSearchResult
import io.captain.tools.util.extractZipEntry
import java.io.File
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DexRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val packageCache = ConcurrentHashMap<String, DexNode>()

    interface IndexingCallback {
        fun onProgress(percent: Int)
        fun onComplete(root: DexNode, descriptorToDexPath: MutableMap<String, String>)
        fun onError(e: Exception)
    }

    interface SearchCallback {
        fun onComplete(allResults: List<DexSearchResult>)
        fun onProgress(percent: Int)
        fun onError(e: Exception)
    }

    fun loadAndIndexDex(
        dexPaths: List<String>,
        tag: String,
        registry: MutableMap<String, DexNode>,
        engine: AdvancedDexEngine?,
        cb: IndexingCallback
    ) {
        TaskScheduler.submit(object : TaskScheduler.Task("Indexing DEX", TaskScheduler.Priority.HIGH, tag) {
            override fun onExecute() {
                val root = DexNode("", "", true)
                val descMap = mutableMapOf<String, String>()
                packageCache.clear()
                
                val typeToDex = engine?.typeToDexMap ?: emptyMap()
                if (typeToDex.isNotEmpty()) {
                    var count = 0
                    for ((desc, path) in typeToDex) {
                        descMap[desc] = path
                        val classDef = engine?.getClassDef(desc)
                        val info = DexParser.ClassInfo().apply {
                            this.descriptor = desc
                            this.accessFlags = classDef?.accessFlags ?: 0
                        }
                        addToTree(root, info, path, registry)
                        
                        if (++count % 1000 == 0) {
                            TaskScheduler.runOnMain { cb.onComplete(root, descMap) }
                        }
                    }
                    TaskScheduler.runOnMain { cb.onComplete(root, descMap) }
                }
                TaskScheduler.runOnMain { cb.onProgress(100) }
            }

            override fun onError(e: Exception) {
                TaskScheduler.runOnMain { cb.onError(e) }
            }
        })
    }

    private fun addToTree(root: DexNode, info: DexParser.ClassInfo, path: String, registry: MutableMap<String, DexNode>?) {
        val desc = info.descriptor ?: return
        if (desc.length <= 2) return
        
        val clean = desc.substring(1, desc.length - 1)
        val lastSlash = clean.lastIndexOf('/')
        val pkg = if (lastSlash == -1) "" else clean.substring(0, lastSlash)
        val name = if (lastSlash == -1) clean else clean.substring(lastSlash + 1)
        
        val parent = if (pkg.isEmpty()) root else getOrCreatePackageNode(root, pkg)
        if (!parent.children.containsKey(name)) {
            val node = DexNode(name, desc, false).apply {
                this.dexPath = path
                this.classInfo = info
                this.level = parent.level + 1
            }
            parent.children[name] = node
            registry?.put(desc, node)
        }
    }

    private fun getOrCreatePackageNode(root: DexNode, pkg: String): DexNode {
        packageCache[pkg]?.let { return it }
        
        val parts = pkg.split("/")
        var current = root
        val full = StringBuilder()
        
        for (part in parts) {
            if (full.isNotEmpty()) full.append("/")
            full.append(part)
            
            var next = current.children[part]
            if (next == null) {
                next = DexNode(part, full.toString(), true).apply {
                    this.level = current.level + 1
                }
                current.children[part] = next
            }
            current = next
            packageCache[full.toString()] = current
        }
        return current
    }

    fun performSearch(paths: List<String>, opt: DexSearchOptions, cb: SearchCallback) {
        TaskScheduler.submit(object : TaskScheduler.Task("DEX Search", TaskScheduler.Priority.HIGH, "SEARCH_TASK") {
            override fun onExecute() {
                try {
                    val real = mutableListOf<String>()
                    val temps = mutableListOf<File>()
                    
                    for (p in paths) {
                        if (p.contains("!")) {
                            val t = File.createTempFile("search", ".dex", context.cacheDir)
                            extractZipEntry(p, t, null)
                            real.add(t.absolutePath)
                            temps.add(t)
                        } else {
                            real.add(p)
                        }
                    }
                    
                    NativeEngine.nativeDexSearch(real.toTypedArray(), opt.query, opt.matchCase, opt.isRegex, object : NativeEngine.DexSearchCallback {
                        private val resFound = Collections.synchronizedList(mutableListOf<DexSearchResult>())
                        
                        override fun onResultFound(p: String, d: String, c: String, l: Int) {
                            val r = DexSearchResult(p, d, mutableListOf())
                            r.results.add(DexSearchResult.LineContext(c, l))
                            resFound.add(r)
                        }
                        
                        override fun onProgress(p: Int) {
                            TaskScheduler.runOnMain { cb.onProgress(p) }
                        }
                        
                        override fun onFinished() {
                            TaskScheduler.runOnMain { cb.onComplete(resFound) }
                            temps.forEach { it.delete() }
                        }
                    })
                } catch (e: Exception) {
                    TaskScheduler.runOnMain { cb.onError(e) }
                }
            }
        })
    }
}
