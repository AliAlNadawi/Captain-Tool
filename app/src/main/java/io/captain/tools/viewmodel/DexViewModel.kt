package io.captain.tools.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.lifecycle.HiltViewModel
import io.captain.tools.core.dex.AdvancedDexEngine
import io.captain.tools.core.dex.DEXSearchEngine
import io.captain.tools.core.dex.DexParser
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.data.repository.DexRepository
import io.captain.tools.model.*
import io.captain.tools.util.deleteRecursive
import io.captain.tools.util.writeTextFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import net.lingala.zip4j.ZipFile
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

@HiltViewModel
class DexViewModel @Inject constructor(
    application: Application,
    @JvmField val repository: DexRepository,
    @JvmField val advancedEngine: AdvancedDexEngine,
    private val javaSearchEngine: DEXSearchEngine
) : AndroidViewModel(application) {

    @JvmField
    val uiState: DexUiState = DexUiState()

    data class BuildProgress(
        @JvmField val status: String,
        @JvmField val progress: Int,
        @JvmField val isActive: Boolean
    )

    // Java Compatibility LiveData - MUST BE PUBLIC AND @JvmField
    @JvmField val classTree = MutableLiveData<DexNode?>()
    @JvmField val indexingProgress = MutableLiveData<Int>(-1)
    @JvmField val searchProgress = MutableLiveData<Int>(-1)
    @JvmField val searchFoundCount = MutableLiveData<Int>(0)
    @JvmField val treeSearchResults = MutableLiveData<List<DexTreeNode>>()
    @JvmField val isSearching = MutableLiveData<Boolean>(false)
    @JvmField val isSearchActive = MutableLiveData<Boolean>(false)
    @JvmField val analysisProgress = MutableLiveData<Int>(-1)
    @JvmField val newAnalysisResults = MutableLiveData<List<AnalysisResult>>()
    @JvmField val analysisSummary = MutableLiveData<AnalysisSummary>()
    @JvmField val isAnalysisActive = MutableLiveData<Boolean>(false)
    @JvmField val historyItems = MutableLiveData<List<HistoryItem>>(ArrayList())
    @JvmField val customKeywords = MutableLiveData<List<KeywordModel>>(ArrayList())
    @JvmField val buildProgress = MutableLiveData<BuildProgress>(BuildProgress("", 0, false))
    @JvmField val saveSuccess = MutableLiveData<Boolean?>()
    @JvmField val hasUnsavedChanges = MutableLiveData<Boolean>(false)
    @JvmField val compilationError = MutableLiveData<CompilationError?>()
    @JvmField val errorMessage = MutableLiveData<String?>()
    @JvmField val analysisReportFiles = MutableLiveData<List<File>?>()
    @JvmField val analysisFinishedTrigger = MutableLiveData<Boolean>(false)
    @JvmField val exportStatus = MutableLiveData<String?>()

    private val canonicalNodes = ConcurrentHashMap<String, DexNode>()
    private var descriptorToDexPath: Map<String, String>? = null

    init {
        loadHistory()
        loadCustomKeywords()
    }

    fun getUiState(): DexUiState = uiState
    fun getAdvancedEngine(): AdvancedDexEngine = advancedEngine

    fun loadHistory() {
        val prefs = getApplication<Application>().getSharedPreferences("dex_editor", Context.MODE_PRIVATE)
        val saved = prefs.getString("search_history", "") ?: ""
        val list = if (saved.isNotEmpty()) {
            saved.split("\n").mapNotNull { HistoryItem.fromRaw(it) }
        } else emptyList()
        historyItems.value = list
    }

    private fun saveHistory() {
        val list = historyItems.value ?: emptyList()
        val sb = StringBuilder()
        list.forEach { sb.append(it.toRaw()).append("\n") }
        getApplication<Application>().getSharedPreferences("dex_editor", Context.MODE_PRIVATE)
            .edit().putString("search_history", sb.toString().trim()).apply()
    }

    fun loadCustomKeywords() {
        val prefs = getApplication<Application>().getSharedPreferences("dex_editor", Context.MODE_PRIVATE)
        val saved = prefs.getString("custom_keywords_json", "") ?: ""
        var list = mutableListOf<KeywordModel>()
        if (saved.isNotEmpty()) {
            try {
                val type = object : TypeToken<ArrayList<KeywordModel>>() {}.type
                list = Gson().fromJson(saved, type)
            } catch (e: Exception) {
                val oldSaved = prefs.getString("custom_keywords", "") ?: ""
                if (oldSaved.isNotEmpty()) {
                    oldSaved.split(",").filter { it.trim().isNotEmpty() }.forEach {
                        list.add(KeywordModel(it.trim(), 1))
                    }
                }
            }
        }
        customKeywords.value = list
    }

    fun addCustomKeyword(kw: String, level: Int) {
        val newList = (customKeywords.value ?: emptyList()).toMutableList()
        val existing = newList.find { it.keyword == kw }
        if (existing != null) {
            existing.level = level
        } else {
            newList.add(KeywordModel(kw, level))
        }
        customKeywords.value = newList
        saveCustomKeywords(newList)
    }

    fun removeCustomKeyword(kw: String) {
        val newList = (customKeywords.value ?: emptyList()).toMutableList()
        newList.removeAll { it.keyword == kw }
        customKeywords.value = newList
        saveCustomKeywords(newList)
    }

    fun clearCustomKeywords() {
        customKeywords.value = emptyList()
        saveCustomKeywords(emptyList())
    }

    private fun saveCustomKeywords(list: List<KeywordModel>) {
        val prefs = getApplication<Application>().getSharedPreferences("dex_editor", Context.MODE_PRIVATE)
        prefs.edit().putString("custom_keywords_json", Gson().toJson(list)).apply()
    }

    fun addHistoryItem(title: String, subtitle: String, type: Int) {
        val newList = (historyItems.value ?: emptyList()).toMutableList()
        newList.removeAll { it.title == title && it.type == type }
        newList.add(0, HistoryItem(title, subtitle, type, System.currentTimeMillis()))
        if (newList.size > 7) newList.removeAt(newList.size - 1)
        historyItems.value = newList
        saveHistory()
    }

    fun removeHistoryItemByTitle(title: String) {
        val newList = (historyItems.value ?: emptyList()).toMutableList()
        newList.removeAll { it.title == title }
        historyItems.value = newList
        saveHistory()
    }

    fun loadAndIndex(dexPaths: List<String>, tag: String) {
        indexingProgress.value = 0
        uiState.dexPaths = dexPaths.toMutableList()
        canonicalNodes.clear()
        uiState.clearTemporaryCaches()
        
        io.captain.tools.ui.editor.engine.SmaliLanguage.warmUp()

        TaskScheduler.submit(object : TaskScheduler.Task("Loading DEX", TaskScheduler.Priority.HIGH, tag) {
            override fun onExecute() {
                val activeClassTree = io.captain.tools.ui.dex.DexEliteEditorActivity.classTree
                if (activeClassTree != null) {
                    advancedEngine.shareFromClassTree(activeClassTree, dexPaths)
                    this@DexViewModel.descriptorToDexPath = activeClassTree.typeToDexMap
                    indexingProgress.postValue(100)
                    return
                }
                
                advancedEngine.loadMultiDex(dexPaths)
                repository.loadAndIndexDex(dexPaths, tag, canonicalNodes, advancedEngine, object : DexRepository.IndexingCallback {
                    override fun onProgress(percent: Int) {
                        indexingProgress.postValue(percent)
                    }

                    override fun onComplete(root: DexNode, descriptorToDexPath: MutableMap<String, String>) {
                        this@DexViewModel.descriptorToDexPath = descriptorToDexPath
                        uiState.explorerRootNode = root
                        classTree.postValue(root)
                        indexingProgress.postValue(100)
                    }

                    override fun onError(e: Exception) {
                        errorMessage.postValue(e.message)
                    }
                })
            }
        })
    }

    fun executeSearch(query: String?, options: DexSearchOptions) {
        if (query.isNullOrEmpty()) {
            treeSearchResults.value = emptyList()
            isSearchActive.value = false
            return
        }
        isSearchActive.value = true
        searchFoundCount.postValue(0)
        treeSearchResults.value = emptyList()
        
        javaSearchEngine.search(uiState.dexPaths, query, options, object : DEXSearchEngine.SearchListener {
            override fun onProgress(processed: Int, total: Int, found: Int) {
                searchProgress.postValue(processed * 100 / total)
                searchFoundCount.postValue(found)
            }

            override fun onResultFound(result: DexTreeNode?) {
                // Future: Stream results to UI in real-time
            }

            override fun onComplete(results: List<DexTreeNode>) {
                uiState.treeSearchResults.clear()
                uiState.treeSearchResults.addAll(results)
                treeSearchResults.postValue(results)
                isSearchActive.postValue(false)
            }

            override fun onError(e: Exception) {
                errorMessage.postValue(e.message)
                isSearchActive.postValue(false)
            }
        })
    }

    fun executeKeywordScan(strictMatch: Boolean, skipUnimportant: Boolean) {
        javaSearchEngine.stop()
        isAnalysisActive.value = true
        searchFoundCount.postValue(0)
        uiState.clearAnalysisData()
        analysisReportFiles.value = null

        javaSearchEngine.analyze(uiState.dexPaths, customKeywords.value ?: emptyList(), strictMatch, skipUnimportant, object : DEXSearchEngine.AnalysisListener {
            override fun onProgress(percent: Int, found: Int) {
                analysisProgress.postValue(percent)
                searchFoundCount.postValue(found)
            }

            override fun onResultFound(result: AnalysisResult?) {
                // Streaming support
            }

            override fun onComplete(results: List<AnalysisResult>, summary: AnalysisSummary) {
                uiState.analysisResults.addAll(results)
                newAnalysisResults.postValue(results)
                analysisSummary.postValue(summary)
                isAnalysisActive.postValue(false)
                generateDualReports(results, summary, "Keyword_Intelligence")
            }

            override fun onError(e: Exception) {
                errorMessage.postValue(e.message)
                isAnalysisActive.postValue(false)
            }
        })
    }

    fun executeMultiSearch(keywords: List<String>, options: DexSearchOptions) {
        javaSearchEngine.stop()
        isAnalysisActive.value = true
        searchFoundCount.postValue(0)
        uiState.clearAnalysisData()
        analysisReportFiles.value = null

        val keywordModels = keywords.map { KeywordModel(it, 1) }

        javaSearchEngine.analyze(uiState.dexPaths, keywordModels, options.exactMatch, options.excludeLibs, object : DEXSearchEngine.AnalysisListener {
            override fun onProgress(percent: Int, found: Int) {
                analysisProgress.postValue(percent)
                searchFoundCount.postValue(found)
            }

            override fun onResultFound(result: AnalysisResult?) {
                // Streaming support
            }

            override fun onComplete(results: List<AnalysisResult>, summary: AnalysisSummary) {
                uiState.analysisResults.addAll(results)
                isAnalysisActive.postValue(false)
                // Assuming multi search also wants reports
                generateDualReports(results, summary, "MultiSearch")
            }

            override fun onError(e: Exception) {
                errorMessage.postValue(e.message)
                isAnalysisActive.postValue(false)
            }
        })
    }

    fun saveChanges(apkFile: File?) {
        buildProgress.value = BuildProgress("Preparing build...", 0, true)
        compilationError.value = null
        
        TaskScheduler.submit(object : TaskScheduler.Task("Building DEX", TaskScheduler.Priority.CRITICAL, "BUILD_TASK") {
            override fun onExecute() {
                advancedEngine.saveAll { current, total, message ->
                    buildProgress.postValue(BuildProgress(message, (current * 100) / total, true))
                }

                TaskScheduler.runOnMain {
                    hasUnsavedChanges.value = false
                    buildProgress.value = BuildProgress("Build Successful", 100, false)
                    saveSuccess.value = true
                }
            }

            override fun onError(e: Exception) {
                TaskScheduler.runOnMain {
                    buildProgress.value = BuildProgress("Build Failed", 0, false)
                    if (e is DexParser.CompilationException) {
                        compilationError.value = e.error
                    } else {
                        errorMessage.value = e.message
                    }
                }
            }
        })
    }

    fun addModification(descriptor: String, code: String) {
        advancedEngine.addPendingModification(descriptor, code)
        uiState.modifiedClasses[descriptor] = code
        hasUnsavedChanges.value = true
    }

    fun clearModifications() {
        uiState.modifiedClasses.clear()
        hasUnsavedChanges.value = false
    }

    fun clearSaveState() {
        saveSuccess.value = null
    }

    fun getDexPathForDescriptor(descriptor: String): String? = descriptorToDexPath?.get(descriptor)

    fun getCanonicalNode(descriptor: String): DexNode? = canonicalNodes[descriptor]

    fun cancelBuild() {
        TaskScheduler.cancelByTag("BUILD_TASK")
        buildProgress.postValue(BuildProgress("Build Cancelled", 0, false))
    }

    fun cancelSearch() {
        javaSearchEngine.stop()
        isSearchActive.postValue(false)
    }

    private fun generateDualReports(results: List<AnalysisResult>, summary: AnalysisSummary, prefix: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val detailed = StringBuilder()
                detailed.append("# Captain Tools - ").append(prefix.replace("_", " ")).append(" Details\n\n")
                for (r in results) {
                    val name = r.methodName ?: "Pattern Match"
                    detailed.append("### Keyword: ").append(name).append("\n")
                    detailed.append("**Category:** ").append(r.category.name).append("\n")
                    detailed.append("**Class:**\n`").append(r.classDescriptor).append("`\n")
                    detailed.append("**Line:** ").append(r.lineNumber).append("\n")
                    detailed.append("**Context:**\n`").append(r.snippet).append("`\n")
                    detailed.append("**Description:** ").append(r.aiInstruction ?: "Match found.").append("\n")
                    detailed.append("----------------------------------------\n\n")
                }

                val summaryBuilder = StringBuilder()
                summaryBuilder.append(getApplication<Application>().getString(io.captain.tools.R.string.report_summary_title, prefix.replace("_", " ")))
                
                val counts = mutableMapOf<String, Int>()
                for (r in results) {
                    val name = r.methodName ?: "Pattern Match"
                    counts[name] = counts.getOrDefault(name, 0) + 1
                }

                for ((key, n) in counts) {
                    val resId = when {
                        n == 1 -> io.captain.tools.R.string.report_summary_item_singular
                        n == 2 -> io.captain.tools.R.string.report_summary_item_dual
                        n in 3..10 -> io.captain.tools.R.string.report_summary_item_plural
                        else -> io.captain.tools.R.string.report_summary_item_many
                    }
                    val item = if (n in 3..10 || n > 10) {
                        getApplication<Application>().getString(resId, key, n)
                    } else {
                        getApplication<Application>().getString(resId, key)
                    }
                    summaryBuilder.append(item)
                }

                val detailedFile = File(getApplication<Application>().cacheDir, prefix + "_Detailed.md")
                val summaryFile = File(getApplication<Application>().cacheDir, prefix + "_Summary.md")
                
                detailedFile.writeTextFile(detailed.toString())
                summaryFile.writeTextFile(summaryBuilder.toString())
                
                // Save last report paths to SharedPreferences for instant re-opening
                val prefs = getApplication<Application>().getSharedPreferences("dex_editor", Context.MODE_PRIVATE)
                prefs.edit()
                    .putString("last_report_detailed_path", detailedFile.absolutePath)
                    .putString("last_report_summary_path", summaryFile.absolutePath)
                    .apply()

                analysisReportFiles.postValue(listOf(detailedFile, summaryFile))
                analysisFinishedTrigger.postValue(true)
            } catch (e: Exception) {
                errorMessage.postValue("Report generation failed: ${e.message}")
            }
        }
    }

    fun exportResultsToZip(results: List<AnalysisResult>, saveDir: File) {
        if (results.isEmpty()) return
        isAnalysisActive.value = true
        exportStatus.value = "Exporting..."

        TaskScheduler.submit(object : TaskScheduler.Task("Export to ZIP", TaskScheduler.Priority.HIGH, "EXPORT_TASK") {
            override fun onExecute() {
                val tempDir = File(getApplication<Application>().cacheDir, "analysis_export_" + System.currentTimeMillis())
                if (!tempDir.mkdirs()) throw Exception("Failed to create temp directory")

                try {
                    val processedClasses = mutableSetOf<String>()
                    val summary = StringBuilder()
                    summary.append("# AI Analysis Pack - Licensing & Premium Logic\n\n")
                    summary.append("## Professional Reverse Engineering Prompt\n")
                    summary.append("You are an expert Android Security Researcher. The attached Smali files contain licensing and premium logic checks discovered by a smart scanning engine.\n\n")
                    summary.append("### Mission:\n")
                    summary.append("1. Analyze the logic flow in each file.\n")
                    summary.append("2. Identify the specific method verifying the user's status.\n")
                    summary.append("3. Provide a Smali patch to force a 'Premium/True' state (e.g., forcing a 0x1 return value).\n\n")

                    for (res in results) {
                        if (isCancelled()) return
                        summary.append("- **Class**: `").append(res.classDescriptor).append("` (Score: ").append(res.score).append(")\n")
                        summary.append("  - **Logic**: ").append(res.aiInstruction).append("\n\n")

                        if (!processedClasses.contains(res.classDescriptor)) {
                            val smali = DexParser.decompileClass(res.dexPath, res.classDescriptor)
                            val smaliFile = File(tempDir, res.classDescriptor.substring(1, res.classDescriptor.length - 1) + ".smali")
                            smaliFile.parentFile?.mkdirs()
                            smaliFile.writeTextFile(smali)
                            processedClasses.add(res.classDescriptor)
                        }
                    }

                    val readme = File(tempDir, "README_AI.md")
                    readme.writeTextFile(summary.toString())

                    val zipFile = File(saveDir, "AI_Hunter_Report_" + System.currentTimeMillis() + ".zip")
                    ZipFile(zipFile).use { zip ->
                        zip.addFolder(tempDir)
                    }

                    TaskScheduler.runOnMain {
                        exportStatus.value = "Exported: ${zipFile.name}"
                        isAnalysisActive.value = false
                    }
                } finally {
                    tempDir.deleteRecursive()
                }
            }

            override fun onError(e: Exception) {
                TaskScheduler.runOnMain {
                    errorMessage.value = "Export failed: ${e.message}"
                    isSearchActive.value = false
                }
            }
        })
    }

    fun clearAnalysisFinishedTrigger() {
        analysisFinishedTrigger.value = false
    }

    // --- Profile Management ---
    fun saveSearchProfile(profileName: String) {
        val currentKw = customKeywords.value ?: emptyList()
        if (currentKw.isEmpty() || profileName.isBlank()) return

        val profiles = getSavedProfiles().toMutableList()
        profiles.removeAll { it.name.equals(profileName, ignoreCase = true) }
        profiles.add(0, SearchProfile(profileName, currentKw))

        val prefs = getApplication<Application>().getSharedPreferences("dex_editor", Context.MODE_PRIVATE)
        prefs.edit().putString("custom_profiles_json", Gson().toJson(profiles)).apply()
    }

    fun getSavedProfiles(): List<SearchProfile> {
        val prefs = getApplication<Application>().getSharedPreferences("dex_editor", Context.MODE_PRIVATE)
        val json = prefs.getString("custom_profiles_json", "") ?: ""
        if (json.isBlank()) return emptyList()
        return try {
            val type = object : TypeToken<ArrayList<SearchProfile>>() {}.type
            Gson().fromJson(json, type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun deleteSearchProfile(profileName: String) {
        val profiles = getSavedProfiles().toMutableList()
        profiles.removeAll { it.name.equals(profileName, ignoreCase = true) }
        val prefs = getApplication<Application>().getSharedPreferences("dex_editor", Context.MODE_PRIVATE)
        prefs.edit().putString("custom_profiles_json", Gson().toJson(profiles)).apply()
    }

    fun applyProfile(profile: SearchProfile) {
        customKeywords.value = profile.keywords
        saveCustomKeywords(profile.keywords)
    }

    // --- Last Report Retrieval ---
    fun getLastReportFiles(): List<File>? {
        val prefs = getApplication<Application>().getSharedPreferences("dex_editor", Context.MODE_PRIVATE)
        val detailedPath = prefs.getString("last_report_detailed_path", null)
        val summaryPath = prefs.getString("last_report_summary_path", null)

        if (detailedPath != null && summaryPath != null) {
            val dFile = File(detailedPath)
            val sFile = File(summaryPath)
            if (dFile.exists() && sFile.exists()) {
                return listOf(dFile, sFile)
            }
        }
        return null
    }

    // --- Export / Import Helpers ---
    fun exportKeywordsToJson(): String {
        val list = customKeywords.value ?: emptyList()
        return Gson().toJson(list)
    }

    fun exportKeywordsToTxt(): String {
        val list = customKeywords.value ?: emptyList()
        return list.joinToString("\n") { it.keyword }
    }

    fun importKeywordsFromJson(json: String): Int {
        return try {
            val type = object : TypeToken<ArrayList<KeywordModel>>() {}.type
            val imported: List<KeywordModel> = Gson().fromJson(json, type) ?: emptyList()
            var addedCount = 0
            val currentList = (customKeywords.value ?: emptyList()).toMutableList()
            for (kw in imported) {
                if (kw.keyword.isNotBlank() && currentList.none { it.keyword == kw.keyword }) {
                    currentList.add(kw)
                    addedCount++
                }
            }
            customKeywords.value = currentList
            saveCustomKeywords(currentList)
            addedCount
        } catch (e: Exception) {
            0
        }
    }

    fun importKeywordsFromTxt(txt: String): Int {
        val lines = txt.split("\n")
        var addedCount = 0
        val currentList = (customKeywords.value ?: emptyList()).toMutableList()
        for (line in lines) {
            val kw = line.trim()
            if (kw.isNotBlank() && currentList.none { it.keyword == kw }) {
                currentList.add(KeywordModel(kw, 1))
                addedCount++
            }
        }
        customKeywords.value = currentList
        saveCustomKeywords(currentList)
        return addedCount
    }

    override fun onCleared() {
        uiState.clearTemporaryCaches()
        super.onCleared()
    }
}
