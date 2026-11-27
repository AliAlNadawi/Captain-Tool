package io.captain.tools.ui.main

import android.graphics.Bitmap
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Parcelable
import android.util.LruCache
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.ItemTouchHelper
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.R
import io.captain.tools.databinding.FragmentFilePaneBinding
import io.captain.tools.model.FileModel
import io.captain.tools.ui.adapter.FileAdapter
import io.captain.tools.util.FileOperationManager
import io.captain.tools.util.normalizePath
import io.captain.tools.util.ZLog
import io.captain.tools.viewmodel.FilePaneViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ExecutorService
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class FileFragment : Fragment(), FileAdapter.OnFileItemClickListener {

    private var _binding: FragmentFilePaneBinding? = null
    private val binding get() = _binding!!

    val viewModel: FilePaneViewModel by viewModels()
    
    @Inject lateinit var fileOperationManager: FileOperationManager
    @Inject lateinit var actionController: FileActionController
    
    private var adapter: FileAdapter? = null
    val fileList = mutableListOf<FileModel>()
    val selectedPaths = mutableSetOf<String>()
    var lastSelectedIndex = -1
    private var pendingLocatePath: String? = null
    private var pendingAutoOpen: Boolean = false


    interface FilePaneHost {
        fun getModifiedPaths(): Set<String>
        fun getThumbnailCache(): LruCache<String, Bitmap>?
        fun getThumbnailExecutor(): ExecutorService
        fun getIconCacheDir(): File
        fun getSettingsManager(): io.captain.tools.util.SettingsManager
    }

    interface OnPaneInteractionListener {
        fun onFileClicked(file: FileModel, fragment: FileFragment)
        fun onFileLongClicked(file: FileModel, fragment: FileFragment)
        fun onPathChanged(path: String, fragment: FileFragment)
        fun onFileListChanged(fragment: FileFragment)
        fun onActiveStateChanged(fragment: FileFragment)
        fun requestSafPermission(treeUri: Uri)
        fun onPasswordRequired(zipFile: File, subPath: String, fragment: FileFragment)
    }

    private var listener: OnPaneInteractionListener? = null

    fun setOnPaneInteractionListener(listener: OnPaneInteractionListener?) {
        this.listener = listener
    }

    override fun onAttach(context: Context) {
        super.onAttach(context)
        if (context is OnPaneInteractionListener) {
            listener = context
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentFilePaneBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val host = activity as? FilePaneHost
        if (host != null) {
            adapter = FileAdapter(
                fileList,
                selectedPaths,
                host.getModifiedPaths(),
                host.getThumbnailCache(),
                host.getThumbnailExecutor(),
                host.getIconCacheDir(),
                host.getSettingsManager(),
                this
            )
            binding.recyclerView.adapter = adapter
        }

        binding.recyclerView.layoutManager = LinearLayoutManager(context)

        // Add Swipe Selection Manager
        binding.recyclerView.addOnItemTouchListener(SwipeSelectionManager())

        // Make pane active on touch
        binding.recyclerView.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                if (e.action == MotionEvent.ACTION_DOWN) {
                    listener?.onActiveStateChanged(this@FileFragment)
                }
                return false
            }
        })

        binding.recyclerView.setHasFixedSize(true)
        binding.recyclerView.setItemViewCacheSize(30)

        updateBottomPadding()

        binding.swipeRefresh.setOnRefreshListener { refresh() }

        pendingLocatePath?.let { path ->
            locateFile(path, pendingAutoOpen)
            pendingLocatePath = null
            pendingAutoOpen = false
        }

        binding.btnStickyBack.setOnClickListener {
            val dir = viewModel.currentDir
            val zp = viewModel.zipPath
            if (zp != null) {
                if (zp == "" || zp == "/") {
                    loadFiles(dir?.parentFile)
                } else {
                    var p = zp
                    if (p.endsWith("/")) p = p.substring(0, p.length - 1)
                    val lastSlash = p.lastIndexOf('/')
                    if (dir != null) {
                        loadZipContents(dir, if (lastSlash == -1) "" else p.substring(0, lastSlash + 1))
                    }
                }
            } else {
                loadFiles(dir?.parentFile)
            }
        }

        binding.recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (!recyclerView.canScrollVertically(1)) viewModel.loadNextChunk()
            }
        })

        setupGlobalEventListener()
        observeViewModel()

        val savedDirPath = savedInstanceState?.getString("saved_dir_path")
            ?: arguments?.getString("saved_dir_path")
        val savedZipPath = savedInstanceState?.getString("saved_zip_path")
        val savedZipPassword = savedInstanceState?.getString("saved_zip_password")

        if (savedDirPath != null && File(savedDirPath).exists()) {
            val dir = File(savedDirPath)
            if (savedZipPath != null) {
                loadZipContents(dir, savedZipPath, savedZipPassword)
            } else {
                loadFiles(dir)
            }
        } else if (!viewModel.hasLoaded() && hasStoragePermission()) {
            val argType = arguments?.getInt("pane_type", -1) ?: -1
            val paneType = if (argType != -1) argType else {
                // Support for XML inflated fragments in Dual Pane
                if (id == R.id.containerLeft) 0 else if (id == R.id.containerRight) 1 else -1
            }

            if (paneType != -1) {
                val isLeft = paneType == 0
                val startPath = (activity as? io.captain.tools.ui.main.MainActivity)?.getMainViewModel()?.getStartPath(isLeft)
                    ?.let { File(it) }?.takeIf { it.exists() } 
                    ?: Environment.getExternalStorageDirectory()
                loadFiles(startPath)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateBottomPadding()
        if (!viewModel.hasLoaded() && hasStoragePermission()) {
            val argType = arguments?.getInt("pane_type", -1) ?: -1
            val paneType = if (argType != -1) argType else {
                if (id == R.id.containerLeft) 0 else if (id == R.id.containerRight) 1 else -1
            }
            if (paneType != -1) {
                val isLeft = paneType == 0
                val startPath = (activity as? io.captain.tools.ui.main.MainActivity)?.getMainViewModel()?.getStartPath(isLeft)
                    ?.let { File(it) }?.takeIf { it.exists() } 
                    ?: Environment.getExternalStorageDirectory()
                ZLog.i("FileFragment: Auto-loading in onResume for paneType=$paneType, path=${startPath.absolutePath}")
                loadFiles(startPath)
            }
        }
    }

    fun updateBottomPadding() {
        val b = _binding ?: return
        val ctx = context ?: return
        val isHideEnabled = io.captain.tools.util.SettingsManager(ctx).isHideBottomBarEnabled
        val density = ctx.resources.displayMetrics.density
        val bottomPadding = if (isHideEnabled) 0 else (72 * density).toInt()
        b.recyclerView.setPadding(
            b.recyclerView.paddingLeft,
            b.recyclerView.paddingTop,
            b.recyclerView.paddingRight,
            bottomPadding
        )
    }

    private fun setupGlobalEventListener() {
        val mainViewModel = (activity as? MainActivity)?.getMainViewModel()
        
        viewLifecycleOwner.lifecycleScope.launch {
            mainViewModel?.directoryChangedEvent?.collectLatest { changedPath ->
                val currentDir = viewModel.currentDir?.absolutePath
                // Check if the current directory matches the changed path
                // Also check if we are NOT the one who triggered the refresh (to avoid double refresh, though refresh() is idempotent)
                if (currentDir == changedPath) {
                    ZLog.d("UI: Global refresh triggered for path: $changedPath")
                    // Note: We use post to ensure it doesn't conflict with any ongoing updates
                    binding.root.post {
                        if (isAdded && !isRemoving) {
                            refresh()
                        }
                    }
                }
            }
        }
    }

    private fun observeViewModel() {
        viewModel.fileList.observe(viewLifecycleOwner) { newList ->
            updateListWithDiff(newList)
            if (binding.swipeRefresh.isRefreshing) binding.swipeRefresh.isRefreshing = false
        }

        viewModel.currentPathLabel.observe(viewLifecycleOwner) { path ->
            listener?.onPathChanged(path, this)
        }

        viewModel.errorMessage.observe(viewLifecycleOwner) { msg ->
            msg?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
        }

        viewModel.requestSaf.observe(viewLifecycleOwner) { uri ->
            uri?.let { listener?.requestSafPermission(it) }
        }

        viewModel.recoverableAuthIntent.observe(viewLifecycleOwner) { intent ->
            intent?.let { startActivity(it) }
        }

        viewModel.passwordRequired.observe(viewLifecycleOwner) { required ->
            if (required && listener != null && viewModel.currentDir != null) {
                listener?.onPasswordRequired(viewModel.currentDir!!, viewModel.zipPath ?: "", this)
            }
        }
    }

    private fun updateStickyBackVisibility() {
        val dir = viewModel.currentDir
        val zp = viewModel.zipPath
        
        val isRoot = if (zp != null) {
            false // Always allow back from inside zip
        } else {
            dir == null || dir.absolutePath == "/" || dir.absolutePath == io.captain.tools.util.Config.getSafeRoot().absolutePath
        }
        
        binding.btnStickyBack.visibility = if (isRoot) View.GONE else View.VISIBLE
    }

    private var updateToken = 0
    private var lastPathKey: String? = null

    private fun updateListWithDiff(newList: List<FileModel>) {
        val startTime = System.currentTimeMillis()
        val currentToken = ++updateToken
        val oldList = ArrayList(fileList)

        val currentKey = viewModel.currentPathKey
        val isNavigation = lastPathKey == null || lastPathKey != currentKey
        lastPathKey = currentKey

        if (isNavigation || oldList.isEmpty()) {
            fileList.clear()
            fileList.addAll(newList)
            adapter?.syncOriginalList()
            adapter?.notifyDataSetChanged()
            restoreScrollStateIfNeeded()
            listener?.onFileListChanged(this)
            
            updateStickyBackVisibility()
            
            // Clear highlighting from viewModel after it's been processed by the adapter
            if (viewModel.hasHighlight()) {
                viewModel.clearHighlight()
            }
            ZLog.d("⏱️ [Performance] updateList (Full Refresh): ${System.currentTimeMillis() - startTime}ms")
            return
        }

        TaskScheduler.submit(object : TaskScheduler.Task("Update List Diff", TaskScheduler.Priority.LOW) {
            override fun onExecute() {
                val diffStartTime = System.currentTimeMillis()
                val result = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                    override fun getOldListSize() = oldList.size
                    override fun getNewListSize() = newList.size
                    override fun areItemsTheSame(o: Int, n: Int): Boolean {
                        if (o >= oldList.size || n >= newList.size) return false
                        return oldList[o].path == newList[n].path
                    }

                    override fun areContentsTheSame(o: Int, n: Int): Boolean {
                        if (o >= oldList.size || n >= newList.size) return false
                        val om = oldList[o]
                        val nm = newList[n]
                        return om.size == nm.size && om.isDirectory == nm.isDirectory && om.isHighlighted == nm.isHighlighted
                    }
                })

                TaskScheduler.runOnMain {
                    if (currentToken == updateToken && isAdded && !isRemoving && adapter != null) {
                        fileList.clear()
                        fileList.addAll(newList)
                        adapter?.syncOriginalList()
                        result.dispatchUpdatesTo(adapter!!)
                        listener?.onFileListChanged(this@FileFragment)
                        restoreScrollStateIfNeeded()
                        updateStickyBackVisibility()
                        ZLog.d("⏱️ [Performance] updateList (Diff Applied): ${System.currentTimeMillis() - diffStartTime}ms (Main Thread)")
                    }
                }
            }
        })
    }

    private fun restoreScrollStateIfNeeded() {
        val key = viewModel.currentPathKey
        val savedState = viewModel.getScrollState(key)
        val lm = binding.recyclerView.layoutManager as? LinearLayoutManager

        if (savedState != null && lm != null) {
            ZLog.d("UI: Restoring saved scroll state for $key")
            lm.onRestoreInstanceState(savedState)
            // Fix: Wait a bit before clearing to ensure RecyclerView finishes layout
            binding.recyclerView.postDelayed({
                viewModel.clearScrollState(key)
            }, 100)
        } else if (lm != null) {
            var foundHighlighted = false
            for (i in fileList.indices) {
                if (fileList[i].isHighlighted) {
                    ZLog.d("UI: Scrolling to highlighted item at index $i")
                    lm.scrollToPositionWithOffset(i, binding.recyclerView.height / 3)
                    foundHighlighted = true
                    break
                }
            }
            if (!foundHighlighted) {
                ZLog.d("UI: No saved state or highlight. Starting at top.")
                lm.scrollToPosition(0)
            }
        }
    }

    private fun saveCurrentScrollState() {
        if (_binding == null) return
        val key = viewModel.currentPathKey
        if (key != null) {
            binding.recyclerView.layoutManager?.onSaveInstanceState()?.let {
                viewModel.saveScrollState(key, it)
            }
        }
    }

    fun hasStoragePermission(): Boolean {
        val ctx = context ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun loadFiles(dir: File?) {
        val startTime = System.currentTimeMillis()
        ZLog.i("⏱️ [Performance] loadFiles START: ${dir?.absolutePath}")
        
        if (!hasStoragePermission()) {
            // Do not attempt to read disk without permission to avoid "empty list" flash
            updateListWithDiff(emptyList())
            return
        }
        saveCurrentScrollState()
        selectedPaths.clear()
        lastSelectedIndex = -1
        viewModel.loadFiles(dir)
    }

    fun locateFile(path: String, autoOpen: Boolean = false) {
        if (_binding == null) {
            pendingLocatePath = path
            pendingAutoOpen = autoOpen
            return
        }
        val file = File(path)
        val parent = file.parentFile
        
        ZLog.d("LOCATE: Targeting $path (autoOpen=$autoOpen) in ${parent?.absolutePath}")
        
        // 1. Load the parent folder
        loadFiles(parent)
        
        // 2. Setup a one-time observer to find the file and focus on it
        val fileListObserver = object : androidx.lifecycle.Observer<List<FileModel>> {
            override fun onChanged(list: List<FileModel>) {
                if (list.isEmpty() && viewModel.isLoading.value == true) return
                
                val index = list.indexOfFirst { it.path == path }
                if (index != -1) {
                    val lm = binding.recyclerView.layoutManager as? LinearLayoutManager
                    if (lm != null) {
                        // MT Manager Style: Scroll to position with center offset
                        val offset = binding.recyclerView.height / 3
                        lm.scrollToPositionWithOffset(index, offset)
                        
                        // Flash Highlight
                        list[index].isHighlighted = true
                        adapter?.notifyItemChanged(index)
                        
                        ZLog.d("LOCATE: Success, scrolled to index $index")
                        
                        if (autoOpen) {
                            ZLog.i("LOCATE: Auto-opening file: $path")
                            onFileClick(list[index], index)
                        }
                    }
                    viewModel.fileList.removeObserver(this)
                } else if (viewModel.isLoading.value == false) {
                    // List finished loading but file not found (e.g. filtered or hidden)
                    ZLog.w("LOCATE: File not found in list: $path")
                    viewModel.fileList.removeObserver(this)
                }
            }
        }
        
        viewModel.fileList.observe(viewLifecycleOwner, fileListObserver)
    }

    fun loadZipContents(zipFile: File, subPath: String, password: String? = null) {
        ZLog.i("⏱️ [Performance] loadZipContents START: ${zipFile.name}!$subPath")
        saveCurrentScrollState()
        selectedPaths.clear()
        lastSelectedIndex = -1
        viewModel.loadZipContents(zipFile, subPath, password)
    }



    fun loadDexContents(dexFile: File) {
        // Disabled
    }

    override fun onFileClick(file: FileModel, position: Int) {
        if (selectedPaths.isNotEmpty() && file.name != "..") {
            toggleSelection(position)
            return
        }
        
        listener?.onActiveStateChanged(this)
        val activity = activity as? MainActivity ?: return
        actionController.handleFileClick(activity, file, this)
    }

    override fun onFileLongClick(file: FileModel, position: Int) {
        if (file.name == "..") return
        listener?.onActiveStateChanged(this)
        val activity = activity as? MainActivity ?: return
        actionController.handleFileLongClick(activity, file, this)
    }

    override fun onIconClick(file: FileModel, position: Int) {
        if (file.name == "..") return
        listener?.onActiveStateChanged(this)
        if (selectedPaths.isNotEmpty()) toggleRangeSelection(position)
        else toggleSelection(position)
    }

    private fun toggleSelection(pos: Int) {
        val path = fileList[pos].path
        if (selectedPaths.contains(path)) selectedPaths.remove(path)
        else selectedPaths.add(path)
        lastSelectedIndex = pos
        adapter?.notifyItemChanged(pos, "selection")
        listener?.onFileListChanged(this)
    }

    private fun toggleRangeSelection(pos: Int) {
        if (lastSelectedIndex == -1 || lastSelectedIndex == pos) {
            toggleSelection(pos)
            return
        }
        val start = Math.min(lastSelectedIndex, pos)
        val end = Math.max(lastSelectedIndex, pos)
        val count = end - start + 1
        
        for (i in start..end) {
            val file = fileList[i]
            if (file.name != "..") {
                selectedPaths.add(file.path)
            }
        }
        
        // Performance Fix: Use Range Changed instead of loop notification
        adapter?.notifyItemRangeChanged(start, count, "selection")
        listener?.onFileListChanged(this)
    }

    fun filter(query: String) {
        viewModel.filter(query)
        // Note: adapter.setSearchQuery(query) is now neutral (no coloring)
        if (adapter != null) adapter?.setSearchQuery(query)
    }

    fun filter(vararg queries: String) {
        if (queries.size == 1) {
            filter(queries[0])
        } else {
            // Fallback for legacy calls if any
            viewModel.filterOld(*queries)
            if (adapter != null && queries.isNotEmpty()) adapter?.setSearchQuery(queries[0])
        }
    }

    fun refresh() {
        ZLog.d("UI: Refresh triggered")
        saveCurrentScrollState()
        val dir = viewModel.currentDir
        when {
            viewModel.zipPath != null && dir != null -> viewModel.loadZipContents(dir, viewModel.zipPath!!, viewModel.zipPassword)
            dir != null -> viewModel.loadFiles(dir)
            else -> {
                // Critical Fix: If dir is null but we have permission now, load safe root
                if (hasStoragePermission()) {
                    loadFiles(null)
                } else {
                    binding.swipeRefresh.isRefreshing = false
                }
            }
        }
    }

    fun clearSelection() {
        selectedPaths.clear()
        lastSelectedIndex = -1
        adapter?.notifyDataSetChanged()
        listener?.onFileListChanged(this)
    }

    fun selectAll() {
        for (m in fileList) if (m.name != "..") selectedPaths.add(m.path)
        adapter?.notifyItemRangeChanged(0, fileList.size)
        listener?.onFileListChanged(this)
    }

    fun refreshAdapter() {
        adapter?.refreshSettings()
    }

    @JvmName("getCurrentDirKt")
    fun getCurrentDir(): File? = viewModel.currentDir
    @JvmName("getZipPathKt")
    fun getZipPath(): String? = viewModel.zipPath
    @JvmName("isDexViewKt")
    fun isDexView(): Boolean = false
    @JvmName("getFileListKt")
    fun getFileList(): List<FileModel> = fileList
    @JvmName("getSelectedPathsKt")
    fun getSelectedPaths(): MutableSet<String> = selectedPaths
    @JvmName("getViewModelKt")
    fun getViewModel(): FilePaneViewModel = viewModel
    
    // Explicit properties for Java/Inter-op access
    val currentDir: File? get() = viewModel.currentDir
    val zipPath: String? get() = viewModel.zipPath
    val isDexView: Boolean get() = false

    /**
     * SwipeSelectionManager: Handles MT Manager style swipe-to-select logic.
     * Detects horizontal swipes, provides visual feedback via translationX, 
     * and prevents accidental selections during scrolling.
     * 
     * Enhanced with Auto-Scroll:
     * - Automatically scrolls the list when dragging near edges during range selection.
     */
    private inner class SwipeSelectionManager : RecyclerView.OnItemTouchListener {
        private var isSelectingMode = false
        private var isRangeMode = false
        private var isScrollLocked = false
        private var initialX = 0f
        private var initialY = 0f
        private var startPosition = -1
        private var lastPosition = -1
        private var initialSelectState = false
        private var preSwipeSelection = HashSet<String>()
        
        private val swipeThreshold = 15f 
        private val rangeTriggerThreshold = 60f 
        private val cancelThreshold = 10f 
        private val translationLimit = 120f 
        
        private var translatedView: View? = null

        // Auto-Scroll properties
        private val autoScrollHandler = android.os.Handler(android.os.Looper.getMainLooper())
        private var autoScrollAmount = 0
        private var lastTouchX = 0f
        private var lastTouchY = 0f
        
        private val autoScrollRunnable = object : Runnable {
            override fun run() {
                val rv = binding.recyclerView
                if (isRangeMode && autoScrollAmount != 0) {
                    rv.scrollBy(0, autoScrollAmount)
                    
                    // Update range selection after scroll
                    val child = rv.findChildViewUnder(lastTouchX, lastTouchY)
                    val currentPosition = if (child != null) rv.getChildAdapterPosition(child) else -1
                    if (currentPosition != RecyclerView.NO_POSITION && currentPosition != lastPosition && currentPosition < fileList.size) {
                        updateRange(startPosition, currentPosition)
                        lastPosition = currentPosition
                    }
                    
                    autoScrollHandler.postDelayed(this, 16) // ~60fps
                }
            }
        }

        override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = e.x
                    initialY = e.y
                    val child = rv.findChildViewUnder(e.x, e.y)
                    startPosition = if (child != null) rv.getChildAdapterPosition(child) else -1
                    isSelectingMode = false
                    isRangeMode = false
                    isScrollLocked = false
                    autoScrollAmount = 0
                    preSwipeSelection.clear()
                    preSwipeSelection.addAll(selectedPaths)
                    
                    resetTranslation()
                }
                MotionEvent.ACTION_MOVE -> {
                    if (isScrollLocked) return false
                    
                    // PRO-FIX: In Single Pane Mode (Swipe panes), horizontal swipe is used for navigation.
                    // We must disable Swipe-to-Select to prevent conflicts.
                    val isSinglePane = (activity as? FilePaneHost)?.getSettingsManager()?.isSinglePaneMode ?: false
                    if (isSinglePane) return false
                    
                    val dx = e.x - initialX
                    val dy = Math.abs(e.y - initialY)
                    val absDx = Math.abs(dx)

                    if (!isSelectingMode && dy > 12f && dy > absDx) {
                        isScrollLocked = true
                        return false
                    }

                    if (!isSelectingMode && startPosition != RecyclerView.NO_POSITION && startPosition < fileList.size) {
                        if (absDx > swipeThreshold) {
                            val file = fileList.getOrNull(startPosition)
                            if (file != null && file.name != "..") {
                                isSelectingMode = true
                                lastPosition = startPosition
                                initialSelectState = !preSwipeSelection.contains(file.path)
                                translatedView = rv.findViewHolderForAdapterPosition(startPosition)?.itemView
                                rv.parent.requestDisallowInterceptTouchEvent(true)
                                return true
                            }
                        }
                    }
                }
            }
            return isSelectingMode
        }

        override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
            if (!isSelectingMode) return
            lastTouchX = e.x
            lastTouchY = e.y

            when (e.action) {
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.x - initialX
                    val dy = e.y - initialY
                    val absDx = Math.abs(dx)
                    val absDy = Math.abs(dy)

                    if (!isRangeMode) {
                        val translation = if (dx > 0) Math.min(dx, translationLimit) else Math.max(dx, -translationLimit)
                        translatedView?.translationX = translation
                        
                        if (absDy > rangeTriggerThreshold && absDy > absDx) {
                            isRangeMode = true
                            translatedView?.animate()?.translationX(0f)?.setDuration(150)?.start()
                            updateRange(startPosition, startPosition)
                        }
                    } else {
                        handleRangeMove(rv, e)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val dx = Math.abs(e.x - initialX)
                    if (isSelectingMode && !isRangeMode) {
                        if (dx > cancelThreshold) toggleSingleItem(startPosition)
                    }
                    stopAutoScroll()
                    cleanup(rv)
                }
            }
        }

        private fun handleRangeMove(rv: RecyclerView, e: MotionEvent) {
            val child = rv.findChildViewUnder(e.x, e.y)
            val currentPosition = if (child != null) rv.getChildAdapterPosition(child) else -1
            
            if (currentPosition != RecyclerView.NO_POSITION && currentPosition != lastPosition && currentPosition < fileList.size) {
                updateRange(startPosition, currentPosition)
                lastPosition = currentPosition
            }

            // Auto-Scroll Logic
            val height = rv.height
            val topHotzone = height * 0.15f
            val bottomHotzone = height * 0.85f
            
            val newScrollAmount = when {
                e.y < topHotzone -> {
                    val ratio = (topHotzone - e.y) / topHotzone
                    -(10 + (25 * ratio)).toInt() // Base 10px + scaling
                }
                e.y > bottomHotzone -> {
                    val ratio = (e.y - bottomHotzone) / (height - bottomHotzone)
                    (10 + (25 * ratio)).toInt()
                }
                else -> 0
            }

            if (newScrollAmount != 0) {
                autoScrollAmount = newScrollAmount
                startAutoScroll()
            } else {
                stopAutoScroll()
            }
        }

        private fun startAutoScroll() {
            autoScrollHandler.removeCallbacks(autoScrollRunnable)
            autoScrollHandler.post(autoScrollRunnable)
        }

        private fun stopAutoScroll() {
            autoScrollAmount = 0
            autoScrollHandler.removeCallbacks(autoScrollRunnable)
        }

        private fun toggleSingleItem(pos: Int) {
            if (pos < 0 || pos >= fileList.size) return
            val file = fileList[pos]
            if (file.name == "..") return
            
            // Auto Range Fill Logic: If there is a previous selection, fill the gap
            if (selectedPaths.isNotEmpty() && lastSelectedIndex != -1 && lastSelectedIndex != pos) {
                toggleRangeSelection(pos)
                binding.recyclerView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                return
            }

            val path = file.path
            if (selectedPaths.contains(path)) selectedPaths.remove(path)
            else {
                selectedPaths.add(path)
                lastSelectedIndex = pos // Only update lastSelectedIndex on new selection
            }
            
            adapter?.notifyItemChanged(pos, "selection")
            binding.recyclerView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            listener?.onFileListChanged(this@FileFragment)
        }

        private fun updateRange(startPos: Int, endPos: Int) {
            val min = Math.min(startPos, endPos)
            val max = Math.max(startPos, endPos)
            
            val dirtyMin = Math.min(min, Math.min(startPos, lastPosition).let { if (it == -1) min else it })
            val dirtyMax = Math.max(max, Math.max(startPos, lastPosition).let { if (it == -1) max else it })

            for (i in dirtyMin..dirtyMax) {
                if (i < 0 || i >= fileList.size) continue
                val file = fileList[i]
                if (file.name == "..") continue

                val inCurrentRange = i in min..max
                val shouldBeSelected = if (inCurrentRange) initialSelectState else preSwipeSelection.contains(file.path)
                val isCurrentlySelected = selectedPaths.contains(file.path)

                if (shouldBeSelected != isCurrentlySelected) {
                    if (shouldBeSelected) selectedPaths.add(file.path)
                    else selectedPaths.remove(file.path)
                    
                    adapter?.notifyItemChanged(i, "selection")
                    binding.recyclerView.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                }
            }
            listener?.onFileListChanged(this@FileFragment)
        }

        private fun resetTranslation() {
            translatedView?.translationX = 0f
            translatedView = null
        }

        private fun cleanup(rv: RecyclerView) {
            translatedView?.animate()?.translationX(0f)?.setDuration(200)?.start()
            isSelectingMode = false
            isRangeMode = false
            isScrollLocked = false
            startPosition = -1
            lastPosition = -1
            rv.parent.requestDisallowInterceptTouchEvent(false)
        }

        override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {}
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
