package io.captain.tools.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import io.captain.tools.R
import io.captain.tools.data.repository.ApkRepository
import io.captain.tools.model.AppModel
import io.captain.tools.model.DebloatAppModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.nio.charset.Charset

class DebloaterViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ApkRepository()
    
    private val _debloatApps = MutableLiveData<List<DebloatAppModel>>()
    val debloatApps: LiveData<List<DebloatAppModel>> = _debloatApps

    private var currentSafetyFilterId: Int = R.id.chipAll
    private var currentTypeFilterId: Int = R.id.typeAll
    private var currentSearchQuery: String = ""
    private var allAppsCached: List<DebloatAppModel> = emptyList()

    private val _isLoading = MutableLiveData<Boolean>()
    val isLoading: LiveData<Boolean> = _isLoading

    private val _operationProgress = MutableLiveData<String>()
    val operationProgress: LiveData<String> = _operationProgress

    fun loadApps() {
        _isLoading.value = true
        repository.loadInstalledApps(getApplication(), object : ApkRepository.AppListCallback {
            override fun onResult(userApps: List<AppModel>, systemApps: List<AppModel>) {
                viewModelScope.launch {
                    val debloatData = loadDebloatJson()
                    allAppsCached = matchApps(systemApps, debloatData)
                    applyFilters()
                    _isLoading.postValue(false)
                }
            }

            override fun onError(e: Exception) {
                _isLoading.postValue(false)
            }
        })
    }

    fun setSearchQuery(query: String) {
        currentSearchQuery = query
        applyFilters()
    }

    fun setSafetyFilter(chipId: Int) {
        currentSafetyFilterId = chipId
        applyFilters()
    }

    fun setTypeFilter(chipId: Int) {
        currentTypeFilterId = chipId
        applyFilters()
    }

    private fun applyFilters() {
        val filtered = allAppsCached.filter { app ->
            val safetyMatch = when (currentSafetyFilterId) {
                R.id.chipSafe -> app.removal == "safe" || app.removal == "delete"
                R.id.chipCaution -> app.removal == "caution" || app.removal == "replace"
                R.id.chipUnsafe -> app.removal == "unsafe"
                else -> true
            }
            
            val typeMatch = when (currentTypeFilterId) {
                R.id.typeOEM -> app.type == "oem"
                R.id.typeGoogle -> app.type == "google"
                R.id.typeAOSP -> app.type == "aosp"
                R.id.typeCarrier -> app.type == "carrier"
                else -> true
            }

            val queryMatch = if (currentSearchQuery.isEmpty()) {
                true
            } else {
                app.label.contains(currentSearchQuery, ignoreCase = true) || 
                app.packageName.contains(currentSearchQuery, ignoreCase = true) ||
                (app.officialLabel?.contains(currentSearchQuery, ignoreCase = true) ?: false)
            }
            
            safetyMatch && typeMatch && queryMatch
        }
        _debloatApps.postValue(filtered)
    }




    private suspend fun loadDebloatJson(): Map<String, DebloatEntry> = withContext(Dispatchers.IO) {
        val map = mutableMapOf<String, DebloatEntry>()
        try {
            val inputStream = getApplication<Application>().assets.open("debloat_min.json")
            val size = inputStream.available()
            val buffer = ByteArray(size)
            inputStream.read(buffer)
            inputStream.close()
            val jsonString = String(buffer, Charset.forName("UTF-8"))
            val jsonArray = JSONArray(jsonString)
            
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val id = obj.getString("id")
                val removal = obj.optString("removal", "unknown")
                val description = obj.optString("description", "")
                val warning = obj.optString("warning", null)
                val officialLabel = obj.optString("label", null)
                val type = obj.optString("type", "misc")
                val suggestions = obj.optString("suggestions", null)
                
                val webLinks = mutableListOf<String>()
                val webArray = obj.optJSONArray("web")
                if (webArray != null) {
                    for (j in 0 until webArray.length()) {
                        webLinks.add(webArray.getString(j))
                    }
                }
                
                map[id] = DebloatEntry(id, removal, description, type, warning, officialLabel, webLinks, suggestions)
            }
        } catch (e: Exception) {
            io.captain.tools.util.ZLog.e("DebloaterViewModel: Failed to parse debloat rules", e)
        }
        map
    }

    private suspend fun matchApps(systemApps: List<AppModel>, debloatData: Map<String, DebloatEntry>): List<DebloatAppModel> = withContext(Dispatchers.Default) {
        val priority = mapOf("safe" to 0, "delete" to 0, "replace" to 1, "caution" to 2, "unsafe" to 3, "unknown" to 4)
        systemApps.map { app ->
            val entry = debloatData[app.packageName]
            DebloatAppModel(
                app = app,
                description = entry?.description,
                warning = entry?.warning,
                officialLabel = entry?.officialLabel,
                removal = entry?.removal ?: "unknown",
                type = entry?.type,
                webLinks = entry?.webLinks ?: emptyList(),
                suggestions = entry?.suggestions
            )
        }.sortedWith(compareBy({ priority[it.removal] ?: 4 }, { it.label.lowercase() }))
    }

    fun toggleSelection(pkgName: String) {
        val currentList = _debloatApps.value ?: return
        val newList = currentList.map {
            if (it.packageName == pkgName) it.copy(isSelected = !it.isSelected) else it
        }
        _debloatApps.value = newList
    }

    fun selectAll(removalType: String?) {
        val currentList = _debloatApps.value ?: return
        val newList = currentList.map {
            if (removalType == null || it.removal == removalType) it.copy(isSelected = true) else it
        }
        _debloatApps.value = newList
    }

    fun clearSelection() {
        val currentList = _debloatApps.value ?: return
        val newList = currentList.map { it.copy(isSelected = false) }
        _debloatApps.value = newList
    }

    fun batchDisable(apps: List<DebloatAppModel>, onComplete: (successCount: Int, failCount: Int) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            var success = 0
            var fail = 0
            val service = io.captain.tools.core.system.shizuku.ShizukuManager.service
            for (app in apps) {
                val ok = service?.setApplicationEnabled(app.packageName, 2, 0) == true
                if (ok) success++ else fail++
            }
            withContext(Dispatchers.Main) {
                onComplete(success, fail)
                loadApps()
            }
        }
    }

    fun batchEnable(apps: List<DebloatAppModel>, onComplete: (successCount: Int, failCount: Int) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            var success = 0
            var fail = 0
            val service = io.captain.tools.core.system.shizuku.ShizukuManager.service
            for (app in apps) {
                val ok = service?.setApplicationEnabled(app.packageName, 1, 0) == true
                if (ok) success++ else fail++
            }
            withContext(Dispatchers.Main) {
                onComplete(success, fail)
                loadApps()
            }
        }
    }

    fun batchUninstall(apps: List<DebloatAppModel>, onComplete: (successCount: Int, failCount: Int) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            var success = 0
            var fail = 0
            val service = io.captain.tools.core.system.shizuku.ShizukuManager.service
            for (app in apps) {
                val ok = service?.uninstallPackage(app.packageName, false, 0) == true
                if (ok) success++ else fail++
            }
            withContext(Dispatchers.Main) {
                onComplete(success, fail)
                loadApps()
            }
        }
    }

    private data class DebloatEntry(
        val id: String,
        val removal: String,
        val description: String,
        val type: String,
        val warning: String?,
        val officialLabel: String?,
        val webLinks: List<String>,
        val suggestions: String?
    )
}

