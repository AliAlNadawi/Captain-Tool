package io.captain.tools.viewmodel

import io.captain.tools.model.AnalysisResult
import io.captain.tools.model.AnalysisSummary
import io.captain.tools.model.DexNode
import io.captain.tools.model.DexTreeNode
import java.io.File

/**
 * Holder for the UI state of the Dex Editor.
 * Updated to Kotlin while maintaining compatibility for Java field access.
 */
class DexUiState {
    @JvmField var dexPaths: MutableList<String> = ArrayList()
    @JvmField val modifiedClasses: MutableMap<String, String> = HashMap()
    
    // Search State
    @JvmField val treeSearchResults: MutableList<DexTreeNode> = ArrayList()
    @JvmField var lastSearchQuery: String = ""
    @JvmField var isSearching: Boolean = false

    // Analysis State
    @JvmField val analysisResults: MutableList<AnalysisResult> = ArrayList()
    @JvmField var analysisSummary: AnalysisSummary? = null
    @JvmField var isAnalyzing: Boolean = false
    
    // UI tree state
    @JvmField var explorerRootNode: DexNode? = null
    @JvmField val explorerDisplayList: MutableList<DexNode> = ArrayList()

    fun clearSearchData() {
        treeSearchResults.clear()
        isSearching = false
        lastSearchQuery = ""
    }

    fun clearAnalysisData() {
        analysisResults.clear()
        analysisSummary = null
        isAnalyzing = false
    }

    fun clearTemporaryCaches() {
        explorerDisplayList.clear()
    }
}
