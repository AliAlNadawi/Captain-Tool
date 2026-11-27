package io.captain.tools.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import io.captain.tools.model.FileModel
import java.io.File

class ApkViewModel(application: Application) : AndroidViewModel(application) {

    private val _apks = MutableLiveData<List<FileModel>>(emptyList())
    val apks: LiveData<List<FileModel>> = _apks

    private val _selectedPaths = MutableLiveData<Set<String>>(emptySet())
    val selectedPaths: LiveData<Set<String>> = _selectedPaths

    private val _selectionCount = MutableLiveData<Int>(0)
    val selectionCount: LiveData<Int> = _selectionCount

    private val _selectionSize = MutableLiveData<Long>(0L)
    val selectionSize: LiveData<Long> = _selectionSize

    private val _isLoading = MutableLiveData<Boolean>(false)
    val isLoading: LiveData<Boolean> = _isLoading

    companion object {
        private var cachedApks: List<FileModel>? = null
        fun clearCache() { cachedApks = null }
    }

    fun hasCache(): Boolean = cachedApks != null
    fun getCache(): List<FileModel>? = cachedApks

    fun addApk(file: File) {
        val currentList = _apks.value?.toMutableList() ?: mutableListOf()
        if (currentList.none { it.path == file.absolutePath }) {
            currentList.add(FileModel(file))
            _apks.postValue(currentList)
            cachedApks = currentList
        }
    }

    fun addApks(files: List<File>) {
        val currentList = _apks.value?.toMutableList() ?: mutableListOf()
        var changed = false
        files.forEach { file ->
            if (currentList.none { it.path == file.absolutePath }) {
                currentList.add(FileModel(file))
                changed = true
            }
        }
        if (changed) {
            _apks.postValue(currentList)
            cachedApks = currentList
        }
    }

    fun setApks(list: List<FileModel>) {
        _apks.postValue(list)
        cachedApks = list
    }

    fun removeFiles(pathsToRemove: Set<String>) {
        if (pathsToRemove.isEmpty()) return
        val currentList = _apks.value?.filter { !pathsToRemove.contains(it.path) } ?: emptyList()
        setApks(currentList)
        clearSelection()
    }

    fun clearList() {
        _apks.postValue(emptyList())
        cachedApks = null
    }

    fun toggleSelection(path: String) {
        val current = _selectedPaths.value?.toMutableSet() ?: mutableSetOf()
        if (current.contains(path)) current.remove(path) else current.add(path)
        updateSelectionState(current)
    }

    fun selectAll() {
        val currentList = _apks.value ?: return
        val currentSet = _selectedPaths.value?.toMutableSet() ?: mutableSetOf()
        val allSelected = currentList.all { currentSet.contains(it.path) }
        if (allSelected) currentList.forEach { currentSet.remove(it.path) }
        else currentList.forEach { currentSet.add(it.path) }
        updateSelectionState(currentSet)
    }

    fun clearSelection() {
        updateSelectionState(emptySet())
    }

    private fun updateSelectionState(newSet: Set<String>) {
        // 1. Calculate size first
        var size = 0L
        _apks.value?.forEach { apk ->
            if (newSet.contains(apk.path)) {
                size += apk.size
            }
        }
        
        // 2. Update size FIRST
        _selectionSize.value = size
        
        // 3. Update paths and count
        _selectedPaths.value = newSet
        _selectionCount.value = newSet.size
    }

    fun getSelectedFiles(): List<FileModel> {
        val paths = _selectedPaths.value ?: return emptyList()
        return _apks.value?.filter { paths.contains(it.path) } ?: emptyList()
    }
}
