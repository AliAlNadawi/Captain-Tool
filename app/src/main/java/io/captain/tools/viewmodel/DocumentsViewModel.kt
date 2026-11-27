package io.captain.tools.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import io.captain.tools.core.system.SmartScannerEngine
import io.captain.tools.model.FileModel
import java.io.File

class DocumentsViewModel(application: Application) : AndroidViewModel(application) {

    private val _categories = MutableLiveData<List<SmartScannerEngine.DocCategory>>()
    val categories: LiveData<List<SmartScannerEngine.DocCategory>> = _categories

    private val _selectedPaths = MutableLiveData<Set<String>>(emptySet())
    val selectedPaths: LiveData<Set<String>> = _selectedPaths

    private val _selectionCount = MutableLiveData<Int>(0)
    val selectionCount: LiveData<Int> = _selectionCount

    private val _selectionSize = MutableLiveData<Long>(0L)
    val selectionSize: LiveData<Long> = _selectionSize

    private val _isLoading = MutableLiveData<Boolean>(false)
    val isLoading: LiveData<Boolean> = _isLoading

    companion object {
        private var cachedCategories: List<SmartScannerEngine.DocCategory>? = null
        fun clearCache() { cachedCategories = null }
    }

    fun hasCache(): Boolean = cachedCategories != null
    fun getCache(): List<SmartScannerEngine.DocCategory>? = cachedCategories

    fun setCategories(cats: List<SmartScannerEngine.DocCategory>) {
        _categories.postValue(cats)
        cachedCategories = cats
    }

    fun removeFiles(pathsToRemove: Set<String>) {
        if (pathsToRemove.isEmpty()) return
        val currentCats = _categories.value?.map { cat ->
            val updatedFiles = cat.files.filter { !pathsToRemove.contains(it.absolutePath) }.toMutableList()
            SmartScannerEngine.DocCategory(cat.id, cat.titleRes, cat.iconRes, cat.extensions, updatedFiles)
        } ?: emptyList()
        setCategories(currentCats)
        clearSelection()
    }

    fun notifyCategoriesUpdated() {
        _categories.postValue(_categories.value)
    }

    fun setLoading(loading: Boolean) {
        _isLoading.postValue(loading)
    }

    fun toggleSelection(path: String) {
        val current = _selectedPaths.value?.toMutableSet() ?: mutableSetOf()
        if (current.contains(path)) current.remove(path) else current.add(path)
        updateSelectionState(current)
    }

    fun selectAll(categoryIndex: Int) {
        val cats = _categories.value ?: return
        if (categoryIndex !in cats.indices) return
        val current = _selectedPaths.value?.toMutableSet() ?: mutableSetOf()
        val categoryFiles = cats[categoryIndex].files
        val allSelected = categoryFiles.all { current.contains(it.absolutePath) }
        if (allSelected) categoryFiles.forEach { current.remove(it.absolutePath) }
        else categoryFiles.forEach { current.add(it.absolutePath) }
        updateSelectionState(current)
    }

    fun clearSelection() {
        updateSelectionState(emptySet())
    }

    private fun updateSelectionState(newSet: Set<String>) {
        // 1. Calculate size first
        var size = 0L
        val categoriesCopy = _categories.value?.toList() ?: emptyList()
        categoriesCopy.forEach { cat ->
            val filesCopy = cat.files.toList()
            filesCopy.forEach { file ->
                if (newSet.contains(file.absolutePath)) {
                    size += file.length()
                }
            }
        }
        
        // 2. Update size FIRST (Synchronously)
        _selectionSize.value = size
        
        // 3. Update paths and count (This triggers the UI update which reads the size)
        _selectedPaths.value = newSet
        _selectionCount.value = newSet.size
    }

    fun getSelectedFiles(): List<FileModel> {
        val paths = _selectedPaths.value ?: return emptyList()
        val result = mutableListOf<FileModel>()
        _categories.value?.forEach { cat ->
            cat.files.forEach { file ->
                if (paths.contains(file.absolutePath)) result.add(FileModel(file))
            }
        }
        return result
    }
}
