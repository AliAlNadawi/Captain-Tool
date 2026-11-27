package io.captain.tools.viewmodel

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.util.ArrayDeque
import javax.inject.Inject

/**
 * QuickEditViewModel — يحتفظ بحالة أداة التعديل السريع للمانفست عند دوران الشاشة أو تغير التهيئة.
 */
@HiltViewModel
class QuickEditViewModel @Inject constructor() : ViewModel() {

    var currentPackageName: String = ""
    var currentAppName: String = ""
    var currentResourceKey: String = ""
    var currentVersionName: String = ""
    var currentVersionCode: String = ""
    var currentMinSdk: String = "21"
    
    var isRemoveAdsEnabled: Boolean = false
    var allPermissions: List<String> = emptyList()
    val removedPermissions = mutableSetOf<String>()
    val permUndoStack = ArrayDeque<String>()

    var originalXml: String? = null
    var isLabelRef: Boolean = false
    var labelResId: Int = 0
    var labelResPath: List<Int> = emptyList()

    var cachedArscFile: File? = null
    var isDataLoaded: Boolean = false
}
