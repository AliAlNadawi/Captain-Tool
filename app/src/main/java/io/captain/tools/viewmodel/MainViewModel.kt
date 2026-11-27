package io.captain.tools.viewmodel

import android.app.Application
import android.os.Environment
import android.os.StatFs
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.captain.tools.util.Config
import io.captain.tools.util.FormatterUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(application: Application) : AndroidViewModel(application) {

    private val config = Config(application)

    private val _storageInfo = MutableLiveData<StorageInfo>()
    val storageInfo: LiveData<StorageInfo> = _storageInfo

    private val _toolbarPath = MutableLiveData<String>()
    val toolbarPath: LiveData<String> = _toolbarPath

    private val _fileDetails = MutableLiveData<String>()
    val fileDetails: LiveData<String> = _fileDetails

    private val _selectionCount = MutableLiveData<Int>(0)
    val selectionCount: LiveData<Int> = _selectionCount



    // Reactive event stream for directory changes
    private val _directoryChangedEvent = MutableSharedFlow<String>()
    val directoryChangedEvent = _directoryChangedEvent.asSharedFlow()

    fun notifyDirectoryChanged(path: String) {
        viewModelScope.launch {
            _directoryChangedEvent.emit(path)
        }
    }

    // Mapping of temp extracted file path to its source parent ZIP path and entry name
    // Map<TempFilePath, Pair<ParentZipPath, EntryName>>

    data class StorageInfo(
        val percentage: Int,
        val freeStr: String,
        val totalStr: String
    )

    fun updateStorageInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val internal = Environment.getExternalStorageDirectory()
                val stat = StatFs(internal.path)
                val totalBytes = stat.totalBytes
                val freeBytes = stat.availableBytes
                val usedBytes = totalBytes - freeBytes

                val percent = if (totalBytes > 0) ((usedBytes * 100) / totalBytes).toInt() else 0
                val freeStr = FormatterUtils.formatFileSize(freeBytes)
                val totalStr = FormatterUtils.formatFileSize(totalBytes)

                // Only update if data has actually changed (Optimization)
                val current = _storageInfo.value
                if (current == null || current.percentage != percent || current.freeStr != freeStr) {
                    _storageInfo.postValue(StorageInfo(percent, freeStr, totalStr))
                }
            } catch (e: Exception) {
                // Silently handle stat errors
            }
        }
    }

    fun updateToolbar(path: String, folders: Int, files: Int, selected: Int = 0) {
        _toolbarPath.value = path
        _fileDetails.value = "Folders: $folders  Files: $files"
        _selectionCount.value = selected
    }

    fun isPathSaved(path: String, isLeft: Boolean): Boolean {
        val saved = if (isLeft) config.startPathLeft else config.startPathRight
        return path == saved
    }

    fun toggleStartPath(path: String, isLeft: Boolean) {
        if (isPathSaved(path, isLeft)) {
            if (isLeft) config.startPathLeft = null else config.startPathRight = null
        } else {
            if (isLeft) config.startPathLeft = path else config.startPathRight = path
        }
    }

    fun getStartPath(isLeft: Boolean): String? {
        return if (isLeft) config.startPathLeft else config.startPathRight
    }
}
