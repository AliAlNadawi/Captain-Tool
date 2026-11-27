package io.captain.tools.ui.editor.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import io.captain.tools.ui.editor.engine.CaptainSyntaxHub
import io.captain.tools.ui.editor.model.EditorTabModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val syntaxHub = CaptainSyntaxHub(application)
    
    fun getSyntaxHub() = syntaxHub

    private val _openTabs = MutableStateFlow<List<EditorTabModel>>(emptyList())
    val openTabs: StateFlow<List<EditorTabModel>> = _openTabs.asStateFlow()

    private val _activeTabId = MutableStateFlow<String?>(null)
    val activeTabId: StateFlow<String?> = _activeTabId.asStateFlow()

    private val _isRtlMode = MutableStateFlow(false)
    val isRtlMode: StateFlow<Boolean> = _isRtlMode.asStateFlow()

    private val _selectedFont = MutableStateFlow("mono")
    val selectedFont: StateFlow<String> = _selectedFont.asStateFlow()

    private val contentCache = mutableMapOf<String, String>()
    private val initialContentCache = mutableMapOf<String, String>()

    fun getTab(tabId: String): EditorTabModel? {
        return _openTabs.value.find { it.id == tabId }
    }

    fun getContent(tabId: String): String? {
        return contentCache[tabId]
    }

    fun setInitialContent(tabId: String, content: String) {
        initialContentCache[tabId] = content
        if (!contentCache.containsKey(tabId)) {
            contentCache[tabId] = content
        }
    }

    fun updateContent(tabId: String, content: String) {
        contentCache[tabId] = content
        val current = _openTabs.value.toMutableList()
        val index = current.indexOfFirst { it.id == tabId }
        if (index != -1) {
            val tab = current[index]
            val isModified = content != initialContentCache[tabId]
            if (tab.isModified != isModified) {
                current[index] = tab.copy(isModified = isModified)
                _openTabs.value = current
            }
        }
    }

    fun addTab(file: File, originalPath: String? = null): EditorTabModel {
        val existing = _openTabs.value.find { it.file.absolutePath == file.absolutePath }
        if (existing != null) {
            _activeTabId.value = existing.id
            return existing
        }

        val tab = EditorTabModel(
            id = "tab_${System.currentTimeMillis()}_${file.name}",
            file = file,
            originalPath = originalPath ?: file.absolutePath,
            isModified = false
        )

        _openTabs.value = _openTabs.value + tab
        _activeTabId.value = tab.id
        return tab
    }

    fun setActiveTab(tabId: String) {
        _activeTabId.value = tabId
    }

    fun removeTab(tabId: String) {
        val current = _openTabs.value.toMutableList()
        val index = current.indexOfFirst { it.id == tabId }
        if (index != -1) {
            current.removeAt(index)
            contentCache.remove(tabId)
            initialContentCache.remove(tabId)
            _openTabs.value = current

            if (_activeTabId.value == tabId) {
                _activeTabId.value = if (current.isNotEmpty()) {
                    val nextIndex = if (index >= current.size) current.size - 1 else index
                    current[nextIndex].id
                } else {
                    null
                }
            }
        }
    }

    fun updateTabFile(tabId: String, newFile: File) {
        val current = _openTabs.value.toMutableList()
        val index = current.indexOfFirst { it.id == tabId }
        if (index != -1) {
            val tab = current[index]
            current[index] = tab.copy(file = newFile, isModified = false)
            _openTabs.value = current
            val content = contentCache[tabId]
            if (content != null) {
                initialContentCache[tabId] = content
            }
        }
    }

    fun toggleRtlMode() {
        _isRtlMode.value = !_isRtlMode.value
    }

    fun setFont(fontId: String) {
        _selectedFont.value = fontId
    }

    fun removeAll() {
        _openTabs.value = emptyList()
        _activeTabId.value = null
        contentCache.clear()
        initialContentCache.clear()
    }

    fun removeOthers(keepTabId: String) {
        val keepTab = getTab(keepTabId)
        if (keepTab != null) {
            _openTabs.value = listOf(keepTab)
            _activeTabId.value = keepTabId
            val keepContent = contentCache[keepTabId]
            val keepInitial = initialContentCache[keepTabId]
            contentCache.clear()
            initialContentCache.clear()
            if (keepContent != null) contentCache[keepTabId] = keepContent
            if (keepInitial != null) initialContentCache[keepTabId] = keepInitial
        }
    }

    fun hasUnsavedChanges(): Boolean {
        return _openTabs.value.any { it.isModified }
    }
}
