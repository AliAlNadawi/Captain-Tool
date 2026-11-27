package io.captain.tools.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.captain.tools.R
import io.captain.tools.ZApp
import io.captain.tools.core.system.AppBackupEngine
import io.captain.tools.data.repository.ApkRepository
import io.captain.tools.data.repository.FileRepository
import io.captain.tools.model.AppModel
import io.captain.tools.model.FileModel
import io.captain.tools.model.ProgressInfo
import io.captain.tools.util.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.HashSet

/**
 * ViewModel for Managing Applications Screen.
 * Fully modernized with Kotlin Coroutines and StateFlow.
 */
class AppsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ApkRepository()

    private val _userApps = MutableStateFlow<List<AppModel>>(emptyList())
    private val _systemApps = MutableStateFlow<List<AppModel>>(emptyList())

    private val _currentDisplayList = MutableStateFlow<List<AppModel>>(emptyList())
    val currentDisplayList: StateFlow<List<AppModel>> = _currentDisplayList.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableSharedFlow<String>()
    val errorMessage: SharedFlow<String> = _errorMessage.asSharedFlow()

    private val _extractionSuccess = MutableSharedFlow<Int>()
    val extractionSuccess: SharedFlow<Int> = _extractionSuccess.asSharedFlow()

    private val _operationProgress = MutableStateFlow<ProgressInfo?>(null)
    val operationProgress: StateFlow<ProgressInfo?> = _operationProgress.asStateFlow()

    private val _totalSizeInfo = MutableStateFlow("")
    val totalSizeInfo: StateFlow<String> = _totalSizeInfo.asStateFlow()

    private val _selectedSizeInfo = MutableStateFlow("")
    val selectedSizeInfo: StateFlow<String> = _selectedSizeInfo.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>()
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    val selectedPkgs: MutableSet<String> = HashSet()
    var isUserMode = true
        private set
    private var lastQuery = ""
    private var quickFilter = "NONE"
    private val advancedFilters: MutableSet<String> = HashSet()

    private var filterJob: Job? = null

    fun setOperationProgress(progress: ProgressInfo?) {
        _operationProgress.value = progress
    }

    fun updateSelectedSize() {
        viewModelScope.launch(Dispatchers.Default) {
            var total = 0L
            val count = selectedPkgs.size
            val user = _userApps.value
            val sys = _systemApps.value

            val selected = mutableListOf<AppModel>()
            for (a in user) {
                if (selectedPkgs.contains(a.info.packageName)) selected.add(a)
            }
            for (a in sys) {
                if (selectedPkgs.contains(a.info.packageName)) selected.add(a)
            }

            for (app in selected) {
                total += File(app.info.sourceDir).length()
            }

            val summary = getApplication<Application>().getString(
                R.string.apps_selected_summary,
                count,
                total.formatSize()
            )
            _selectedSizeInfo.value = summary
        }
    }

    fun loadDetails(app: AppModel, onDone: Runnable) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val f = File(app.info.sourceDir)
                app.rawSize = f.length()
                app.size = app.rawSize.formatSize()

                val pi = getApplication<Application>().packageManager.getPackageInfo(app.info.packageName, 0)
                app.version = "V" + pi.versionName
                app.installTime = pi.firstInstallTime

                val splits = app.info.splitSourceDirs
                app.isSplit = !splits.isNullOrEmpty()
            } catch (ignored: Exception) {
            }
            withContext(Dispatchers.Main) {
                onDone.run()
            }
        }
    }

    fun zipSelected(targetDir: File, zipName: String) {
        val selected = getSelectedApps()
        if (selected.isEmpty()) return

        _isLoading.value = true
        val zipFile = File(targetDir, if (zipName.endsWith(".zip")) zipName else "$zipName.zip")

        val files = selected.map { FileModel(File(it.info.sourceDir)) }

        FileRepository().compressItems(
            files,
            zipFile,
            "ZIP",
            3,
            0,
            "None",
            null,
            0L,
            false,
            false,
            false,
            object : FileRepository.FileOperationCallback {
                override fun onProgress(c: Long, t: Long, name: String) {
                    _operationProgress.value = ProgressInfo(c, t, name)
                }

                override fun onSuccess(count: Int) {
                    viewModelScope.launch {
                        _isLoading.value = false
                        _extractionSuccess.emit(count)
                        _toastMessage.emit(getApplication<Application>().getString(R.string.zip_success_fmt, zipFile.name))
                        _operationProgress.value = null
                        selectedPkgs.clear()
                    }
                }

                override fun onFailure(e: Exception) {
                    viewModelScope.launch {
                        _isLoading.value = false
                        _errorMessage.emit(getApplication<Application>().getString(R.string.zip_failed_fmt, e.message ?: ""))
                        _operationProgress.value = null
                    }
                }
            }
        )
    }

    fun loadApps() {
        viewModelScope.launch {
            // 1. Instant Feedback: Use cache immediately
            val cachedUser = ZApp.getCachedUserApps()
            val cachedSys = ZApp.getCachedSystemApps()

            val hasCache = !cachedUser.isNullOrEmpty() || !cachedSys.isNullOrEmpty()
            if (hasCache) {
                _userApps.value = cachedUser ?: emptyList()
                _systemApps.value = cachedSys ?: emptyList()
                applyFilter(lastQuery, isUserMode)
            }

            _isLoading.value = true

            repository.loadInstalledApps(getApplication(), object : ApkRepository.AppListCallback {
                override fun onResult(user: List<AppModel>, system: List<AppModel>) {
                    viewModelScope.launch {
                        _isLoading.value = false

                        val currentUser = _userApps.value
                        val currentSys = _systemApps.value

                        val userChanged = !areListsIdentical(currentUser, user)
                        val sysChanged = !areListsIdentical(currentSys, system)

                        if (userChanged) _userApps.value = user
                        if (sysChanged) _systemApps.value = system

                        if (userChanged || sysChanged || _currentDisplayList.value.isEmpty()) {
                            updateDisplayList(user, system, lastQuery, isUserMode)
                        }
                    }
                }

                private fun areListsIdentical(list1: List<AppModel>?, list2: List<AppModel>?): Boolean {
                    if (list1 === list2) return true
                    if (list1 == null || list2 == null) return false
                    if (list1.size != list2.size) return false

                    for (i in list1.indices) {
                        val a = list1[i]
                        val b = list2[i]
                        if (a.info.packageName != b.info.packageName || a.label != b.label) {
                            return false
                        }
                    }
                    return true
                }

                override fun onError(e: Exception) {
                    viewModelScope.launch {
                        _isLoading.value = false
                        _errorMessage.emit(getApplication<Application>().getString(R.string.refresh_failed_fmt, e.message ?: ""))
                    }
                }
            })
        }
    }

    fun updateDisplayList(
        user: List<AppModel> = _userApps.value,
        system: List<AppModel> = _systemApps.value,
        query: String = lastQuery,
        userMode: Boolean = isUserMode
    ) {
        filterJob?.cancel()
        filterJob = viewModelScope.launch(Dispatchers.Default) {
            val source = if (userMode) user else system
            val q = query.lowercase().trim()
            val result = mutableListOf<AppModel>()

            for (app in source) {
                val matchesQuery = q.isEmpty() ||
                        app.label.lowercase().contains(q) ||
                        app.info.packageName.lowercase().contains(q)

                var matchesQuickFilter = true
                when (quickFilter) {
                    "RUNNING" -> matchesQuickFilter = app.isRunning
                    "64BIT" -> matchesQuickFilter = app.architecture.contains("64")
                    "SPLIT" -> matchesQuickFilter = app.isSplit
                    "LARGE" -> matchesQuickFilter = app.rawSize > 100 * 1024 * 1024
                }

                var matchesAdvanced = true
                if (advancedFilters.isNotEmpty()) {
                    if (advancedFilters.contains("RUNNING") && !app.isRunning) matchesAdvanced = false
                    if (advancedFilters.contains("64BIT") && !app.architecture.contains("64")) matchesAdvanced = false
                    if (advancedFilters.contains("SPLIT") && !app.isSplit) matchesAdvanced = false
                    if (advancedFilters.contains("FROZEN") && !app.isFrozen) matchesAdvanced = false
                    if (advancedFilters.contains("DEBUG") && !app.isDebuggable) matchesAdvanced = false
                }

                if (matchesQuery && matchesQuickFilter && matchesAdvanced) {
                    result.add(app)
                }
            }
            _currentDisplayList.value = result
        }
    }

    fun setQuickFilter(filter: String) {
        this.quickFilter = filter
        updateDisplayList()
    }

    fun setAdvancedFilters(filters: Set<String>) {
        this.advancedFilters.clear()
        this.advancedFilters.addAll(filters)
        updateDisplayList()
    }

    fun setMode(userMode: Boolean) {
        this.isUserMode = userMode
        applyFilter(lastQuery, userMode)
    }

    fun setQuery(query: String) {
        this.lastQuery = query
        applyFilter(query, isUserMode)
    }

    private fun applyFilter(query: String, userMode: Boolean) {
        updateDisplayList(query = query, userMode = userMode)
    }

    fun toggleSelection(pkg: String) {
        if (selectedPkgs.contains(pkg)) selectedPkgs.remove(pkg)
        else selectedPkgs.add(pkg)
    }

    fun extractApps(apps: List<AppModel>, targetDir: File) {
        if (apps.isEmpty()) return

        _isLoading.value = true
        repository.extractApps(apps, targetDir, object : ApkRepository.ApkOperationCallback {
            override fun onProgress(c: Long, t: Long, name: String) {
                _operationProgress.value = ProgressInfo(c, t, name)
            }

            override fun onSuccess(count: Int) {
                viewModelScope.launch {
                    _isLoading.value = false
                    _extractionSuccess.emit(count)
                    _operationProgress.value = null
                }
            }

            override fun onFailure(e: Exception) {
                viewModelScope.launch {
                    _isLoading.value = false
                    _errorMessage.emit(getApplication<Application>().getString(R.string.extraction_failed_fmt, e.message ?: ""))
                    _operationProgress.value = null
                }
            }
        })
    }

    fun extractSelected(targetDir: File) {
        val selected = getSelectedApps()
        extractApps(selected, targetDir)
        selectedPkgs.clear()
    }

    fun getSelectedApps(): List<AppModel> {
        val selected = mutableListOf<AppModel>()
        val user = _userApps.value
        val sys = _systemApps.value
        for (a in user) if (selectedPkgs.contains(a.info.packageName)) selected.add(a)
        for (a in sys) if (selectedPkgs.contains(a.info.packageName)) selected.add(a)
        return selected
    }

    fun getTotalSelectedSize(): Long {
        var total = 0L
        for (app in getSelectedApps()) {
            total += File(app.info.sourceDir).length()
        }
        return total
    }

    fun clearSelection() {
        selectedPkgs.clear()
    }

    fun backupSelected(targetDir: File, password: String, includeData: Boolean) {
        val selected = getSelectedApps()
        if (selected.isEmpty()) return

        _isLoading.value = true
        val total = selected.size
        var successCount = 0

        viewModelScope.launch(Dispatchers.IO) {
            for (i in selected.indices) {
                val app = selected[i]
                val current = i + 1

                AppBackupEngine.backupApp(
                    getApplication(),
                    app,
                    targetDir,
                    password,
                    includeData,
                    object : AppBackupEngine.BackupListener {
                        override fun onProgress(c: Long, t: Long, msg: String) {
                            _operationProgress.value = ProgressInfo(current.toLong(), total.toLong(), "${app.label}: $msg")
                        }

                        override fun onSuccess(backupFile: File) {
                            successCount++
                            if (current == total) {
                                viewModelScope.launch {
                                    _isLoading.value = false
                                    _extractionSuccess.emit(successCount)
                                    _operationProgress.value = null
                                    selectedPkgs.clear()
                                }
                            }
                        }

                        override fun onFailure(e: Exception) {
                            if (current == total) {
                                viewModelScope.launch {
                                    _isLoading.value = false
                                    _errorMessage.emit(e.message ?: "Backup failed")
                                    _operationProgress.value = null
                                }
                            }
                        }
                    }
                )
            }
        }
    }
}
