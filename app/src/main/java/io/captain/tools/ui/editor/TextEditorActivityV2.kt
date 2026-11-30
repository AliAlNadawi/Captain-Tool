package io.captain.tools.ui.editor

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.viewpager2.widget.ViewPager2
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.google.android.material.tabs.TabLayoutMediator
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivityTextEditorV2Binding
import io.captain.tools.ui.editor.adapter.EditorTabAdapter
import io.captain.tools.ui.editor.model.EditorTabModel
import io.captain.tools.ui.editor.viewmodel.EditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@dagger.hilt.android.AndroidEntryPoint
class TextEditorActivityV2 : AppCompatActivity() {

    private lateinit var binding: ActivityTextEditorV2Binding
    private lateinit var viewModel: EditorViewModel
    private lateinit var tabAdapter: EditorTabAdapter
    private var searchOverlay: io.captain.tools.ui.editor.component.SearchOverlay? = null
    
    private var pendingSaveContent: String? = null
    private var pendingSaveTabId: String? = null
    private var pendingSaveFileName: String? = null

    private val explorerLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val path = result.data?.getStringExtra("selectedPath")
            if (path != null) openFile(File(path))
        }
    }

    private val directoryPickerLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val dirPath = result.data?.getStringExtra("selectedPath")
            if (dirPath != null && pendingSaveContent != null && pendingSaveTabId != null) {
                val fileName = pendingSaveFileName ?: viewModel.getTab(pendingSaveTabId!!)?.title ?: "Untitled.txt"
                performFinalSave(File(dirPath), pendingSaveTabId!!, pendingSaveContent!!, fileName)
            }
        }
    }

    private val apkBuildMap = HashMap<String, String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityTextEditorV2Binding.inflate(layoutInflater)
        setContentView(binding.root)

        viewModel = ViewModelProvider(this)[EditorViewModel::class.java]
        searchOverlay = io.captain.tools.ui.editor.component.SearchOverlay(binding.searchOverlay.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.editorDrawerLayout) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.appBar.setPadding(0, systemBars.top, 0, 0)
            binding.symbolBar.setPadding(0, 0, 0, systemBars.bottom)
            
            // Targeted fix: apply top padding to the drawer's content container
            binding.sideDrawer.findViewById<View>(R.id.drawerRoot)?.setPadding(0, systemBars.top, 0, 0)
            
            insets
        }

        setupToolbar()
        setupViewPager()
        setupDrawers()
        observeViewModel()

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.editorDrawerLayout.isDrawerOpen(GravityCompat.START)) {
                    binding.editorDrawerLayout.closeDrawer(GravityCompat.START)
                    return
                }
                
                if (searchOverlay?.isVisible() == true) {
                    searchOverlay?.hide()
                    return
                }

                if (viewModel.hasUnsavedChanges()) {
                    showUnsavedChangesDialog { 
                        finishWithResult()
                    }
                } else {
                    finishWithResult()
                }
            }
        })
        
        val initialPaths = intent.getStringArrayListExtra("filePaths")
        if (!initialPaths.isNullOrEmpty()) {
            initialPaths.forEach { openFile(File(it)) }
        } else {
            val initialPath = intent.getStringExtra("filePath")
            val originalPath = intent.getStringExtra("originalPath")
            if (initialPath != null) {
                openFile(File(initialPath), originalPath)
            } else if (viewModel.openTabs.value.isEmpty()) {
                // Create a default empty file to allow immediate typing only if no tabs are open
                val defaultFile = File(cacheDir, "Untitled.txt")
                if (!defaultFile.exists()) defaultFile.writeText("")
                openFile(defaultFile)
            }
        }
    }

    fun setViewPagerInputEnabled(enabled: Boolean) {
        if (::binding.isInitialized) {
            binding.editorViewPager.isUserInputEnabled = enabled
        }
    }

    private fun showUnsavedChangesDialog(onExit: () -> Unit) {
        androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle(R.string.save_changes_title)
            .setMessage(R.string.save_confirm_message)
            .setPositiveButton(R.string.save_all) { _, _ ->
                saveAllTabs { onExit() }
            }
            .setNegativeButton(R.string.exit_directly) { _, _ ->
                onExit()
            }
            .setNeutralButton(R.string.cancel, null)
            .show()
    }

    private fun finishWithResult() {
        if (apkBuildMap.isNotEmpty()) {
            val intent = Intent()
            intent.putExtra("build_map", apkBuildMap)
            setResult(RESULT_OK, intent)
        }
        finish()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        binding.toolbar.setNavigationIcon(R.drawable.ic_menu)
        binding.toolbar.setNavigationOnClickListener {
            binding.editorDrawerLayout.openDrawer(GravityCompat.START)
        }
    }

    private fun setupDrawers() {
        supportFragmentManager.beginTransaction()
            .replace(R.id.drawerContentContainer, ProjectExplorerFragment())
            .commit()

        binding.drawerTabLayout.addTab(binding.drawerTabLayout.newTab().setText("Files"))
        binding.drawerTabLayout.addTab(binding.drawerTabLayout.newTab().setText("Tabs"))

        binding.drawerTabLayout.addOnTabSelectedListener(object : com.google.android.material.tabs.TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: com.google.android.material.tabs.TabLayout.Tab) {
                val frag = if (tab.position == 0) ProjectExplorerFragment() else FragmentTabManager()
                supportFragmentManager.beginTransaction()
                    .replace(R.id.drawerContentContainer, frag)
                    .commit()
            }
            override fun onTabUnselected(tab: com.google.android.material.tabs.TabLayout.Tab) {}
            override fun onTabReselected(tab: com.google.android.material.tabs.TabLayout.Tab) {}
        })

        binding.editorDrawerLayout.addDrawerListener(object : androidx.drawerlayout.widget.DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerOpened(drawerView: View) {
                val currentFrag = supportFragmentManager.findFragmentById(R.id.drawerContentContainer)
                if (currentFrag is FragmentTabManager) {
                    currentFrag.refreshList()
                }
            }
        })
    }

    private fun setupViewPager() {
        tabAdapter = EditorTabAdapter(this, emptyList())
        binding.editorViewPager.adapter = tabAdapter
        
        TabLayoutMediator(binding.tabLayout, binding.editorViewPager) { tab, position ->
            tab.text = viewModel.openTabs.value[position].title
        }.attach()
        
        binding.editorViewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                val tabs = viewModel.openTabs.value
                if (position >= 0 && position < tabs.size) {
                    val tab = tabs[position]
                    viewModel.setActiveTab(tab.id)
                    updateUIForTab(tab)
                }
            }
        })
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            viewModel.openTabs.collectLatest { tabs ->
                tabAdapter.updateTabs(tabs)
                if (tabs.isEmpty()) {
                    binding.tvCurrentFileName.text = getString(R.string.nothing)
                }
                
                // Refresh Tab Layout text (for modified markers)
                for (i in tabs.indices) {
                    binding.tabLayout.getTabAt(i)?.let { t ->
                        val title = if (tabs[i].isModified) "${tabs[i].title} *" else tabs[i].title
                        if (t.text != title) t.text = title
                    }
                }
            }
        }

        lifecycleScope.launch {
            viewModel.activeTabId.collectLatest { id ->
                val tabs = viewModel.openTabs.value
                val index = tabs.indexOfFirst { it.id == id }
                if (index != -1 && binding.editorViewPager.currentItem != index) {
                    binding.editorViewPager.setCurrentItem(index, false)
                }
                
                if (index != -1) {
                    val tab = tabs[index]
                    updateUIForTab(tab)
                    updateSymbolBar(tab)
                    
                    // Update search overlay target
                    getActiveFragment()?.getEditor()?.let { editor ->
                        searchOverlay?.setEditor(editor)
                    }
                }
            }
        }
    }

    private fun updateSymbolBar(tab: EditorTabModel) {
        binding.symbolContainer.removeAllViews()
        val ext = tab.file.extension.lowercase()
        val symbols = when (ext) {
            "smali" -> arrayOf(
                "v0" to "v0", "v1" to "v1", "p0" to "p0", "p1" to "p1",
                "{}" to "{\n    \n}", "()" to "()", "[]" to "[]",
                ";" to ";", ":" to ":", "." to ".", "," to ",",
                "=" to "=", "->" to "->",
                ".meth" to ".method public \n\n.end method",
                ".field" to ".field private ",
                "invoke" to "invoke-virtual {p0}, ",
                "const" to "const/4 v0, 0x1",
                "return" to "return-void",
                "if" to "if-eqz v0, :label",
                "goto" to "goto :label"
            )
            "xml", "axml" -> arrayOf(
                "<" to "<", ">" to ">", "/" to "/", "\"" to "\"",
                "=" to "=", ":" to ":", "@" to "@",
                "app:" to "app:", "android:" to "android:",
                "layout" to "android:layout_width=\"\" android:layout_height=\"\"",
                "id" to "android:id=\"@+id/\"",
                "style" to "style=\"\"",
                "text" to "android:text=\"\"",
                "src" to "android:src=\"@drawable/\""
            )
            else -> arrayOf(
                "{" to "{", "}" to "}", "(" to "(", ")" to ")",
                "[" to "[", "]" to "]", ";" to ";", ":" to ":",
                "." to ".", "," to ",", "=" to "=", "+" to "+",
                "-" to "-", "*" to "*", "/" to "/"
            )
        }

        symbols.forEach { (label, snippet) ->
            val btn = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
                text = label
                setTextColor(android.graphics.Color.parseColor("#80D8FF"))
                minWidth = 0
                setPadding(30, 0, 30, 0)
                textSize = 12f
                isAllCaps = false
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setOnClickListener {
                    getActiveFragment()?.getEditor()?.insertText(snippet, snippet.length)
                }
            }
            binding.symbolContainer.addView(btn)
        }
    }


    private fun showGoToLineDialog() {
        val dialog = GoToLineDialogFragment()
        dialog.setOnGoToLineListener { line ->
            getActiveFragment()?.getEditor()?.let { editor ->
                val total = editor.text.lineCount
                val target = (line - 1).coerceIn(0, total - 1)
                editor.setSelection(target, 0)
                editor.ensureSelectionVisible()
            }
        }
        dialog.show(supportFragmentManager, "goto_line")
    }


    fun openFile(file: File, originalPath: String? = null) {
        viewModel.addTab(file, originalPath)
        
        // Initial setup for the first tab
        lifecycleScope.launch {
            // Wait for fragment to be attached
            kotlinx.coroutines.delay(200)
            getActiveFragment()?.getEditor()?.let { editor ->
                searchOverlay?.setEditor(editor)
            }
        }
    }

    fun getOpenTabs(): List<EditorTabModel> = viewModel.openTabs.value

    fun selectTab(tab: EditorTabModel) {
        viewModel.setActiveTab(tab.id)
        closeDrawers()
    }

    fun closeTab(tab: EditorTabModel) {
        if (tab.isModified) {
            androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle(R.string.save_changes_title)
                .setMessage("Tab \"${tab.title}\" has unsaved changes. Close anyway?")
                .setPositiveButton(R.string.yes) { _, _ -> viewModel.removeTab(tab.id) }
                .setNegativeButton(R.string.no, null)
                .show()
        } else {
            viewModel.removeTab(tab.id)
        }
    }

    fun saveAllTabs(onComplete: (() -> Unit)? = null) {
        val modifiedTabs = viewModel.openTabs.value.filter { it.isModified }
        if (modifiedTabs.isEmpty()) {
            onComplete?.invoke()
            return
        }

        lifecycleScope.launch {
            modifiedTabs.forEach { tab ->
                val content = viewModel.getContent(tab.id) ?: ""
                if (tab.originalPath != null) {
                    if (tab.originalPath.contains("!")) {
                        // APK In-place Update Preparation
                        try {
                            withContext(Dispatchers.IO) { tab.file.writeText(content) }
                            apkBuildMap[tab.originalPath] = tab.file.absolutePath
                            viewModel.updateTabFile(tab.id, tab.file) // Reset modified flag
                        } catch (e: Exception) {
                            withContext(Dispatchers.Main) { 
                                Toast.makeText(this@TextEditorActivityV2, "Failed to save ${tab.title}: ${e.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    } else {
                        // Normal File Overwrite
                        try {
                            val targetFile = File(tab.originalPath)
                            withContext(Dispatchers.IO) { targetFile.writeText(content) }
                            viewModel.updateTabFile(tab.id, targetFile)
                        } catch (e: Exception) {
                             withContext(Dispatchers.Main) { 
                                Toast.makeText(this@TextEditorActivityV2, "Failed to save ${tab.title}: ${e.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }
            Toast.makeText(this@TextEditorActivityV2, R.string.save_success, Toast.LENGTH_SHORT).show()
            onComplete?.invoke()
        }
    }

    fun showImportCreateDialog() {
        val options = arrayOf("Import File", "Create New File")
        androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("Open/Create")
            .setItems(options) { _, which ->
                if (which == 0) {
                    val intent = Intent(this, io.captain.tools.ui.common.ExplorerActivity::class.java).apply {
                        putExtra(io.captain.tools.ui.common.ExplorerActivity.EXTRA_MODE, io.captain.tools.ui.common.ExplorerActivity.MODE_PICK_FILE)
                    }
                    explorerLauncher.launch(intent)
                } else {
                    showCreateFileDialog()
                }
            }
            .show()
    }

    private fun showCreateFileDialog() {
        val container = android.widget.FrameLayout(this)
        val input = android.widget.EditText(this).apply {
            setHint("file_name.txt")
            setTextColor(android.graphics.Color.WHITE)
            setHintTextColor(android.graphics.Color.GRAY)
            val padding = (16 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
        }
        container.addView(input)
        
        androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("New File")
            .setView(container)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().ifEmpty { "NewFile.txt" }
                val newFile = File(cacheDir, name)
                try {
                    if (!newFile.exists()) newFile.writeText("")
                    openFile(newFile)
                } catch (e: Exception) {
                    Toast.makeText(this, "Failed to create: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    fun closeDrawers() {
        binding.editorDrawerLayout.closeDrawers()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_editor, menu)
        
        // Sync menu state with ViewModel
        menu.findItem(R.id.action_rtl_mode)?.isChecked = viewModel.isRtlMode.value
        
        val fontItem = when (viewModel.selectedFont.value) {
            "jetbrains_mono" -> menu.findItem(R.id.action_font_jetbrains)
            "noto_arabic" -> menu.findItem(R.id.action_font_noto)
            "ibm_plex" -> menu.findItem(R.id.action_font_ibm)
            "tajawal" -> menu.findItem(R.id.action_font_tajawal)
            "mono" -> menu.findItem(R.id.action_font_mono)
            else -> menu.findItem(R.id.action_font_default)
        }
        fontItem?.isChecked = true
        
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_rtl_mode -> {
                item.isChecked = !item.isChecked
                viewModel.toggleRtlMode()
                true
            }
            R.id.action_font_default -> {
                item.isChecked = true
                viewModel.setFont("default")
                true
            }
            R.id.action_font_jetbrains -> {
                item.isChecked = true
                viewModel.setFont("jetbrains_mono")
                true
            }
            R.id.action_font_noto -> {
                item.isChecked = true
                viewModel.setFont("noto_arabic")
                true
            }
            R.id.action_font_ibm -> {
                item.isChecked = true
                viewModel.setFont("ibm_plex")
                true
            }
            R.id.action_font_tajawal -> {
                item.isChecked = true
                viewModel.setFont("tajawal")
                true
            }
            R.id.action_font_mono -> {
                item.isChecked = true
                viewModel.setFont("mono")
                true
            }
            R.id.action_save -> {
                saveCurrentTab()
                true
            }
            R.id.action_save_as -> {
                saveCurrentTabAs()
                true
            }
            R.id.action_export_pdf -> {
                exportCurrentTabAsPdf()
                true
            }
            R.id.action_ai_analyze -> {
                startAiAnalysis()
                true
            }
            R.id.action_close_tab -> {
                val currentIdx = binding.editorViewPager.currentItem
                val tabs = viewModel.openTabs.value
                if (currentIdx in tabs.indices) {
                    closeTab(tabs[currentIdx])
                }
                true
            }
            R.id.action_close_all -> {
                viewModel.removeAll()
                true
            }
            R.id.action_close_others -> {
                val currentIdx = binding.editorViewPager.currentItem
                val tabs = viewModel.openTabs.value
                if (currentIdx in tabs.indices) {
                    viewModel.removeOthers(tabs[currentIdx].id)
                }
                true
            }
            R.id.action_undo -> {
                getActiveFragment()?.getEditor()?.undo()
                true
            }
            R.id.action_redo -> {
                getActiveFragment()?.getEditor()?.redo()
                true
            }
            R.id.action_search -> {
                searchOverlay?.show()
                true
            }
            R.id.action_goto -> {
                showGoToLineDialog()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun saveCurrentTab() {

        val tabs = viewModel.openTabs.value
        val currentIdx = binding.editorViewPager.currentItem
        
        if (currentIdx !in tabs.indices) {
            Toast.makeText(this, "No active tab found", Toast.LENGTH_SHORT).show()
            return
        }
        
        val tab = tabs[currentIdx]
        val content = viewModel.getContent(tab.id) ?: getActiveFragment()?.getEditor()?.text?.toString() ?: ""

        // MT Manager Strategy:
        // 1. If it's an APK entry (originalPath contains !), perform an In-Place update.
        if (tab.originalPath != null && tab.originalPath.contains("!")) {
            performInPlaceZipUpdate(tab, content)
            return
        }

        // 2. If it's a normal local file, overwrite it.
        if (tab.originalPath != null) {
            performOverwriteSave(tab, content)
            return
        }

        // 3. Only if it's a "New File" (Untitled), ask where to save.
        pendingSaveContent = content
        pendingSaveTabId = tab.id
        
        val intent = Intent(this, io.captain.tools.ui.common.ExplorerActivity::class.java).apply {
            putExtra(io.captain.tools.ui.common.ExplorerActivity.EXTRA_MODE, io.captain.tools.ui.common.ExplorerActivity.MODE_PICK_DIRECTORY)
        }
        directoryPickerLauncher.launch(intent)
    }

    private fun performInPlaceZipUpdate(tab: EditorTabModel, content: String) {
        val progress = io.captain.tools.util.showLoadingDialog(this, R.string.saving)
        TaskScheduler.submit(object : TaskScheduler.Task("Prepare APK Update", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    // Save to the temporary file first
                    tab.file.writeText(content)
                    
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        
                        // Add to our batch map instead of finishing immediately
                        apkBuildMap[tab.originalPath!!] = tab.file.absolutePath
                        
                        // Reset the modification flag in UI
                        viewModel.updateTabFile(tab.id, tab.file)
                        
                        Toast.makeText(this@TextEditorActivityV2, R.string.save_success, Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(this@TextEditorActivityV2, "Preparation failed: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        })
    }

    private fun performOverwriteSave(tab: EditorTabModel, content: String) {
        val progress = io.captain.tools.util.showLoadingDialog(this, R.string.saving)
        val targetFile = File(tab.originalPath!!)
        
        TaskScheduler.submit(object : TaskScheduler.Task("Overwrite Save", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    targetFile.writeText(content)
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        finalizeSave(tab, targetFile, content)
                        // Optional: close or keep open? MT Manager usually keeps it open.
                    }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain {
                        progress.dismiss()
                        Toast.makeText(this@TextEditorActivityV2, "Overwrite failed: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        })
    }

    fun saveCurrentTabAs() {
        val tabs = viewModel.openTabs.value
        val currentIdx = binding.editorViewPager.currentItem
        
        if (currentIdx !in tabs.indices) {
            Toast.makeText(this, "No active tab found", Toast.LENGTH_SHORT).show()
            return
        }
        
        val tab = tabs[currentIdx]
        val content = viewModel.getContent(tab.id) ?: getActiveFragment()?.getEditor()?.text?.toString() ?: ""
        showSaveAsDialog(tab, content)
    }

    private fun showSaveAsDialog(tab: EditorTabModel, content: String) {
        val container = android.widget.FrameLayout(this)
        val input = android.widget.EditText(this).apply {
            hint = "File Name (e.g. script.smali, config.json)"
            setText(tab.title)
            setTextColor(android.graphics.Color.WHITE)
            setHintTextColor(android.graphics.Color.GRAY)
            val padding = (16 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
        }
        container.addView(input)

        androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle(R.string.save_as)
            .setView(container)
            .setPositiveButton(R.string.choose_button_label) { _, _ ->
                val fileName = input.text.toString().ifEmpty { tab.title }
                pendingSaveContent = content
                pendingSaveTabId = tab.id
                pendingSaveFileName = fileName

                val intent = Intent(this, io.captain.tools.ui.common.ExplorerActivity::class.java).apply {
                    putExtra(io.captain.tools.ui.common.ExplorerActivity.EXTRA_MODE, io.captain.tools.ui.common.ExplorerActivity.MODE_PICK_DIRECTORY)
                }
                directoryPickerLauncher.launch(intent)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun performFinalSave(directory: File, tabId: String, content: String, fileName: String? = null) {
        val tab = viewModel.getTab(tabId) ?: return
        val targetName = fileName ?: tab.title
        val targetFile = File(directory, targetName)
        
        TaskScheduler.submit(object : TaskScheduler.Task("Save File", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    targetFile.writeText(content)
                    TaskScheduler.runOnMain {
                        finalizeSave(tab, targetFile, content)
                    }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain { Toast.makeText(this@TextEditorActivityV2, "Save failed: ${e.message}", Toast.LENGTH_LONG).show() }
                }
            }
        })
    }

    private fun finalizeSave(tab: EditorTabModel, newFile: File, content: String) {
        // Update tab in ViewModel with new file path
        viewModel.updateTabFile(tab.id, newFile)
        viewModel.updateContent(tab.id, content)
        
        // Force refresh UI for the tab
        val updatedTab = viewModel.getTab(tab.id)
        if (updatedTab != null) {
            updateUIForTab(updatedTab)
        }
        
        Toast.makeText(this, R.string.save_success, Toast.LENGTH_SHORT).show()
        pendingSaveContent = null
        pendingSaveTabId = null
        pendingSaveFileName = null
    }

    fun updateUIForTab(tab: EditorTabModel) {
        binding.tvCurrentFileName.text = tab.title
        binding.tvFileMeta.text = "${tab.encoding} | LF | ${tab.file.extension.uppercase()}"
        val sizeStr = io.captain.tools.util.FormatterUtils.formatFileSize(tab.file.length())
        binding.tvFileSize.text = sizeStr
        updateCursorInfo(tab.cursorLine, tab.cursorColumn)

        val index = viewModel.openTabs.value.indexOfFirst { it.id == tab.id }
        if (index != -1 && binding.tabLayout.selectedTabPosition != index) {
            binding.tabLayout.getTabAt(index)?.select()
        }
    }

    fun updateCursorInfo(line: Int, col: Int) {
        binding.tvCursorInfo.text = "$line:$col"
    }

    fun notifyTabModified(tab: EditorTabModel) {
        // ViewModel already handles this and UI observes it
    }


    private fun startAiAnalysis() {
        val tabs = viewModel.openTabs.value
        val currentIdx = binding.editorViewPager.currentItem
        if (currentIdx !in tabs.indices) return
        
        val tab = tabs[currentIdx]
        val content = viewModel.getContent(tab.id) ?: getActiveFragment()?.getEditor()?.text?.toString() ?: ""
        
        val intent = Intent(this, AIAnalysisActivity::class.java).apply {
            putExtra("smali_code", content)
        }
        startActivity(intent)
    }

    private fun exportCurrentTabAsPdf() {
        val tabs = viewModel.openTabs.value
        val currentIdx = binding.editorViewPager.currentItem
        if (currentIdx !in tabs.indices) return
        
        val tab = tabs[currentIdx]
        val content = viewModel.getContent(tab.id) ?: getActiveFragment()?.getEditor()?.text?.toString() ?: ""
        
        val progress = io.captain.tools.util.showLoadingDialog(this, R.string.processing)
        io.captain.tools.core.PdfCreatorEngine.createPdfFromText(this, content, tab.title.substringBeforeLast(".") + ".pdf") { file ->
            progress.dismiss()
            if (file != null && file.exists()) {
                Toast.makeText(this, "PDF saved to: ${file.parent}", Toast.LENGTH_LONG).show()
                // Optionally open it
                val intent = Intent(this, io.captain.tools.ui.common.PdfViewerActivity::class.java).apply {
                    putExtra("filePath", file.absolutePath)
                }
                startActivity(intent)
            } else {
                Toast.makeText(this, "Failed to generate PDF", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun getActiveFragment(): EditorFragment? {
        val currentIdx = binding.editorViewPager.currentItem
        val tabs = viewModel.openTabs.value
        if (currentIdx in tabs.indices) {
            val itemId = tabs[currentIdx].id.hashCode().toLong()
            return supportFragmentManager.findFragmentByTag("f$itemId") as? EditorFragment
        }
        return null
    }
}
