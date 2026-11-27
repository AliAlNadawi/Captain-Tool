package io.captain.tools.ui.studio

import android.app.Application
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import io.captain.tools.model.FileModel
import io.captain.tools.util.ZLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    data class AlbumSummary(
        val name: String,
        val count: Int
    )

    enum class SortMode {
        NEWEST, OLDEST, LARGEST, SMALLEST, NAME_ASC
    }

    enum class MediaType {
        ALL, IMAGES, VIDEOS
    }

    private var allImagesRaw: List<FileModel> = emptyList()
    private var allVideosRaw: List<FileModel> = emptyList()

    private val _images = MutableLiveData<List<FileModel>>()
    val images: LiveData<List<FileModel>> = _images

    private val _videos = MutableLiveData<List<FileModel>>()
    val videos: LiveData<List<FileModel>> = _videos

    private val _imageAlbums = MutableLiveData<List<AlbumSummary>>(emptyList())
    val imageAlbums: LiveData<List<AlbumSummary>> = _imageAlbums

    private val _videoAlbums = MutableLiveData<List<AlbumSummary>>(emptyList())
    val videoAlbums: LiveData<List<AlbumSummary>> = _videoAlbums

    private val _selectedImageAlbum = MutableLiveData<String?>(null)
    val selectedImageAlbum: LiveData<String?> = _selectedImageAlbum

    private val _selectedVideoAlbum = MutableLiveData<String?>(null)
    val selectedVideoAlbum: LiveData<String?> = _selectedVideoAlbum

    private val _isLoading = MutableLiveData<Boolean>()
    val isLoading: LiveData<Boolean> = _isLoading

    private var currentSortMode = SortMode.NEWEST
    private var currentSearchQuery: String = ""

    private val selectedPaths = MutableLiveData<Set<String>>(emptySet())
    val selectedPathsLiveData: LiveData<Set<String>> = selectedPaths

    private val _selectionCount = MutableLiveData<Int>(0)
    val selectionCount: LiveData<Int> = _selectionCount

    private var mediaObserver: ContentObserver? = null
    private var debounceReloadJob: Job? = null

    init {
        setupContentObserver()
    }

    private fun setupContentObserver() {
        val mainHandler = Handler(Looper.getMainLooper())
        mediaObserver = object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean) {
                debounceReloadJob?.cancel()
                debounceReloadJob = viewModelScope.launch {
                    delay(500L)
                    loadMedia()
                }
            }
        }
        try {
            val resolver = getApplication<Application>().contentResolver
            resolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, mediaObserver!!
            )
            resolver.registerContentObserver(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, mediaObserver!!
            )
        } catch (e: Exception) {
            ZLog.e("StudioViewModel: Failed to register ContentObserver", e)
        }
    }

    override fun onCleared() {
        super.onCleared()
        debounceReloadJob?.cancel()
        mediaObserver?.let {
            try {
                getApplication<Application>().contentResolver.unregisterContentObserver(it)
            } catch (e: Exception) {
                ZLog.e("StudioViewModel: Failed to unregister ContentObserver", e)
            }
        }
    }

    fun loadMedia(type: MediaType = MediaType.ALL) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                if (type == MediaType.ALL || type == MediaType.IMAGES) {
                    allImagesRaw = fetchMedia(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
                    _imageAlbums.value = extractAlbums(allImagesRaw)
                    applyImageFilters()
                }
                if (type == MediaType.ALL || type == MediaType.VIDEOS) {
                    allVideosRaw = fetchMedia(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
                    _videoAlbums.value = extractAlbums(allVideosRaw)
                    applyVideoFilters()
                }
            } catch (e: Exception) {
                ZLog.e("StudioViewModel: loadMedia failed", e)
            } finally {
                _isLoading.value = false
            }
        }
    }

    private suspend fun fetchMedia(uri: Uri): List<FileModel> = withContext(Dispatchers.IO) {
        val list = mutableListOf<FileModel>()
        val projection = arrayOf(
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            "duration"
        )

        try {
            getApplication<Application>().contentResolver.query(
                uri, projection, null, null, null
            )?.use { cursor ->
                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val dateIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val durationIdx = cursor.getColumnIndex("duration")

                if (dataIdx == -1) return@use

                while (cursor.moveToNext()) {
                    val path = cursor.getString(dataIdx) ?: continue
                    if (path.isBlank()) continue

                    val file = File(path)
                    if (!file.exists()) continue

                    val name = if (nameIdx != -1) cursor.getString(nameIdx) ?: file.name else file.name
                    val size = if (sizeIdx != -1) cursor.getLong(sizeIdx) else file.length()
                    val date = if (dateIdx != -1) cursor.getLong(dateIdx) * 1000L else file.lastModified()
                    val duration = if (durationIdx != -1) cursor.getLong(durationIdx) else 0L

                    val model = FileModel(file)
                    model.name = name
                    model.size = if (size > 0L) size else file.length()
                    model.dateModified = date
                    model.duration = duration
                    list.add(model)
                }
            }
        } catch (e: Exception) {
            ZLog.e("StudioViewModel: fetchMedia failed for $uri", e)
        }
        list
    }

    fun setSortMode(mode: SortMode) {
        currentSortMode = mode
        applyImageFilters()
        applyVideoFilters()
    }

    fun getSortMode(): SortMode = currentSortMode

    fun setSearchQuery(query: String) {
        currentSearchQuery = query.trim()
        applyImageFilters()
        applyVideoFilters()
    }

    fun setSelectedAlbum(isImages: Boolean, albumName: String?) {
        if (isImages) {
            _selectedImageAlbum.value = albumName
            applyImageFilters()
        } else {
            _selectedVideoAlbum.value = albumName
            applyVideoFilters()
        }
    }

    private fun applyImageFilters() {
        _images.value = filterAndSort(
            allImagesRaw,
            _selectedImageAlbum.value,
            currentSearchQuery,
            currentSortMode
        )
    }

    private fun applyVideoFilters() {
        _videos.value = filterAndSort(
            allVideosRaw,
            _selectedVideoAlbum.value,
            currentSearchQuery,
            currentSortMode
        )
    }

    fun toggleSelection(path: String) {
        val currentSet = selectedPaths.value?.toMutableSet() ?: mutableSetOf()
        if (currentSet.contains(path)) {
            currentSet.remove(path)
        } else {
            currentSet.add(path)
        }
        selectedPaths.value = currentSet
        _selectionCount.value = currentSet.size
    }

    fun selectAll(isImages: Boolean) {
        val currentSet = selectedPaths.value?.toMutableSet() ?: mutableSetOf()
        val list = if (isImages) _images.value else _videos.value

        val allSelected = !list.isNullOrEmpty() && list.all { currentSet.contains(it.path) }

        if (allSelected) {
            list?.forEach { currentSet.remove(it.path) }
        } else {
            list?.forEach { currentSet.add(it.path) }
        }

        selectedPaths.value = currentSet
        _selectionCount.value = currentSet.size
    }

    fun updateDragRange(
        startIndex: Int,
        endIndex: Int,
        baseSelectedPaths: Set<String>,
        isInitialSelected: Boolean,
        isImages: Boolean
    ) {
        val list = if (isImages) _images.value else _videos.value
        if (list.isNullOrEmpty()) return

        val min = Math.min(startIndex, endIndex).coerceIn(0, list.size - 1)
        val max = Math.max(startIndex, endIndex).coerceIn(0, list.size - 1)

        val newSet = baseSelectedPaths.toMutableSet()
        val targetState = !isInitialSelected

        for (i in min..max) {
            val path = list[i].path
            if (targetState) {
                newSet.add(path)
            } else {
                newSet.remove(path)
            }
        }

        selectedPaths.value = newSet
        _selectionCount.value = newSet.size
    }

    fun isSelected(path: String): Boolean = selectedPaths.value?.contains(path) ?: false

    fun clearSelection() {
        selectedPaths.value = emptySet()
        _selectionCount.value = 0
    }

    fun getSelectedPaths(): Set<String> = selectedPaths.value ?: emptySet()

    fun deleteSelectedMedia(activity: android.app.Activity, secure: Boolean = false) {
        val paths = getSelectedPaths().toList()
        if (paths.isEmpty()) return

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && !secure) {
            try {
                val uriList = paths.mapNotNull { path -> getUriFromPath(path) }
                if (uriList.isNotEmpty()) {
                    val pendingIntent = MediaStore.createDeleteRequest(activity.contentResolver, uriList)
                    activity.startIntentSenderForResult(
                        pendingIntent.intentSender, 1001, null, 0, 0, 0
                    )
                    return
                }
            } catch (e: Exception) {
                ZLog.e("StudioViewModel: MediaStore.createDeleteRequest failed, falling back", e)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            paths.forEach { path ->
                try {
                    val file = File(path)
                    if (secure) {
                        io.captain.tools.util.MediaSyncManager.secureDelete(file)
                    } else {
                        file.delete()
                    }
                    io.captain.tools.util.MediaSyncManager.removeFromFileSystem(getApplication(), path)
                } catch (e: Exception) {
                    ZLog.e("StudioViewModel: Failed deleting $path", e)
                }
            }
            withContext(Dispatchers.Main) {
                clearSelection()
                loadMedia()
            }
        }
    }

    private fun getUriFromPath(path: String): Uri? {
        val resolver = getApplication<Application>().contentResolver
        try {
            resolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.MediaColumns._ID),
                MediaStore.MediaColumns.DATA + "=?",
                arrayOf(path),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                    return android.content.ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                }
            }

            resolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.MediaColumns._ID),
                MediaStore.MediaColumns.DATA + "=?",
                arrayOf(path),
                null
            )?.use { videoCursor ->
                if (videoCursor.moveToFirst()) {
                    val id = videoCursor.getLong(videoCursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                    return android.content.ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                }
            }
        } catch (e: Exception) {
            ZLog.e("StudioViewModel: getUriFromPath failed for $path", e)
        }
        return null
    }

    companion object {
        fun extractAlbums(list: List<FileModel>): List<AlbumSummary> {
            return list
                .groupBy { File(it.path).parentFile?.name ?: "Internal" }
                .map { (album, items) -> AlbumSummary(album, items.size) }
                .sortedByDescending { it.count }
        }

        fun filterAndSort(
            list: List<FileModel>,
            albumFilter: String?,
            searchQuery: String,
            sortMode: SortMode
        ): List<FileModel> {
            val filtered = list.asSequence()
                .filter { item ->
                    if (albumFilter.isNullOrEmpty()) true
                    else (File(item.path).parentFile?.name ?: "Internal") == albumFilter
                }
                .filter { item ->
                    if (searchQuery.isEmpty()) true
                    else item.name.contains(searchQuery, ignoreCase = true)
                }
                .toList()

            return when (sortMode) {
                SortMode.NEWEST -> filtered.sortedByDescending { it.dateModified }
                SortMode.OLDEST -> filtered.sortedBy { it.dateModified }
                SortMode.LARGEST -> filtered.sortedByDescending { it.size }
                SortMode.SMALLEST -> filtered.sortedBy { it.size }
                SortMode.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
            }
        }
    }
}
