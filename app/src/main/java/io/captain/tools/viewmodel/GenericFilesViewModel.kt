package io.captain.tools.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import io.captain.tools.model.FileModel
import java.io.File

class GenericFilesViewModel(application: Application) : AndroidViewModel(application) {

    private val _files = MutableLiveData<List<FileModel>>(emptyList())
    val files: LiveData<List<FileModel>> = _files

    private val _selectedPaths = MutableLiveData<Set<String>>(emptySet())
    val selectedPaths: LiveData<Set<String>> = _selectedPaths

    private val _selectionCount = MutableLiveData<Int>(0)
    val selectionCount: LiveData<Int> = _selectionCount

    private val _selectionSize = MutableLiveData<Long>(0L)
    val selectionSize: LiveData<Long> = _selectionSize

    private val cache = mutableMapOf<String, List<FileModel>>()

    fun hasCache(key: String): Boolean = cache.containsKey(key)
    fun getCache(key: String): List<FileModel>? = cache[key]

    fun addFile(file: File, key: String) {
        val currentList = _files.value?.toMutableList() ?: mutableListOf()
        if (currentList.none { it.path == file.absolutePath }) {
            currentList.add(FileModel(file))
            _files.postValue(currentList)
            cache[key] = currentList
        }
    }

    fun setFiles(list: List<FileModel>, key: String) {
        _files.postValue(list)
        cache[key] = list
    }

    fun removeFiles(pathsToRemove: Set<String>, key: String) {
        if (pathsToRemove.isEmpty()) return
        val currentList = _files.value?.filter { !pathsToRemove.contains(it.path) } ?: emptyList()
        setFiles(currentList, key)
        clearSelection()
    }

    fun clearList(key: String) {
        _files.postValue(emptyList())
        cache.remove(key)
    }

    fun toggleSelection(path: String) {
        val current = _selectedPaths.value?.toMutableSet() ?: mutableSetOf()
        if (current.contains(path)) current.remove(path) else current.add(path)
        updateSelectionState(current)
    }

    fun selectAll() {
        val currentList = _files.value ?: return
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
        _files.value?.forEach { file ->
            if (newSet.contains(file.path)) {
                size += file.size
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
        return _files.value?.filter { paths.contains(it.path) } ?: emptyList()
    }
}
