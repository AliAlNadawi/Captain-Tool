package io.captain.tools.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.captain.tools.data.repository.ArscRepository
import io.captain.tools.model.ArscConfig
import io.captain.tools.model.ArscEntry
import io.captain.tools.model.ArscPackage
import io.captain.tools.util.ZLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.ArrayDeque
import javax.inject.Inject

/**
 * ArscViewModel — مصدر الحقيقة الوحيد لمحرر ARSC.
 *
 * يتولى:
 * - إدارة حالة التحميل والبيانات عبر StateFlow + LiveData (Java interop)
 * - نظام Undo / Redo متكامل
 * - إدارة النصوص المعدّلة (modifiedStrings)
 * - منطق التعديل والحفظ والبناء
 */
@HiltViewModel
class ArscViewModel @Inject constructor(
    private val arscRepository: ArscRepository
) : ViewModel() {

    // ─────────────────────────────────────────────
    //  حالة التحميل
    // ─────────────────────────────────────────────
    sealed class LoadState {
        object Idle : LoadState()
        object Loading : LoadState()
        data class Success(
            val packageName: String,
            val packages: List<ArscPackage>,
            val stringPool: List<String>
        ) : LoadState()
        data class Error(val message: String) : LoadState()
    }

    private val _loadState = MutableStateFlow<LoadState>(LoadState.Idle)
    val loadState: StateFlow<LoadState> = _loadState.asStateFlow()
    // LiveData wrapper لـ Java
    val loadStateLive: LiveData<LoadState> = _loadState.asLiveData()

    // ─────────────────────────────────────────────
    //  حالة الحفظ
    // ─────────────────────────────────────────────
    sealed class SaveState {
        object Idle : SaveState()
        object Saving : SaveState()
        data class Success(val outputPath: String) : SaveState()
        data class Error(val message: String) : SaveState()
    }

    private val _saveState = MutableStateFlow<SaveState>(SaveState.Idle)
    val saveState: StateFlow<SaveState> = _saveState.asStateFlow()
    // LiveData wrapper لـ Java
    val saveStateLive: LiveData<SaveState> = _saveState.asLiveData()

    // ─────────────────────────────────────────────
    //  حالة التعديل
    // ─────────────────────────────────────────────
    private val _isModified = MutableStateFlow(false)
    val isModified: StateFlow<Boolean> = _isModified.asStateFlow()
    val isModifiedLive: LiveData<Boolean> = _isModified.asLiveData()

    // ─────────────────────────────────────────────
    //  نظام Undo / Redo
    // ─────────────────────────────────────────────
    data class EditAction(
        val entry: ArscEntry,
        val oldValue: String?,
        val oldRawType: Int,
        val oldRawValue: Int,
        val newValue: String?,
        val newRawType: Int,
        val newRawValue: Int
    )

    private val undoStack = ArrayDeque<EditAction>()
    private val redoStack = ArrayDeque<EditAction>()

    private val _undoAvailable = MutableLiveData(false)
    val undoAvailable: LiveData<Boolean> = _undoAvailable

    private val _redoAvailable = MutableLiveData(false)
    val redoAvailable: LiveData<Boolean> = _redoAvailable

    // ─────────────────────────────────────────────
    //  أحداث UI (Toast / EntryChanged) — عبر SharedFlow
    // ─────────────────────────────────────────────
    sealed class UiEvent {
        data class ShowToast(val message: String) : UiEvent()
        data class EntryChanged(val entry: ArscEntry) : UiEvent()
    }

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    // LiveData للـ toast (بسيط لـ Java)
    private val _toastEvent = MutableLiveData<String?>()
    val toastEvent: LiveData<String?> = _toastEvent

    private val _entryChangedEvent = MutableLiveData<ArscEntry?>()
    val entryChangedEvent: LiveData<ArscEntry?> = _entryChangedEvent

    // ─────────────────────────────────────────────
    //  النصوص المعدّلة (مصدر الحقيقة الوحيد)
    // ─────────────────────────────────────────────
    val modifiedStrings: MutableMap<Int, String> = mutableMapOf()

    // ─────────────────────────────────────────────
    //  مسارات الملف
    // ─────────────────────────────────────────────
    private var filePath: String = ""
    private var originalPath: String? = null
    private var arscData: ByteArray = ByteArray(0)

    // ─────────────────────────────────────────────
    //  تحميل البيانات
    // ─────────────────────────────────────────────
    fun load(filePath: String, originalPath: String?) {
        this.filePath = filePath
        this.originalPath = originalPath
        if (_loadState.value is LoadState.Loading) return

        viewModelScope.launch {
            _loadState.value = LoadState.Loading
            try {
                withContext(Dispatchers.IO) {
                    arscRepository.openNative(filePath)
                    arscData = arscRepository.readFileBytes(filePath)
                }
                val pkgs  = withContext(Dispatchers.IO) { arscRepository.parseArscBinary(arscData) }
                val pool  = withContext(Dispatchers.IO) { arscRepository.parseStringPool(arscData) }
                val name  = pkgs.firstOrNull()?.name ?: ""
                _loadState.value = LoadState.Success(name, pkgs, pool)
                ZLog.d("ArscVM: Loaded — ${pkgs.size} pkgs, ${pool.size} strings")
            } catch (e: Exception) {
                ZLog.e("ArscVM: Load failed", e)
                _loadState.value = LoadState.Error(e.message ?: "Unknown error")
            }
        }
    }

    // ─────────────────────────────────────────────
    //  تعديل قيمة Entry
    // ─────────────────────────────────────────────
    fun updateEntry(entry: ArscEntry, newRawValue: String): Boolean {
        return try {
            val oldValue    = entry.value
            val oldRawType  = entry.rawDataType
            val oldRawValue = entry.rawDataValue

            val success = applyValueToEntry(entry, newRawValue)
            if (success) {
                val action = EditAction(
                    entry, oldValue, oldRawType, oldRawValue,
                    entry.value, entry.rawDataType, entry.rawDataValue
                )
                undoStack.push(action)
                redoStack.clear()
                _undoAvailable.postValue(true)
                _redoAvailable.postValue(false)
                _isModified.value = true
                _entryChangedEvent.postValue(entry)
                ZLog.d("ArscVM: Updated ${entry.name} → $newRawValue")
            }
            success
        } catch (e: Exception) {
            ZLog.e("ArscVM: Update failed for ${entry.name}", e)
            _toastEvent.postValue("Invalid value: ${e.message}")
            false
        }
    }

    /** بعد قراءة حدث Toast — امسحه لمنع الإعادة عند rotation */
    fun clearToastEvent() { _toastEvent.value = null }

    /** بعد قراءة حدث EntryChanged — امسحه */
    fun clearEntryChangedEvent() { _entryChangedEvent.value = null }

    fun updateStringPoolEntry(index: Int, newText: String) {
        modifiedStrings[index] = newText
        _isModified.value = true
    }

    // ─────────────────────────────────────────────
    //  Undo / Redo
    // ─────────────────────────────────────────────
    fun undo() {
        val action = undoStack.pollFirst() ?: return
        revertEntry(action.entry, action.oldValue, action.oldRawType, action.oldRawValue)
        redoStack.push(action)
        _undoAvailable.postValue(undoStack.isNotEmpty())
        _redoAvailable.postValue(true)
        _isModified.value = undoStack.isNotEmpty() || modifiedStrings.isNotEmpty()
        _entryChangedEvent.postValue(action.entry)
    }

    fun redo() {
        val action = redoStack.pollFirst() ?: return
        revertEntry(action.entry, action.newValue, action.newRawType, action.newRawValue)
        undoStack.push(action)
        _undoAvailable.postValue(true)
        _redoAvailable.postValue(redoStack.isNotEmpty())
        _isModified.value = true
        _entryChangedEvent.postValue(action.entry)
    }

    private fun revertEntry(entry: ArscEntry, value: String?, rawType: Int, rawValue: Int) {
        entry.value        = value
        entry.rawDataType  = rawType
        entry.rawDataValue = rawValue
        if (rawType == 0x03) modifiedStrings[rawValue] = value ?: ""
    }

    // ─────────────────────────────────────────────
    //  حفظ
    // ─────────────────────────────────────────────
    fun save(packages: List<ArscPackage>, finishAfter: Boolean, onFinish: (Boolean) -> Unit) {
        if (_saveState.value is SaveState.Saving) return
        _saveState.value = SaveState.Saving

        viewModelScope.launch {
            try {
                val rebuilt = withContext(Dispatchers.IO) {
                    arscRepository.rebuildArsc(arscData, modifiedStrings, packages)
                }
                val outPath = withContext(Dispatchers.IO) {
                    arscRepository.writeRebuiltArsc(rebuilt, filePath, originalPath)
                }
                _saveState.value = SaveState.Success(outPath)
                _isModified.value = false
                ZLog.d("ArscVM: Saved to $outPath")
                onFinish(finishAfter)
            } catch (e: Exception) {
                ZLog.e("ArscVM: Save failed", e)
                _saveState.value = SaveState.Error(e.message ?: "Save failed")
            }
        }
    }

    fun resetSaveState() { _saveState.value = SaveState.Idle }

    // ─────────────────────────────────────────────
    //  منطق التعديل الداخلي
    // ─────────────────────────────────────────────
    private fun applyValueToEntry(entry: ArscEntry, s: String): Boolean {
        val clean = s.ifEmpty { "" }
        return when (entry.rawDataType) {
            0x03 -> { modifiedStrings[entry.rawDataValue] = clean; entry.value = clean; true }
            0x10 -> { entry.rawDataValue = clean.toInt(); entry.value = clean; true }
            0x11 -> { entry.rawDataValue = java.lang.Long.parseLong(clean.removePrefix("0x"), 16).toInt(); entry.value = clean; true }
            0x12 -> { entry.rawDataValue = if (clean.equals("true", ignoreCase = true) || clean == "1") 1 else 0; entry.value = if (entry.rawDataValue == 1) "true" else "false"; true }
            0x1C, 0x1D -> { entry.rawDataValue = android.graphics.Color.parseColor(clean); entry.value = clean; true }
            else -> {
                entry.rawDataValue = if (clean.startsWith("0x"))
                    java.lang.Long.parseLong(clean.substring(2), 16).toInt()
                else clean.toInt()
                entry.value = clean; true
            }
        }
    }

    // ─────────────────────────────────────────────
    //  عداد الاستخدام المشترك
    // ─────────────────────────────────────────────
    fun countSharedUsage(entry: ArscEntry, packages: List<ArscPackage>): Int {
        if (entry.rawDataType != 0x03) return 1
        var count = 0
        for (p in packages) for (t in p.types.values) for (c in t.configs)
            for (e in c.entries) if (e.rawDataType == 0x03 && e.rawDataValue == entry.rawDataValue) count++
        return count
    }

    // ─────────────────────────────────────────────
    //  Cleanup
    // ─────────────────────────────────────────────
    override fun onCleared() {
        super.onCleared()
        arscRepository.closeNative()
    }
}
