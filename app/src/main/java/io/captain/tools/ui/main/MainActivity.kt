package io.captain.tools.ui.main

import io.captain.tools.ui.common.BaseActivity
import android.animation.ObjectAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import android.widget.LinearLayout
import android.graphics.Color
import android.util.TypedValue
import android.text.format.Formatter
import androidx.appcompat.app.AlertDialog
import com.google.android.material.progressindicator.CircularProgressIndicator
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import com.google.android.material.behavior.HideBottomViewOnScrollBehavior
import io.captain.tools.R
import io.captain.tools.ZApp
import io.captain.tools.core.editor.ManualTranslationHelper
import io.captain.tools.core.security.SecurityIntegrity
import io.captain.tools.data.repository.ApkRepository
import io.captain.tools.data.repository.FileRepository
import io.captain.tools.databinding.ActivityMainBinding
import io.captain.tools.model.FileModel
import io.captain.tools.model.SearchOptions
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import dagger.hilt.android.AndroidEntryPoint
import io.captain.tools.util.SettingsManager
import io.captain.tools.core.security.VaultSecurityUtils
import io.captain.tools.ui.vault.VaultActivity
import java.io.File
import io.captain.tools.ui.vault.VaultSetupActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import io.captain.tools.ui.vault.VaultLoginActivity
import io.captain.tools.ui.apps.AppsActivity
import io.captain.tools.ui.editor.TextEditorActivityV2
import io.captain.tools.ui.device.DeviceInfoActivity
import io.captain.tools.ui.common.SettingsActivity
import io.captain.tools.ui.tools.TrashActivity
import io.captain.tools.util.*

import io.captain.tools.util.SubscriptionManager
import io.captain.tools.viewmodel.MainViewModel
import io.captain.tools.core.editor.ManifestQuickEditor
import io.captain.tools.core.editor.FastManifestInjector
import java.util.concurrent.ExecutorService

import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : BaseActivity(), FileFragment.OnPaneInteractionListener, FileFragment.FilePaneHost, io.captain.tools.util.FileOperationHost {

    internal lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()
    
    private var thumbnailCache: LruCache<String, Bitmap>? = null
    private val thumbnailExecutor: ExecutorService = ZApp.getInstance().backgroundExecutor
    private lateinit var iconCacheDir: File

    internal var leftPane: FileFragment? = null
    internal var rightPane: FileFragment? = null
    internal var activePane: FileFragment? = null
    
    private var pendingLocatePath: String? = null

    private var thermalListener: PowerManager.OnThermalStatusChangedListener? = null

    @Inject lateinit var fileRepository: FileRepository
    @Inject lateinit var apkRepository: ApkRepository
    @Inject lateinit var searchController: SearchController
    @Inject lateinit var navigationController: NavigationController
    @Inject lateinit var systemController: SystemController
    
    private lateinit var fileOperationManager: FileOperationManager
    private lateinit var apkOperationManager: ApkOperationManager
    
    private var doubleBackToExitPressedOnce = false
    private var pendingAutoOpen: Boolean = false

    private val manageFilesLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (checkPermission()) loadInitialFiles()
    }

    private val editorLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && activePane != null) {
            result.data?.let { data ->
                val buildMap = data.getSerializableExtra("build_map") as? HashMap<String, String>
                if (buildMap != null && buildMap.isNotEmpty()) {
                    apkOperationManager.showBatchUpdateDialog(buildMap, activePane)
                } else {
                    val filePath = data.getStringExtra("filePath")
                    val originalPath = data.getStringExtra("originalPath")
                    
                    if (filePath != null) {
                        apkOperationManager.markAsModified(filePath)
                        
                        // If it's a temp file for a ZIP entry, trigger the update dialog on next check
                        if (originalPath != null && originalPath.contains("!")) {
                            apkOperationManager.startModificationWatch(filePath, originalPath, activePane)
                        }

                        if (filePath.contains("!")) {
                            val zipFile = filePath.split("!", limit = 2)[0]
                            activePane?.getViewModel()?.invalidateZipCache(zipFile)
                        }

                        // Auto-refresh: Invalidate directory cache for parent folder so app_mod.apk renders instantly
                        val parentDir = File(filePath).parent ?: originalPath?.let { if (it.contains("!")) File(it.split("!")[0]).parent else File(it).parent }
                        parentDir?.let { viewModel.notifyDirectoryChanged(it) }
                    } else {
                        activePane?.getCurrentDir()?.let { 
                            apkOperationManager.markAsModified(it.absolutePath)
                            viewModel.notifyDirectoryChanged(it.absolutePath)
                        }
                    }
                    showBuildFab()
                    activePane?.refresh()
                }
            }
        }
    }

    fun getEditorLauncher() = editorLauncher

    private val pickTranslationLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            val fileModel = lastTargetFileModel ?: return@let
            val fragment = lastTargetFragment ?: return@let
            
            val tempFile = File(cacheDir, "imported_translation.txt")
            contentResolver.openInputStream(it)?.use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            
            val result = ManualTranslationHelper.applyNumberedTranslationFromFile(this, fileModel, tempFile)
            val summaryTitle = getString(R.string.msg_translation_summary).substring(0, 5)
            
            if (result != null && result.contains(summaryTitle)) {
                // Success with summary
                showModernAlertInternal(R.string.info_title, result, R.string.ok)
                fragment.refresh()
                // Notify other panes
                fragment.getCurrentDir()?.absolutePath?.let { viewModel.notifyDirectoryChanged(it) }
            } else if (result == null) {
                // Success
                Toast.makeText(this, R.string.save_success, Toast.LENGTH_SHORT).show()
                fragment.refresh()
                // Notify other panes
                fragment.getCurrentDir()?.absolutePath?.let { viewModel.notifyDirectoryChanged(it) }
            } else {
                // Real Error
                showModernAlertInternal(R.string.error_title, result, R.string.ok)
            }
            tempFile.delete()
        }
    }

    private var lastTargetFileModel: FileModel? = null
    private var lastTargetFragment: FileFragment? = null

    private val safLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.data?.let { uri ->
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                activePane?.refresh()
            }
        }
    }




    override fun onCreateOptionsMenu(menu: android.view.Menu): Boolean {
        menuInflater.inflate(R.menu.menu_explorer, menu)
        return true
    }

    override fun onOptionsItemSelected(item: android.view.MenuItem): Boolean {
        if (item.itemId == R.id.action_search) {
            showAdvancedSearchDialog()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun showAdvancedSearchDialog() {
        searchController.showAdvancedSearchDialog(this) { options ->
            searchController.startNewSearch(this, options, activePane?.getCurrentDir()?.absolutePath ?: return@showAdvancedSearchDialog)
        }
    }

    private fun startNewSearch(options: io.captain.tools.model.SearchOptions) {
        searchController.startNewSearch(this, options, activePane?.getCurrentDir()?.absolutePath ?: return)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Z)
        super.onCreate(savedInstanceState)
        
        val settings = SettingsManager(this)

        // Auto-Trash Cleanup
        if (settings.isAutoTrashCleanupEnabled) {
            TrashManager.performAutoCleanup(this)
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        
        enableEdgeToEdge()
        setContentView(binding.getRoot())
        ZApp.setMainActivity(this)

        iconCacheDir = File(cacheDir, "icon_cache").apply { if (!exists()) mkdirs() }
        File(Environment.getExternalStorageDirectory(), Config.APP_FOLDER_NAME).apply { if (!exists()) mkdirs() }

        setupThermalMonitoring()

        // Repositories are now injected by Hilt
        fileOperationManager = FileOperationManager(this, fileRepository)
        apkOperationManager = ApkOperationManager(this, apkRepository)

        setupNavigationDrawer()
        setupUI()
        setupThumbnailCache()
        observeViewModel()

        io.captain.tools.core.system.WorkerManager.bindService()

        setupPanes()
        
        // Warm up video engine for zero-lag Reels transition
        lifecycleScope.launch {
            if (checkPermission()) {
                io.captain.tools.core.video.VideoWarmupManager.warmUp(this@MainActivity)
            }
        }

        // [Phase 5 Security Mesh] Monitor System Integrity State
        lifecycleScope.launch {
            io.captain.tools.core.security.IntegrityStateManager.stateFlow.collect { state ->
                if (state == io.captain.tools.core.security.IntegrityState.UNTRUSTED) {
                    io.captain.tools.util.ZLog.w("⚠️ [MainActivity] System integrity untrusted: Operational restriction active.")
                }
            }
        }



        binding.btnBottomAdd.setOnClickListener { showAddDialog() }

        binding.btnQuickReels.setOnClickListener { startQuickReels() }

        binding.btnBottomFilter.setOnClickListener {
            if (binding.tilBottomFilter.visibility == View.VISIBLE) {
                binding.tilBottomFilter.visibility = View.GONE
                binding.bottomActionLayout.visibility = View.VISIBLE
                binding.etBottomFilter.text?.clear()
                activePane?.filter("")
            } else {
                binding.bottomActionLayout.visibility = View.GONE
                binding.tilBottomFilter.visibility = View.VISIBLE
                binding.etBottomFilter.requestFocus()
                val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                imm.showSoftInput(binding.etBottomFilter, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            }
        }

        binding.btnBottomFilter.setOnLongClickListener {
            showQuickFilterPresets()
            true
        }

        binding.etBottomFilter.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString() ?: ""
                // MT Manager Style: Filter ONLY the currently active pane
                activePane?.filter(query)
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBackNavigation()
            }
        })

        // START FLOW: Privacy Policy -> Permissions -> Load Files
        checkPrivacyPolicy(savedInstanceState)
        
        applyBottomBarBehavior()
    }

    private fun applyBottomBarBehavior() {
        val isHideEnabled = SettingsManager(this).isHideBottomBarEnabled
        
        // Apply to BottomAppBar
        binding.bottomAppBar.hideOnScroll = isHideEnabled
        if (!isHideEnabled) {
            binding.bottomAppBar.performShow()
        }

        supportFragmentManager.fragments.forEach {
            if (it is FileFragment) it.updateBottomPadding()
        }
    }

    private fun initializeAfterPolicy(savedInstanceState: Bundle?) {
        // 1. Notification Permission (Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                PermissionHelper.requestWithRationale(this, R.string.rationale_notifications) {
                    ActivityCompat.requestPermissions(this, arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
                }
            }
        }

        // 3. STORAGE LOGIC: Check first, don't request immediately
        if (checkPermission()) {
            if (savedInstanceState == null) {
                loadInitialFiles()
            }
        }
        updatePermissionOverlay()

        handleIntent(intent)
        
        // Handle Locate Path immediately in onCreate
        intent.getStringExtra("locate_path")?.let { path ->
            pendingLocatePath = path
            pendingAutoOpen = intent.getBooleanExtra("is_resolved", false)
            checkPendingLocate()
        }
    }

    internal fun checkPendingLocate() {
        val path = pendingLocatePath ?: return
        val target = activePane ?: leftPane
        if (target != null) {
            ZLog.d("MAIN: Dispatching locate request for $path (autoOpen=$pendingAutoOpen)")
            target.locateFile(path, pendingAutoOpen)
            pendingLocatePath = null
            pendingAutoOpen = false
        }
    }

    private fun updatePermissionOverlay() {
        val hasFullAccess = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }

        val overlay = findViewById<View>(R.id.permissionOverlayLayout)
        
        if (hasFullAccess) {
            overlay?.visibility = View.GONE
        } else {
            overlay?.visibility = View.VISIBLE
            findViewById<View>(R.id.btnGrantOverlay)?.setOnClickListener {
                requestPermission()
            }
        }
    }

    private fun checkPrivacyPolicy(savedInstanceState: Bundle?) {
        val prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
        if (!prefs.getBoolean("policy_accepted", false)) {
            showPrivacyPolicyDialog(
                onAccepted = {
                    prefs.edit().putBoolean("policy_accepted", true).apply()
                    initializeAfterPolicy(savedInstanceState)
                    checkForUpdates()
                },
                onExit = {
                    finish()
                }
            )
        } else {
            initializeAfterPolicy(savedInstanceState)
            checkForUpdates()
        }
    }

    private fun setupUI() {
        setSupportActionBar(binding.toolbar)
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false

        binding.btnCloseSearch.setOnClickListener {
            val currentDir = activePane?.getCurrentDir()
            activePane?.loadFiles(currentDir)
            binding.btnCloseSearch.visibility = View.GONE
        }
        
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0)
            insets
        }

        binding.btnNavMenu.setOnClickListener { binding.drawerLayout.openDrawer(GravityCompat.START) }

        binding.ivPathDropdown.setOnClickListener {
            showPathDropdownMenu(it)
        }

        binding.btnSearch.setOnClickListener {
            showAdvancedSearchDialog()
        }
        
        binding.tvPathLeft.setOnLongClickListener {
            val path = binding.tvPathLeft.text.toString()
            if (path.isNotEmpty()) {
                val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                val clip = android.content.ClipData.newPlainText("Path", path)
                clipboard.setPrimaryClip(clip)
                Toast.makeText(this, getString(R.string.msg_copied, path), Toast.LENGTH_SHORT).show()
                true
            } else false
        }
        
        binding.drawerLayout.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerOpened(drawerView: View) {
                updateStartHereMenuItem()
                viewModel.updateStorageInfo()
                
                // Trigger storage animation if it's the first time
                if (binding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    viewModel.updateStorageInfo()
                }
            }
        })
    }

    private fun setupPanes() {
        navigationController.setupPanes(this)
    }

    internal fun updateIndicatorProgress(position: Int, offset: Float) {
        navigationController.updateIndicatorProgress(this, position, offset)
    }

    private fun updateIndicator(position: Int) {
        navigationController.updateIndicator(this, position)
    }

    private fun setupThumbnailCache() {
        val maxMemory = (Runtime.getRuntime().maxMemory() / 1024).toInt()
        val cacheSize = maxMemory / 8
        thumbnailCache = object : LruCache<String, Bitmap>(cacheSize) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int = bitmap.byteCount / 1024
        }
    }

    private fun observeViewModel() {
        viewModel.storageInfo.observe(this) { info ->
            systemController.updateStorageUI(this, info)
        }
        viewModel.toolbarPath.observe(this) { path ->
            binding.tvPathLeft.text = path
        }
        viewModel.fileDetails.observe(this) { details ->
            binding.tvDetails.text = details
        }
    }

    private fun observeActivePane(fragment: FileFragment) {
        val paneViewModel = fragment.getViewModel()
        paneViewModel.fileStats.removeObservers(this)
        
        paneViewModel.fileStats.observe(this) { stats ->
            if (activePane == fragment) {
                updateToolbarCounts(stats.folders, stats.files)
            }
        }
    }

    private fun updateToolbarCounts(folders: Int, files: Int) {
        binding.tvDetails.text = "Folders: $folders  Files: $files"
    }



    private fun handleBackNavigation() {
        if (!navigationController.handleBackNavigation(this)) {
            // Default logic if not handled by controller
        }
    }

    private fun setupNavigationDrawer() {
        navigationController.setupNavigationDrawer(this)
    }

    private fun checkForUpdates() {
        Handler(Looper.getMainLooper()).postDelayed({
            FirebaseHelper.checkForUpdate(this) { url, telegramUrl, message, isForce ->
                showUpdateDialog(message, isForce, telegramUrl) {
                    UpdateHelper.downloadAndInstall(this, url, openInBrowser = isForce)
                }
            }
        }, 2000)
    }

    private fun refreshProStatus() {
    }

    override fun onResume() {
        super.onResume()
        
        refreshProStatus()
        
        // Update overlay state on resume in case user granted it from settings
        updatePermissionOverlay()

        if (checkPermission()) {
            val left = getPaneByType(0)
            val right = getPaneByType(1)
            
            val leftEmpty = left == null || left.getFileList().isEmpty() || !left.getViewModel().hasLoaded()
            val rightEmpty = right == null || right.getFileList().isEmpty() || !right.getViewModel().hasLoaded()
            
            // Critical: If they were never loaded because of permission, load them now
            if (leftEmpty || rightEmpty) {
                ZLog.i("MAIN: Permission granted, triggering loadInitialFiles (leftEmpty=$leftEmpty, rightEmpty=$rightEmpty)")
                loadInitialFiles()
            }
        }
        
        // MT Manager Style: Check for modified files when returning to foreground
        apkOperationManager.checkPendingModifications(activePane)
        showBuildFab()
        
        // Refresh UI behavior from settings
        applyBottomBarBehavior()
        
        // Refresh fragments to apply new folder customization settings
        leftPane?.refreshAdapter()
        rightPane?.refreshAdapter()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent) // MT Manager: Must update intent to handle new extras
        handleIntent(intent)
        
        val openFolder = intent.getStringExtra("open_folder")
        if (openFolder != null) {
            activePane?.loadFiles(File(openFolder))
        }
        
        val locatePath = intent.getStringExtra("locate_path")
        if (locatePath != null) {
            pendingLocatePath = locatePath
            pendingAutoOpen = intent.getBooleanExtra("is_resolved", false)
            checkPendingLocate()
        }
    }

    private fun handleIntent(intent: Intent) {
        ZLog.i("MAIN: Handling intent with action: ${intent.action}")
        
        // Handle specific "open_folder" extra first
        intent.getStringExtra("open_folder")?.let { path ->
            activePane?.loadFiles(File(path))
            return
        }

        val isResolved = intent.getBooleanExtra("is_resolved", false)
        val locatePath = intent.getStringExtra("locate_path")
        
        if (isResolved && locatePath != null) {
            ZLog.i("MAIN: Resolved deep link detected for $locatePath. Deferring to navigation-based opening.")
            // Do NOT call processFileModel here. Let locateFile handle it once navigated.
            return
        }

        val action = intent.action
        if (action == Intent.ACTION_VIEW || action == Intent.ACTION_SEND) {
            io.captain.tools.util.IntentHandler.handleFileIntent(this, intent) { fileModel ->
                if (fileModel != null) {
                    processFileModel(fileModel)
                }
            }
        }
    }

    private fun processFileModel(fileModel: io.captain.tools.model.FileModel) {
        val lowerName = fileModel.name.lowercase()
        val isAppFile = lowerName.endsWith(".apk") || lowerName.endsWith(".apks") || lowerName.endsWith(".xapk")
        val isPdf = lowerName.endsWith(".pdf")

        when {
            isAppFile -> {
                if (lowerName.endsWith(".apk")) {
                    val targetPane = activePane ?: leftPane
                    if (targetPane != null) {
                        apkOperationManager.showApkInfoDialog(fileModel, targetPane)
                    }
                } else {
                    io.captain.tools.util.FileRouter.open(this@MainActivity, fileModel, editorLauncher)
                }
            }
            isPdf -> {
                val pdfIntent = Intent(this@MainActivity, io.captain.tools.ui.common.PdfViewerActivity::class.java).apply {
                    putExtra("filePath", fileModel.path)
                }
                startActivity(pdfIntent)
            }
            else -> io.captain.tools.util.FileRouter.open(this@MainActivity, fileModel, editorLauncher)
        }
    }

    private fun loadInitialFiles() {
        val openFolder = intent.getStringExtra("open_folder")
        if (openFolder != null) {
            val path = File(openFolder)
            if (path.exists()) {
                getPaneByType(0)?.loadFiles(path)
                return
            }
        }

        // Default Load: Load start paths for both panes
        val leftPath = viewModel.getStartPath(true)?.let { File(it) }?.takeIf { it.exists() } 
            ?: Environment.getExternalStorageDirectory()
        val rightPath = viewModel.getStartPath(false)?.let { File(it) }?.takeIf { it.exists() } 
            ?: Environment.getExternalStorageDirectory()

        val left = getPaneByType(0)
        val right = getPaneByType(1)

        ZLog.i("MAIN: loadInitialFiles -> leftPane=$left, rightPane=$right")

        left?.loadFiles(leftPath)
        right?.loadFiles(rightPath)
    }

    private fun checkPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestPermission() {
        PermissionHelper.requestWithRationale(this, R.string.rationale_storage) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
                    manageFilesLauncher.launch(intent)
                } catch (e: Exception) {
                    manageFilesLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            } else ActivityCompat.requestPermissions(this, arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), 100)
        }
    }

    override fun onFileClicked(file: FileModel, fragment: FileFragment) {
        val startTime = System.currentTimeMillis()
        ZLog.d("⏱️ [Performance] onFileClicked: ${file.name} (isDir=${file.isDirectory})")
        
        // MT Manager Style: If clicking a result while in "Search Mode" in the pane
        val searchPrefix = getString(R.string.search)
        if (fragment.getViewModel().currentPathLabel.value?.contains(searchPrefix) == true && file.name != "..") {
            goToLocation(file, true)
            return
        }

        // STRICT FILTER DISMISSAL: Close filter UI and clear text when entering a folder
        if (binding.tilBottomFilter.visibility == View.VISIBLE && file.isDirectory) {
            binding.tilBottomFilter.visibility = View.GONE
            binding.bottomActionLayout.visibility = View.VISIBLE
            binding.etBottomFilter.text?.clear()
            activePane?.filter("")
        }

        if (file.isDirectory) {
            if (file.name == "..") {
                val zPath = fragment.getZipPath()
                if (zPath != null) {
                    if (zPath.isEmpty()) fragment.loadFiles(fragment.getCurrentDir()?.parentFile)
                    else {
                        var p = zPath
                        if (p.endsWith("/")) p = p.substring(0, p.length - 1)
                        val lastSlash = p.lastIndexOf('/')
                        val dir = fragment.getCurrentDir()
                        if (dir != null) {
                            fragment.loadZipContents(dir, if (lastSlash == -1) "" else p.substring(0, lastSlash + 1))
                        }
                    }
                } else fragment.loadFiles(fragment.getCurrentDir()?.parentFile)
            } else {
                val zPath = fragment.getZipPath()
                if (zPath != null) {
                    var internal = file.path
                    if (internal.contains("!")) {
                        internal = internal.substring(internal.indexOf('!') + 1)
                    }
                    if (internal.startsWith("/")) internal = internal.substring(1)

                    val dir = fragment.getCurrentDir()
                    if (dir != null) {
                        fragment.loadZipContents(dir, internal)
                    }
                } else fragment.loadFiles(file.realFile)
            }
        } else {
            val lowerName = file.name.lowercase()
            when {
                lowerName == "strings.xml" || lowerName == "string.xml" || lowerName == "string" || (lowerName.startsWith("string") && (lowerName.endsWith(".xml") || !lowerName.contains("."))) -> {
                    val dialog = showCustomMenuInternal(binding.drawerLayout)
                    val container = dialog.findViewById<ViewGroup>(R.id.menuContainer) ?: return
                    container.addMenuItemInternal(getString(R.string.open), R.drawable.ic_edit, ContextCompat.getColor(this, R.color.info)) {
                        dialog.dismiss()
                        FileRouter.open(this, file, editorLauncher)
                    }
                    container.addMenuItemInternal(getString(R.string.menu_manual_translate), R.drawable.ic_copy, ContextCompat.getColor(this, R.color.colorAccent)) {
                        dialog.dismiss()
                        showManualTranslationDialog(file, fragment)
                    }
                    dialog.show()
                }
                lowerName == "androidmanifest.xml" -> {
                    showManifestActionsDialog(file, fragment)
                }
                lowerName.endsWith(".zip") || lowerName.endsWith(".7z") || lowerName.endsWith(".jar") || 
                lowerName.contains(".tar.") || lowerName.endsWith(".gz") || lowerName.endsWith(".xz") || 
                lowerName.endsWith(".bz2") || lowerName.endsWith(".rar") -> showZipActionsDialog(file, fragment)
                lowerName.endsWith(".zapk") -> showZapkActionsDialog(file, fragment)
                lowerName.endsWith(".apks") || lowerName.endsWith(".xapk") -> {
                    FileRouter.open(this, file, editorLauncher)
                }
                lowerName.endsWith(".bak") -> showBackupActionsDialog(file, fragment)
                lowerName.endsWith(".apk") -> {
                    // Redirect AndroidManifest.xml inside an APK to the Professional Editor
                    if (file.path.contains("!") && file.name.equals("AndroidManifest.xml", ignoreCase = true)) {
                        val apkPath = file.path.split("!", limit = 2)[0]
                        showManifestActionsDialog(file, fragment)
                    } else {
                        // Always show APK info dialog for normal APK files.
                        apkOperationManager.showApkInfoDialog(file, fragment)
                    }
                }
                lowerName.endsWith(".mp4") || lowerName.endsWith(".mkv") || lowerName.endsWith(".avi") -> {
                    FileRouter.open(this, file, editorLauncher)
                }
                else -> FileRouter.open(this, file, editorLauncher)
            }
        }
    }

    override fun onFileLongClicked(file: FileModel, fragment: FileFragment) {
        showContextMenu(file, fragment)
    }

    override fun onPathChanged(path: String, fragment: FileFragment) {
        if (fragment == activePane) {
            updateToolbarPath(path)
            showBuildFab()
        }
    }

    override fun onFileListChanged(fragment: FileFragment) {
        if (fragment == activePane) {
            updateToolbarPath(fragment.getCurrentDir()?.absolutePath ?: "")
        }
    }

    override fun onActiveStateChanged(fragment: FileFragment) {
        if (activePane == fragment) return // Already active, avoid redundant work
        
        activePane = fragment
        val isLeft = fragment == leftPane || fragment.arguments?.getInt("pane_type", -1) == 0
        
        // Active Indicators (Top Accent Bar for active pane)
        binding.indicatorActiveLeft.visibility = if (isLeft) View.VISIBLE else View.GONE
        binding.indicatorActiveRight.visibility = if (isLeft) View.GONE else View.VISIBLE

        // Dark Overlay for Inactive Pane
        binding.overlayInactiveLeft.visibility = if (isLeft) View.GONE else View.VISIBLE
        binding.overlayInactiveRight.visibility = if (isLeft) View.VISIBLE else View.GONE

        // Keep divider line clean and dark (No bright white line!)
        binding.dividerLine.setBackgroundColor(Color.parseColor("#1C1C1C"))

        // Restore content opacity/alpha for clear readability
        val p0 = getPaneByType(0)
        val p1 = getPaneByType(1)
        if (isLeft) {
            p0?.view?.alpha = 1.0f
            p1?.view?.alpha = 0.85f
        } else {
            p0?.view?.alpha = 0.85f
            p1?.view?.alpha = 1.0f
        }

        observeActivePane(fragment)

        val displayPath = fragment.getCurrentDir()?.let {
            val zPath = fragment.getZipPath()
            if (zPath != null) it.name + (if (zPath.isEmpty()) "" else "!" + zPath)
            else it.absolutePath
        } ?: ""
        
        updateToolbarPath(displayPath)
    }

    internal fun getPaneByType(type: Int): FileFragment? {
        if (type == 0 && leftPane != null && leftPane?.isAdded == true) return leftPane
        if (type == 1 && rightPane != null && rightPane?.isAdded == true) return rightPane
        for (frag in supportFragmentManager.fragments) {
            if (frag is FileFragment && frag.arguments?.getInt("pane_type", -1) == type) {
                if (type == 0) leftPane = frag else rightPane = frag
                return frag
            }
        }
        return null
    }

    internal fun getOtherPane(pane: FileFragment): FileFragment? {
        val currentType = pane.arguments?.getInt("pane_type", -1) ?: -1
        val targetType = if (currentType == 0) 1 else if (currentType == 1) 0 else -1
        if (targetType != -1) {
            val found = getPaneByType(targetType)
            if (found != null) return found
        }

        for (frag in supportFragmentManager.fragments) {
            if (frag is FileFragment && frag != pane) {
                return frag
            }
        }
        return null
    }

    override fun requestSafPermission(uri: Uri) {
        safLauncher.launch(uri.getRequestSafIntent())
    }

    override fun onPasswordRequired(zipFile: File, subPath: String, fragment: FileFragment) {
        showEditTextDialogInternal(R.string.password_required, R.string.password_label, null) { password ->
            fragment.loadZipContents(zipFile, subPath, password)
        }
    }

    fun onPasswordRequired(zipFile: File, subPath: String, onPasswordEntered: (String) -> Unit) {
        showEditTextDialogInternal(R.string.password_required, R.string.password_label, null) { password ->
            onPasswordEntered(password)
        }
    }

    // ─── FileOperationHost Implementation (AI_RULES.md Decoupling) ───
    override fun notifyDirectoryChanged(path: String) {
        viewModel.notifyDirectoryChanged(path)
    }

    override fun markApkAsModified(apkPath: String) {
        apkOperationManager.markAsModified(apkPath)
    }

    override fun showSignApkDialog(apkPath: String, keyProfile: String, pane: FileFragment) {
        apkOperationManager.showSignApkDialog(apkPath, keyProfile, pane)
    }

    override fun requestPasswordForArchive(zipFile: File, subPath: String, onPasswordEntered: (String) -> Unit) {
        onPasswordRequired(zipFile, subPath, onPasswordEntered)
    }

    private var lastToolbarPath: String? = null

    private fun updateToolbarPath(path: String) {
        // Optimization: Avoid redundant layout passes if path hasn't changed
        if (lastToolbarPath == path) return
        lastToolbarPath = path

        val pane = activePane
        if (pane != null) {
            val stats = pane.getViewModel().fileStats.value ?: io.captain.tools.viewmodel.FilePaneViewModel.FileStats(0, 0)
            viewModel.updateToolbar(path, stats.folders, stats.files)
        } else {
            viewModel.updateToolbar(path, 0, 0)
        } 
    }

    private fun showBuildFab() {
    }

    private fun populateMenuHeader(dialog: com.google.android.material.bottomsheet.BottomSheetDialog, selected: List<FileModel>) {
        val dialogTitle = dialog.findViewById<TextView>(R.id.dialogTitle)
        val dialogSubtitle = dialog.findViewById<TextView>(R.id.dialogSubtitle)
        val headerIcon = dialog.findViewById<ImageView>(R.id.headerIcon)
        
        if (selected.size == 1) {
            dialogTitle?.text = selected[0].name
            dialogSubtitle?.text = if (selected[0].isDirectory) getString(R.string.folder) else selected[0].size.formatSize()
            headerIcon?.setImageResource(IconHelper.getFileIconRes(selected[0]))
        } else {
            dialogTitle?.text = getString(R.string.selected_items, selected.size)
            dialogSubtitle?.text = ""
            headerIcon?.setImageResource(R.drawable.ic_check)
        }
    }

    private fun showZapkActionsDialog(model: FileModel, pane: FileFragment) {
        val zipFile = net.lingala.zip4j.ZipFile(model.path)
        if (zipFile.isEncrypted) {
            val dialogView = android.view.LayoutInflater.from(this).inflate(R.layout.dialog_edit_text_modern, null)
            val et = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etDialogInput)
            val tvTitle = dialogView.findViewById<TextView>(R.id.tvDialogTitle)
            val btnPositive = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnPositive)
            val btnNegative = dialogView.findViewById<View>(R.id.btnNegative)
            
            tvTitle.text = getString(R.string.password_label)
            et.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            
            val alert = androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog).setView(dialogView).create()
            btnPositive.setOnClickListener {
                val pass = et.text.toString()
                // Validation: Try to read headers with the password
                try {
                    val z = net.lingala.zip4j.ZipFile(model.path)
                    if (pass.isNotEmpty()) z.setPassword(pass.toCharArray())
                    z.fileHeaders // This triggers a read and password check
                    
                    alert.dismiss()
                    showZapkMenuInternal(model, pane, pass)
                } catch (e: Exception) {
                    et.error = getString(R.string.wrong_password)
                    Toast.makeText(this, R.string.wrong_password, Toast.LENGTH_SHORT).show()
                }
            }
            btnNegative.setOnClickListener { alert.dismiss() }
            
            alert.show()
            
            alert.window?.let { window ->
                window.setLayout((resources.displayMetrics.widthPixels * 0.9).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
                window.setBackgroundDrawableResource(android.R.color.transparent)
            }
        } else {
            showZapkMenuInternal(model, pane, null)
        }
    }

    private fun showZapkMenuInternal(model: FileModel, pane: FileFragment, password: String?) {
        val dialog = showCustomMenuInternal(binding.drawerLayout)
        val gridContainer = dialog.findViewById<ViewGroup>(R.id.gridContainer) ?: return
        populateMenuHeader(dialog, listOf(model))

        gridContainer.addGridItemInternal(getString(R.string.btn_restore_backup), R.drawable.ic_save, ContextCompat.getColor(this, R.color.success)) {
            dialog.dismiss()
            apkOperationManager.restoreZapk(File(model.path), password, pane)
        }

        gridContainer.addGridItemInternal(getString(R.string.zip_view), R.drawable.ic_folder, ContextCompat.getColor(this, R.color.info)) {
            dialog.dismiss()
            model.realFile?.let { pane.loadZipContents(it, "", password) }
        }

        gridContainer.addGridItemInternal(getString(R.string.share), R.drawable.ic_share, ContextCompat.getColor(this, R.color.colorAccent)) {
            dialog.dismiss()
            try {
                val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.provider", File(model.path))
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/octet-stream"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(intent, getString(R.string.share)))
            } catch (e: Exception) {
                Toast.makeText(this, "Sharing failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    private fun showZipActionsDialog(model: FileModel, pane: FileFragment) {
        val dialog = showCustomMenuInternal(binding.drawerLayout)
        val gridContainer = dialog.findViewById<ViewGroup>(R.id.gridContainer) ?: return
        
        populateMenuHeader(dialog, listOf(model))
        
        val lowerName = model.name.lowercase()
        // Policy: Disable APK archive browsing
        if (!lowerName.endsWith(".apk")) {
            gridContainer.addGridItemInternal(getString(R.string.zip_view), R.drawable.ic_folder, ContextCompat.getColor(this, R.color.info)) {
                dialog.dismiss()
                model.realFile?.let { pane.loadZipContents(it, "") }
            }
        }
        
        gridContainer.addGridItemInternal(getString(R.string.zip_extract_here), R.drawable.ic_apk, ContextCompat.getColor(this, R.color.success)) {
            dialog.dismiss()
            val destDir = pane.getCurrentDir()
            if (destDir != null) {
                fileOperationManager.extractZip(model, destDir, pane)
            }
        }
        
        gridContainer.addGridItemInternal(getString(R.string.zip_extract_to_custom), R.drawable.ic_move, ContextCompat.getColor(this, R.color.warning)) {
            dialog.dismiss()
            val otherPane = getOtherPane(pane)
            val targetDir = otherPane?.getCurrentDir()
            if (targetDir != null) {
                fileOperationManager.extractZip(model, targetDir, otherPane)
            } else {
                Toast.makeText(this, R.string.err_target_pane_not_available, Toast.LENGTH_SHORT).show()
            }
        }
        
        // Hide the grid divider if list container below it will be empty
        dialog.findViewById<View>(R.id.gridDivider)?.visibility = View.GONE
        
        dialog.show()
    }

    private fun showAddDialog() {
        val dialog = showCustomMenuInternal(binding.drawerLayout)
        val container = dialog.findViewById<ViewGroup>(R.id.menuContainer) ?: return
        container.addMenuItemInternal(getString(R.string.new_file), R.drawable.ic_add, ContextCompat.getColor(this, R.color.colorAccent)) {
            dialog.dismiss()
            activePane?.getCurrentDir()?.let { activePane?.let { pane -> fileOperationManager.createItem(it, pane, false) } }
        }
        container.addMenuItemInternal(getString(R.string.new_folder), R.drawable.ic_folder, ContextCompat.getColor(this, R.color.warning)) {
            dialog.dismiss()
            activePane?.getCurrentDir()?.let { activePane?.let { pane -> fileOperationManager.createItem(it, pane, true) } }
        }
        dialog.show()
    }

    private fun showManualTranslationDialog(fileModel: FileModel, fragment: FileFragment) {
        val dialog = showCustomMenuInternal(binding.drawerLayout)
        val container = dialog.findViewById<ViewGroup>(R.id.menuContainer) ?: return
        
        container.addMenuItemInternal(getString(R.string.btn_export_txt), R.drawable.ic_zip, ContextCompat.getColor(this, R.color.info)) {
            dialog.dismiss()
            val exportedFile = ManualTranslationHelper.exportNumberedStringsToFile(this, fileModel)
            if (exportedFile != null) {
                // Share the file so user can easily send it to AI or save it
                val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.provider", exportedFile)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(shareIntent, getString(R.string.share)))
            }
        }
        
        container.addMenuItemInternal(getString(R.string.btn_import_txt), R.drawable.ic_save, ContextCompat.getColor(this, R.color.success)) {
            dialog.dismiss()
            lastTargetFileModel = fileModel
            lastTargetFragment = fragment
            pickTranslationLauncher.launch("text/plain")
        }
        dialog.show()
    }

    private fun showBackupActionsDialog(fileModel: FileModel, fragment: FileFragment) {
        val dialog = showCustomMenuInternal(binding.drawerLayout)
        val gridContainer = dialog.findViewById<ViewGroup>(R.id.gridContainer) ?: return
        
        populateMenuHeader(dialog, listOf(fileModel))
        
        gridContainer.addGridItemInternal(getString(R.string.open), R.drawable.ic_edit, ContextCompat.getColor(this, R.color.info)) {
            dialog.dismiss()
            FileRouter.open(this, fileModel, editorLauncher)
        }
        
        gridContainer.addGridItemInternal(getString(R.string.btn_restore_backup), R.drawable.ic_save, ContextCompat.getColor(this, R.color.warning)) {
            dialog.dismiss()
            val originalName = fileModel.name.removeSuffix(".bak")
            showModernAlertInternal(
                R.string.btn_restore_backup,
                getString(R.string.confirm_restore_msg, originalName),
                R.string.yes
            ) {
                try {
                    val backupFile = fileModel.realFile ?: File(fileModel.path)
                    val originalFile = File(backupFile.parent, originalName)
                    
                    if (backupFile.exists()) {
                        backupFile.copyTo(originalFile, overwrite = true)
                        Toast.makeText(this, R.string.msg_restore_success, Toast.LENGTH_SHORT).show()
                        fragment.refresh()
                    }
                } catch (e: Exception) {
                    showModernAlertInternal(R.string.error_title, getString(R.string.error_prefix, e.message), R.string.ok)
                }
            }
        }
        
        dialog.findViewById<View>(R.id.gridDivider)?.visibility = View.GONE
        
        dialog.show()
    }

    internal fun showContextMenu(model: FileModel, pane: FileFragment) {
        if (model.name == "..") return
        if (!pane.getSelectedPaths().contains(model.path)) {
            pane.getSelectedPaths().add(model.path)
            pane.refreshAdapter()
        }
        val selected = pane.getFileList().filter { pane.getSelectedPaths().contains(it.path) }
        val dialog = showCustomMenuInternal(binding.drawerLayout)
        val container = dialog.findViewById<ViewGroup>(R.id.menuContainer) ?: return
        val gridContainer = dialog.findViewById<ViewGroup>(R.id.gridContainer) ?: return
        
        // --- Populate Header ---
        populateMenuHeader(dialog, selected)

        val isInsideArchive = pane.getZipPath() != null
        
        // Hide Delete/Rename/Move if inside non-editable archive
        // For simplicity, within any archive, we restrict to Copy/Extract as requested
        val canModify = !isInsideArchive || (model.realFile?.name?.lowercase()?.endsWith(".apk") == true || model.realFile?.name?.lowercase()?.endsWith(".zip") == true)

        // --- Populate Grid (Primary Actions) ---
        if (isInsideArchive) {
            // Streamlined actions for archives as requested
            gridContainer.addGridItemInternal(getString(R.string.zip_extract_here), R.drawable.ic_apk, ContextCompat.getColor(this, R.color.success)) {
                dialog.dismiss()
                val targetDir = pane.getCurrentDir()?.parentFile
                if (targetDir != null) {
                    fileOperationManager.extractItemsFromZip(selected, targetDir, pane, pane.getViewModel().zipPassword)
                }
            }
            
            gridContainer.addGridItemInternal(getString(R.string.zip_extract_to_custom), R.drawable.ic_move, ContextCompat.getColor(this, R.color.warning)) {
                dialog.dismiss()
                val otherPane = getOtherPane(pane)
                val targetDir = otherPane?.getCurrentDir()
                if (targetDir != null) {
                    fileOperationManager.extractItemsFromZip(selected, targetDir, pane, pane.getViewModel().zipPassword)
                } else {
                    Toast.makeText(this, R.string.err_target_pane_not_available, Toast.LENGTH_SHORT).show()
                }
            }

            if (canModify) {
                gridContainer.addGridItemInternal(getString(R.string.delete), R.drawable.ic_delete, ContextCompat.getColor(this, R.color.error)) {
                    dialog.dismiss()
                    fileOperationManager.deleteFiles(selected, pane)
                }

                if (selected.size == 1) {
                    gridContainer.addGridItemInternal(getString(R.string.rename), R.drawable.ic_edit, ContextCompat.getColor(this, R.color.warning)) {
                        dialog.dismiss()
                        fileOperationManager.renameFile(selected[0], pane)
                    }
                }
            }

            gridContainer.addGridItemInternal(getString(R.string.copy), R.drawable.ic_copy, ContextCompat.getColor(this, R.color.info)) {
                dialog.dismiss()
                fileOperationManager.copyMoveFiles(selected, pane, getOtherPane(pane), true)
            }
        } else {
            if (canModify) {
                gridContainer.addGridItemInternal(getString(R.string.delete), R.drawable.ic_delete, ContextCompat.getColor(this, R.color.error)) {
                    dialog.dismiss()
                    fileOperationManager.deleteFiles(selected, pane)
                }

                if (selected.size == 1) {
                    gridContainer.addGridItemInternal(getString(R.string.rename), R.drawable.ic_edit, ContextCompat.getColor(this, R.color.warning)) {
                        dialog.dismiss()
                        fileOperationManager.renameFile(selected[0], pane)
                    }
                }
            }

            gridContainer.addGridItemInternal(getString(R.string.copy), R.drawable.ic_copy, ContextCompat.getColor(this, R.color.success)) {
                dialog.dismiss()
                fileOperationManager.copyMoveFiles(selected, pane, getOtherPane(pane), true)
            }

            if (canModify) {
                gridContainer.addGridItemInternal(getString(R.string.move), R.drawable.ic_move, ContextCompat.getColor(this, R.color.info)) {
                    dialog.dismiss()
                    fileOperationManager.copyMoveFiles(selected, pane, getOtherPane(pane), false)
                }
            }
        }
        
        // Hide grid divider if grid is empty (shouldn't happen for regular files)
        if (gridContainer.childCount == 0) {
            dialog.findViewById<View>(R.id.gridDivider)?.visibility = View.GONE
        }

        // --- Populate List (Secondary Actions) ---
        
        if (selected.size == 1 && !selected[0].isDirectory && canModify) {
            container.addMenuItemInternal(getString(R.string.open_with), R.drawable.ic_edit, ContextCompat.getColor(this, R.color.info)) {
                dialog.dismiss()
                FileRouter.openWith(this, selected[0])
            }
        }

        if (selected.size == 1 && !isInsideArchive && (model.name.endsWith(".7z") || model.name.endsWith(".rar") || model.name.endsWith(".zip"))) {
            container.addMenuItemInternal(getString(R.string.repair_archive), R.drawable.ic_save, ContextCompat.getColor(this, R.color.success)) {
                dialog.dismiss()
                Toast.makeText(this, "Repairing archive...", Toast.LENGTH_SHORT).show()
            }
        }

        if (!isInsideArchive) {
            container.addMenuItemInternal(getString(R.string.compress), R.drawable.ic_zip, ContextCompat.getColor(this, R.color.colorAccent)) {
                dialog.dismiss()
                fileOperationManager.compressFiles(selected, pane)
            }
        }

        // --- Archive Integration ---
        if (isInsideArchive) {
            // Already handled in grid for archive view
        } else {
            // We are in a normal folder, check if other side is a ZIP (and not APK)
            val otherPane = getOtherPane(pane)
            val otherDirName = otherPane?.getCurrentDir()?.name?.lowercase() ?: ""
            if (otherPane?.getZipPath() != null && (otherDirName.endsWith(".zip") || otherDirName.endsWith(".jar"))) {
                container.addMenuItemInternal(getString(R.string.add_to_archive), R.drawable.ic_add, ContextCompat.getColor(this, R.color.success)) {
                    dialog.dismiss()
                    val targetZip = otherPane.getCurrentDir()
                    if (targetZip != null) {
                        fileOperationManager.addItemsToArchive(selected, targetZip, otherPane)
                    }
                }
            }
        }

        if (selected.size == 1) {
            val selName = selected[0].name.lowercase()
            if (selName == "strings.xml" || selName == "string.xml" || selName == "string" || (selName.startsWith("string") && (selName.endsWith(".xml") || !selName.contains(".")))) {
                container.addMenuItemInternal(getString(R.string.menu_manual_translate), R.drawable.ic_copy, ContextCompat.getColor(this, R.color.colorAccent)) {
                    dialog.dismiss()
                    showManualTranslationDialog(selected[0], pane)
                }
            }
        }

        // --- Vault Shortcut ---
        if (!isInsideArchive) {
            container.addMenuItemInternal(getString(R.string.secure_vault), R.drawable.ic_lock, ContextCompat.getColor(this, R.color.error)) {
                dialog.dismiss()
                
                val vaultDialogView = layoutInflater.inflate(R.layout.dialog_vault_choice, null)
                val vaultDialog = com.google.android.material.bottomsheet.BottomSheetDialog(this)
                vaultDialog.setContentView(vaultDialogView)
                
                vaultDialogView.findViewById<View>(R.id.cardMoveVault).setOnClickListener {
                    vaultDialog.dismiss()
                    fileOperationManager.addToVault(selected, pane, false)
                }
                
                vaultDialogView.findViewById<View>(R.id.cardCopyVault).setOnClickListener {
                    vaultDialog.dismiss()
                    fileOperationManager.addToVault(selected, pane, true)
                }
                
                vaultDialogView.findViewById<View>(R.id.btnCancel).setOnClickListener {
                    vaultDialog.dismiss()
                }
                
                vaultDialog.show()
            }
        }

        // Add Clean option if all selected items are directories and not inside ZIP
        if (selected.all { it.isDirectory } && pane.getZipPath() == null) {
            container.addMenuItemInternal(getString(R.string.clean_folder), R.drawable.ic_delete, ContextCompat.getColor(this, R.color.warning)) {
                dialog.dismiss()
                fileOperationManager.cleanFolders(selected, pane)
            }
        }
        
        // Properties (Always at the bottom)
        if (selected.size == 1) {
            container.addDividerInternal()
            
            container.addMenuItemInternal(getString(R.string.properties), R.drawable.ic_info, ContextCompat.getColor(this, R.color.info)) {
                dialog.dismiss()
                io.captain.tools.ui.dialog.PropertiesDialog.show(this, selected[0])
            }
        }

        dialog.show()
    }

    internal fun handleVaultClick() {
        if (VaultSecurityUtils.isVaultInitialized(this)) {
            startActivity(Intent(this, VaultLoginActivity::class.java))
        } else {
            startActivity(Intent(this, VaultSetupActivity::class.java))
        }
    }

    private fun showPathDropdownMenu(anchor: View) {
        val popupView = layoutInflater.inflate(R.layout.layout_path_dropdown_menu, null)
        val popup = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        popup.setContentView(popupView)

        val currentPath = activePane?.getCurrentDir()?.absolutePath ?: return
        val isLeft = activePane == leftPane
        val settings = SettingsManager(this)

        // 1. Setup "Start Here" item
        val ivStartIcon = popupView.findViewById<ImageView>(R.id.ivStartIcon)
        val tvStartTitle = popupView.findViewById<TextView>(R.id.tvStartTitle)
        if (viewModel.isPathSaved(currentPath, isLeft)) {
            tvStartTitle.setText(R.string.cancel_start_here)
            ivStartIcon.setImageResource(R.drawable.ic_delete)
            ivStartIcon.imageTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#F44336"))
        }

        popupView.findViewById<View>(R.id.itemStartHere).setOnClickListener {
            saveStartPaths()
            popup.dismiss()
        }

        // 2. Setup "Show Hidden" item
        val switchHidden = popupView.findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.switchHidden)
        switchHidden.isChecked = settings.isShowHiddenFilesEnabled
        popupView.findViewById<View>(R.id.itemShowHidden).setOnClickListener {
            val newState = !settings.isShowHiddenFilesEnabled
            settings.isShowHiddenFilesEnabled = newState
            switchHidden.isChecked = newState
            leftPane?.refresh()
            rightPane?.refresh()
            popup.dismiss()
        }

        // 3. Setup "Select All" item
        val tvSelectTitle = popupView.findViewById<TextView>(R.id.tvSelectTitle)
        val ivSelectIcon = popupView.findViewById<ImageView>(R.id.ivSelectIcon)
        val hasSelection = activePane?.getSelectedPaths()?.isNotEmpty() ?: false
        if (hasSelection) {
            tvSelectTitle.setText(R.string.menu_deselect_all)
            ivSelectIcon.setImageResource(R.drawable.ic_close_small)
        }

        popupView.findViewById<View>(R.id.itemSelectAll).setOnClickListener {
            activePane?.let { pane ->
                if (pane.getSelectedPaths().isNotEmpty()) pane.clearSelection() else pane.selectAll()
            }
            popup.dismiss()
        }

        // 4. Setup Customization item
        popupView.findViewById<View>(R.id.itemCustomization).setOnClickListener {
            popup.dismiss()
            if (SubscriptionManager.isPro(this)) {
                startActivity(Intent(this, io.captain.tools.ui.common.CustomizationActivity::class.java))
            } else {
                showProLockDialog(R.string.pro_customization_title_lux, R.string.pro_customization_msg_lux)
            }
        }

        popup.show()
    }

    private fun updateStartHereMenuItem() {
        // Method kept for legacy or other updates if needed, but logic moved to showPathDropdownMenu
    }

    private fun saveStartPaths() {
        val currentPath = activePane?.getCurrentDir()?.absolutePath ?: return
        val isLeft = activePane == leftPane
        
        val wasSaved = viewModel.isPathSaved(currentPath, isLeft)
        viewModel.toggleStartPath(currentPath, isLeft)
        
        Toast.makeText(this, if (wasSaved) R.string.start_path_cleared else R.string.start_path_saved, Toast.LENGTH_SHORT).show()
    }

    private fun openDefaultTextFile() {
        val intent = Intent(this, TextEditorActivityV2::class.java).apply {
            putExtra("isNewFile", true)
        }
        editorLauncher.launch(intent)
    }

    internal fun goToLocation(file: FileModel, openFile: Boolean) {
        val fragment = activePane ?: return
        val target = file.realFile ?: File(file.path)
        
        if (file.isDirectory) {
            fragment.loadFiles(target)
        } else {
            val parent = target.parentFile
            if (parent != null) {
                // 1. Tell ViewModel to highlight this file after loading
                fragment.getViewModel().setLastNavigatedFrom(file.path)
                // 2. Load the parent directory
                fragment.loadFiles(parent)
                
                // 3. If openFile is true, open the file after a short delay to allow UI to settle
                if (openFile) {
                    Handler(Looper.getMainLooper()).postDelayed({
                        FileRouter.open(this, file, editorLauncher)
                    }, 400)
                }
            } else {
                // Fallback: just open the file if parent is somehow null
                if (openFile) FileRouter.open(this, file, editorLauncher)
            }
        }
    }

    fun getActiveViewModel(): io.captain.tools.viewmodel.FilePaneViewModel? = activePane?.getViewModel()
    fun getMainViewModel(): MainViewModel = viewModel
    
    fun navigateToFile(path: String) {
        // If path contains !, it's an internal file
        if (path.contains("!")) {
            val parts = path.split("!", limit = 2)
            val apkFile = File(parts[0])
            val internalPath = parts[1]
            
            // MT Manager Style: Navigate to PARENT folder and highlight the file
            if (internalPath.contains("/")) {
                val lastSlash = internalPath.lastIndexOf('/')
                val folderPath = internalPath.substring(0, lastSlash + 1)
                
                // Set highlight in ViewModel before loading
                activePane?.getViewModel()?.setLastNavigatedFrom(path)
                activePane?.loadZipContents(apkFile, folderPath, null)
            } else {
                // Root level file
                activePane?.getViewModel()?.setLastNavigatedFrom(path)
                activePane?.loadZipContents(apkFile, "", null)
            }
        } else {
            val file = FileModel(File(path))
            goToLocation(file, false)
        }
    }

    override fun getModifiedPaths(): Set<String> = apkOperationManager.getModifiedPaths()
    fun getApkOpManager(): ApkOperationManager = apkOperationManager
    override fun getThumbnailCache(): LruCache<String, Bitmap>? = thumbnailCache
    override fun getThumbnailExecutor(): ExecutorService = thumbnailExecutor
    override fun getIconCacheDir(): File = iconCacheDir
    override fun getSettingsManager(): SettingsManager = settingsManager

    private fun setupThermalMonitoring() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            thermalListener = PowerManager.OnThermalStatusChangedListener { status ->
                io.captain.tools.core.NativeEngine.updateThermalStatus(status)
            }
            thermalListener?.let { powerManager.addThermalStatusListener(it) }
        }
    }

    private fun showQuickFilterPresets() {
        val presets = arrayOf(".apk", ".zip", ".jpg", ".png", ".txt", ".mp4", "Clear Filter")
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Quick Filter")
            .setItems(presets) { _, which ->
                val selected = presets[which]
                if (selected == "Clear Filter") {
                    binding.tilBottomFilter.visibility = View.GONE
                    binding.etBottomFilter.text?.clear()
                    activePane?.filter("")
                } else {
                    binding.tilBottomFilter.visibility = View.VISIBLE
                    binding.etBottomFilter.setText(selected)
                    activePane?.filter(selected)
                }
            }
            .show()
    }

    private fun startQuickReels() {
        if (!checkPermission()) {
            requestPermission()
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            val videoPaths = mutableListOf<String>()
            val projection = arrayOf(android.provider.MediaStore.Video.Media.DATA)
            val sortOrder = "${android.provider.MediaStore.Video.Media.DATE_MODIFIED} DESC"
            
            try {
                contentResolver.query(
                    android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    projection, null, null, sortOrder
                )?.use { cursor ->
                    val dataIdx = cursor.getColumnIndexOrThrow(android.provider.MediaStore.Video.Media.DATA)
                    while (cursor.moveToNext()) {
                        val path = cursor.getString(dataIdx)
                        if (path != null && java.io.File(path).exists()) {
                            videoPaths.add(path)
                        }
                    }
                }
            } catch (e: Exception) {
                io.captain.tools.util.ZLog.e("MainActivity: Failed querying video paths for reels", e)
            }

            withContext(Dispatchers.Main) {
                if (videoPaths.isNotEmpty()) {
                    val recommendationManager = io.captain.tools.core.video.ReelsRecommendationManager(this@MainActivity)
                    val rankedPaths = recommendationManager.getRankedVideos(videoPaths)
                    
                    val intent = Intent(this@MainActivity, io.captain.tools.ui.common.VideoViewerActivity::class.java).apply {
                        putStringArrayListExtra("video_list", ArrayList(rankedPaths))
                        putExtra("current_index", 0)
                    }
                    startActivity(intent)
                    // High-End Finish: Override with custom cinematic animation
                    overridePendingTransition(R.anim.zoom_enter, R.anim.zoom_exit)
                } else {
                    Toast.makeText(this@MainActivity, R.string.no_media_found, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showManifestActionsDialog(file: FileModel, fragment: FileFragment) {
        val dialog = showCustomMenuInternal(binding.drawerLayout)
        val container = dialog.findViewById<ViewGroup>(R.id.menuContainer) ?: return
        
        container.addMenuItemInternal(getString(R.string.professional_editor), R.drawable.ic_edit, ContextCompat.getColor(this, R.color.info)) {
            dialog.dismiss()
            if (file.path.contains("!")) {
                val apkPath = file.path.split("!", limit = 2)[0]
                val intent = Intent(this, io.captain.tools.ui.editor.ManifestEditorActivity::class.java).apply {
                    data = Uri.fromFile(java.io.File(apkPath))
                    action = Intent.ACTION_VIEW
                }
                editorLauncher.launch(intent)
            } else {
                FileRouter.open(this, file, editorLauncher)
            }
        }
        
        container.addMenuItemInternal(getString(R.string.quick_edit), R.drawable.ic_save, ContextCompat.getColor(this, R.color.success)) {
            dialog.dismiss()
            val intent = Intent(this, io.captain.tools.ui.editor.ManifestQuickEditActivity::class.java).apply {
                putExtra("filePath", file.path)
            }
            editorLauncher.launch(intent)
        }
        
        dialog.show()
    }

    override fun onDestroy() {
        // 1. System Logic Cleanup
        systemController.cleanup(this)

        // 2. Thumbnail Cache Evacuation
        thumbnailCache?.evictAll()
        thumbnailCache = null

        // 3. Update Receiver Cleanup
        UpdateHelper.cleanup(this)

        // 4. ZApp reference cleanup
        ZApp.setMainActivity(null)

        super.onDestroy()
    }
}
