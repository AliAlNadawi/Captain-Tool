package io.captain.tools.ui.vault

import android.app.Activity
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import dagger.hilt.android.AndroidEntryPoint
import io.captain.tools.R
import io.captain.tools.core.security.VaultManager
import io.captain.tools.core.security.VaultSecurityUtils
import io.captain.tools.core.security.VaultSessionManager
import io.captain.tools.databinding.ActivityVaultBinding
import io.captain.tools.databinding.LayoutVaultActionsSheetBinding
import io.captain.tools.model.FileModel
import io.captain.tools.ui.common.ExplorerActivity
import io.captain.tools.util.FileRouter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@AndroidEntryPoint
class VaultActivity : AppCompatActivity() {

    private lateinit var binding: ActivityVaultBinding
    private lateinit var vaultManager: VaultManager
    private lateinit var adapter: VaultAdapter
    private var allItems: List<VaultManager.VaultItem> = emptyList()
    private var currentFolderId: String? = null
    private val navigationStack = mutableListOf<String?>()
    private var currentSortMode = SortMode.DATE_DESC

    enum class SortMode {
        NAME_ASC, NAME_DESC, DATE_ASC, DATE_DESC, SIZE_ASC, SIZE_DESC
    }

    private val pickFileLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val path = result.data?.getStringExtra("selectedPath")
            if (path != null) {
                importFile(File(path))
            }
        }
    }

    private val editorLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { 
        // File might have been edited in temp dir, but for Vault we usually view-only 
        // or we could support re-locking if changed.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Apply dark theme for popup menus
        setTheme(R.style.Theme_Z)
        super.onCreate(savedInstanceState)
        
        if (!VaultSessionManager.isUnlocked()) {
            startActivity(Intent(this, VaultLoginActivity::class.java))
            finish()
            return
        }

        // Prevent screenshots for security
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)

        binding = ActivityVaultBinding.inflate(layoutInflater)
        setContentView(binding.root)

        vaultManager = VaultManager(this)
        setupUI()
        updateSecurityDashboard()
        refreshList()
    }

    override fun onBackPressed() {
        if (navigationStack.size > 1) {
            navigationStack.removeAt(navigationStack.size - 1)
            currentFolderId = navigationStack.last()
            updateFolderUI()
        } else {
            super.onBackPressed()
        }
    }

    override fun onStart() {
        super.onStart()
        if (!VaultSessionManager.isUnlocked()) {
            startActivity(Intent(this, VaultLoginActivity::class.java))
            finish()
        }
    }

    private fun setupUI() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { 
            if (navigationStack.size > 1) {
                onBackPressed()
            } else {
                finish()
            }
        }

        navigationStack.add(null) // Root

        adapter = VaultAdapter(vaultManager, emptyList(), { item ->
            if (item.isFolder) {
                currentFolderId = item.id
                navigationStack.add(item.id)
                updateFolderUI()
            } else {
                showItemActionsSheet(item)
            }
        }, { count ->
            updateBatchBar(count)
        })
        updateLayoutManager()
        binding.recyclerView.adapter = adapter

        binding.fabAdd.setOnClickListener {
            showImportOptions()
        }

        binding.btnEmptyImport.setOnClickListener {
            showImportOptions()
        }

        binding.swipeRefresh.setOnRefreshListener {
            refreshList()
        }

        binding.btnCancelBatch.setOnClickListener {
            adapter.exitSelectionMode()
        }

        binding.btnBatchUnlock.setOnClickListener {
            batchUnlock()
        }

        binding.btnBatchDelete.setOnClickListener {
            batchDelete()
        }

        binding.recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0) binding.fabAdd.shrink() else binding.fabAdd.extend()
            }
        })
        
        refreshList()
    }

    private fun updateBatchBar(count: Int) {
        if (count > 0) {
            binding.batchBar.visibility = View.VISIBLE
            binding.tvSelectedCount.text = getString(R.string.selected_count_fmt, count)
            binding.fabAdd.hide()
        } else {
            binding.batchBar.visibility = View.GONE
            binding.fabAdd.show()
        }
    }

    private fun batchUnlock() {
        val selected = adapter.getSelectedItems()
        if (selected.isEmpty()) return

        AlertDialog.Builder(this)
            .setTitle(R.string.unlock_file)
            .setMessage(getString(R.string.batch_unlock_confirm, selected.size))
            .setPositiveButton(R.string.unlock_file) { _, _ ->
                performBatchUnlock(selected)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun performBatchUnlock(items: List<VaultManager.VaultItem>) {
        val progressDialog = AlertDialog.Builder(this)
            .setMessage(R.string.decryption_in_progress)
            .setCancelable(false)
            .show()

        lifecycleScope.launch {
            var successCount = 0
            withContext(Dispatchers.IO) {
                items.forEach { item ->
                    val result = vaultManager.unlock(item)
                    if (result.isSuccess) {
                        successCount++
                        result.getOrNull()?.let {
                            MediaScannerConnection.scanFile(this@VaultActivity, arrayOf(it.absolutePath), null, null)
                        }
                    }
                }
            }
            progressDialog.dismiss()
            adapter.exitSelectionMode()
            refreshList()
            Toast.makeText(this@VaultActivity, getString(R.string.batch_unlock_success, successCount), Toast.LENGTH_SHORT).show()
        }
    }

    private fun batchDelete() {
        val selected = adapter.getSelectedItems()
        if (selected.isEmpty()) return

        AlertDialog.Builder(this)
            .setTitle(R.string.delete)
            .setMessage(getString(R.string.batch_delete_confirm, selected.size))
            .setPositiveButton(R.string.delete) { _, _ ->
                performBatchDelete(selected)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun performBatchDelete(items: List<VaultManager.VaultItem>) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                items.forEach { vaultManager.deletePermanently(it) }
            }
            adapter.exitSelectionMode()
            refreshList()
            Toast.makeText(this@VaultActivity, getString(R.string.batch_delete_success, items.size), Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_vault, menu)
        
        // Advanced Menu Tinting
        menu?.let { m ->
            for (i in 0 until m.size()) {
                val item = m.getItem(i)
                item.icon?.setTint(android.graphics.Color.WHITE)
                // Tint submenus (like Sort)
                if (item.hasSubMenu()) {
                    val sub = item.subMenu
                    for (j in 0 until (sub?.size() ?: 0)) {
                        sub?.getItem(j)?.icon?.setTint(android.graphics.Color.WHITE)
                    }
                }
            }
        }

        val searchItem = menu?.findItem(R.id.action_search)
        val searchView = searchItem?.actionView as? androidx.appcompat.widget.SearchView
        searchView?.setOnQueryTextListener(object : androidx.appcompat.widget.SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean = false
            override fun onQueryTextChange(newText: String?): Boolean {
                filterList(newText)
                return true
            }
        })

        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_toggle_view -> {
                adapter.isGridView = !adapter.isGridView
                updateLayoutManager()
                item.setIcon(if (adapter.isGridView) R.drawable.ic_storage else R.drawable.ic_reorder)
                true
            }
            R.id.sort_name -> { applySort(SortMode.NAME_ASC); true }
            R.id.sort_date -> { applySort(SortMode.DATE_DESC); true }
            R.id.sort_size -> { applySort(SortMode.SIZE_DESC); true }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun filterList(query: String?) {
        val filtered = if (query.isNullOrBlank()) {
            allItems
        } else {
            allItems.filter { it.originalName.contains(query, ignoreCase = true) }
        }
        adapter.updateItems(sortItems(filtered))
        binding.emptyView.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun applySort(mode: SortMode) {
        currentSortMode = mode
        adapter.updateItems(sortItems(adapter.getItems())) // Sort current visible items (filtered or not)
    }

    private fun sortItems(list: List<VaultManager.VaultItem>): List<VaultManager.VaultItem> {
        return when (currentSortMode) {
            SortMode.NAME_ASC -> list.sortedBy { it.originalName.lowercase() }
            SortMode.NAME_DESC -> list.sortedByDescending { it.originalName.lowercase() }
            SortMode.DATE_ASC -> list.sortedBy { it.timestamp }
            SortMode.DATE_DESC -> list.sortedByDescending { it.timestamp }
            SortMode.SIZE_ASC -> list.sortedBy { it.size }
            SortMode.SIZE_DESC -> list.sortedByDescending { it.size }
        }
    }

    private fun updateLayoutManager() {
        binding.recyclerView.layoutManager = if (adapter.isGridView) {
            GridLayoutManager(this, 3)
        } else {
            LinearLayoutManager(this)
        }
    }

    private fun refreshList() {
        lifecycleScope.launch {
            binding.swipeRefresh.isRefreshing = true
            val items = withContext(Dispatchers.IO) { vaultManager.getVaultItems() }
            allItems = items
            updateStats(items)
            updateFolderUI()
            binding.swipeRefresh.isRefreshing = false
        }
    }

    private fun updateStats(items: List<VaultManager.VaultItem>) {
        val count = items.size
        val totalSize = items.sumOf { it.size }
        binding.tvFileCount.text = getString(R.string.vault_file_count_fmt, count)
        binding.tvTotalSize.text = formatSize(totalSize)
    }

    private fun updateSecurityDashboard() {
        val lastLogin = VaultSecurityUtils.getLastLogin(this)
        val failedAttempts = VaultSecurityUtils.getFailedAttempts(this)
        
        binding.tvLastLogin.text = if (lastLogin == 0L) getString(R.string.never) else formatDate(lastLogin)
        binding.tvFailedAttempts.text = failedAttempts.toString()
        
        binding.tvSecurityScore.text = getString(R.string.security_active)
        binding.securityProgress.progress = 100
        binding.securityProgress.setIndicatorColor(android.graphics.Color.GREEN)
        binding.tvSecurityScore.setTextColor(android.graphics.Color.GREEN)
    }

    private fun updateFolderUI() {
        val filtered = allItems.filter { it.parentFolderId == currentFolderId }
        adapter.updateItems(sortItems(filtered))
        binding.emptyView.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        
        // Update Title/Toolbar
        if (currentFolderId == null) {
            supportActionBar?.title = getString(R.string.secure_vault)
            binding.securityDashboard.visibility = View.VISIBLE
        } else {
            val folder = allItems.find { it.id == currentFolderId }
            supportActionBar?.title = folder?.originalName ?: getString(R.string.folder)
            binding.securityDashboard.visibility = View.GONE
        }
    }

    private fun showImportOptions() {
        val sheetBinding = io.captain.tools.databinding.LayoutVaultImportSheetBinding.inflate(layoutInflater)
        val dialog = BottomSheetDialog(this)
        dialog.setContentView(sheetBinding.root)

        sheetBinding.btnImportFile.setOnClickListener {
            dialog.dismiss()
            val intent = Intent(this, ExplorerActivity::class.java)
            intent.putExtra(ExplorerActivity.EXTRA_MODE, ExplorerActivity.MODE_PICK_FILE)
            pickFileLauncher.launch(intent)
        }

        sheetBinding.btnImportFolder.setOnClickListener {
            dialog.dismiss()
            val intent = Intent(this, ExplorerActivity::class.java)
            intent.putExtra(ExplorerActivity.EXTRA_MODE, ExplorerActivity.MODE_PICK_DIRECTORY)
            pickFileLauncher.launch(intent)
        }

        sheetBinding.btnCreateVirtualFolder.setOnClickListener {
            dialog.dismiss()
            showCreateFolderDialog()
        }

        dialog.show()
    }

    private fun showCreateFolderDialog() {
        val input = android.widget.EditText(this)
        input.hint = getString(R.string.folder_name)
        AlertDialog.Builder(this)
            .setTitle(R.string.new_virtual_folder)
            .setView(input)
            .setPositiveButton(R.string.create) { _, _ ->
                val name = input.text.toString()
                if (name.isNotEmpty()) {
                    vaultManager.createVirtualFolder(name, currentFolderId)
                    refreshList()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun importFile(file: File) {

        val progressDialog = AlertDialog.Builder(this)
            .setMessage(R.string.encryption_in_progress)
            .setCancelable(false)
            .show()

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { vaultManager.lock(file) }
            progressDialog.dismiss()
            if (result.isSuccess) {
                // Move to current folder if needed
                if (currentFolderId != null) {
                    result.getOrNull()?.let { 
                        vaultManager.moveItem(it.id, currentFolderId)
                    }
                }
                refreshList()
                MediaScannerConnection.scanFile(this@VaultActivity, arrayOf(file.absolutePath), null, null)
            } else {
                Toast.makeText(this@VaultActivity, "Error: ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showItemActionsSheet(item: VaultManager.VaultItem) {
        val sheetBinding = LayoutVaultActionsSheetBinding.inflate(layoutInflater)
        val dialog = BottomSheetDialog(this)
        dialog.setContentView(sheetBinding.root)

        sheetBinding.sheetFileName.text = item.originalName
        sheetBinding.sheetFileInfo.text = String.format("%s • %s", formatSize(item.size), formatDate(item.timestamp))
        val iconRes = io.captain.tools.util.IconHelper.getVaultItemIcon(item)
        sheetBinding.sheetFileIcon.setImageResource(iconRes)
        if (item.originalName.lowercase().endsWith(".dex") || item.originalName.lowercase().endsWith(".arsc")) {
            sheetBinding.sheetFileIcon.clearColorFilter()
        }

        sheetBinding.btnPreview.visibility = if (item.isFolder) View.GONE else View.VISIBLE
        sheetBinding.btnPreview.setOnClickListener {
            dialog.dismiss()
            openInternalViewer(item)
        }

        sheetBinding.btnUnlock.setOnClickListener {
            dialog.dismiss()
            unlockItem(item)
        }

        sheetBinding.btnShare.setOnClickListener {
            Toast.makeText(this, R.string.coming_soon, Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        sheetBinding.btnDelete.setOnClickListener {
            dialog.dismiss()
            deleteItem(item)
        }

        sheetBinding.btnMove.visibility = View.VISIBLE
        sheetBinding.btnMove.setOnClickListener {
            dialog.dismiss()
            showMoveDialog(item)
        }

        dialog.show()
    }

    private fun showMoveDialog(item: VaultManager.VaultItem) {
        val folders = allItems.filter { it.isFolder && it.id != item.id }
        val names = mutableListOf(getString(R.string.root))
        names.addAll(folders.map { it.originalName })

        AlertDialog.Builder(this)
            .setTitle(R.string.move_to_folder)
            .setItems(names.toTypedArray()) { _, which ->
                val targetId = if (which == 0) null else folders[which - 1].id
                vaultManager.moveItem(item.id, targetId)
                refreshList()
            }
            .show()
    }

    private fun unlockItem(item: VaultManager.VaultItem) {
        val targetFile = File(item.originalPath)
        if (targetFile.exists()) {
            showConflictDialog(item)
        } else {
            performUnlock(item)
        }
    }

    private fun showConflictDialog(item: VaultManager.VaultItem) {
        val options = arrayOf(
            getString(R.string.copy_and_replace),
            getString(R.string.copy_but_keep_both),
            getString(R.string.cancel)
        )

        AlertDialog.Builder(this)
            .setTitle(R.string.file_already_exists)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> performUnlock(item) // Replace
                    1 -> {
                        val uniqueFile = getUniqueFile(File(item.originalPath))
                        performUnlock(item, uniqueFile.absolutePath)
                    }
                }
            }
            .show()
    }

    private fun getUniqueFile(file: File): File {
        if (!file.exists()) return file
        val parent = file.parentFile
        val baseName = file.nameWithoutExtension
        val extension = file.extension
        var count = 1
        var newFile: File
        do {
            val newName = if (extension.isNotEmpty()) "$baseName($count).$extension" else "$baseName($count)"
            newFile = File(parent, newName)
            count++
        } while (newFile.exists())
        return newFile
    }

    private fun performUnlock(item: VaultManager.VaultItem, targetPath: String? = null) {
        val progressDialog = AlertDialog.Builder(this)
            .setMessage(R.string.decryption_in_progress)
            .setCancelable(false)
            .show()

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { vaultManager.unlock(item, targetPath) }
            progressDialog.dismiss()
            if (result.isSuccess) {
                refreshList()
                val restoredFile = result.getOrNull()
                if (restoredFile != null) {
                    MediaScannerConnection.scanFile(this@VaultActivity, arrayOf(restoredFile.absolutePath), null, null)
                }
                Toast.makeText(this@VaultActivity, "Restored to ${restoredFile?.absolutePath}", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this@VaultActivity, "Error: ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun deleteItem(item: VaultManager.VaultItem) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete)
            .setMessage("Are you sure you want to permanently delete this item from the vault?")
            .setPositiveButton(R.string.delete) { _, _ ->
                if (vaultManager.deletePermanently(item)) {
                    refreshList()
                } else {
                    Toast.makeText(this, "Failed to delete item", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun formatSize(size: Long): String {
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var s = size.toDouble()
        var unitIndex = 0
        while (s >= 1024 && unitIndex < units.size - 1) {
            s /= 1024
            unitIndex++
        }
        return String.format(Locale.getDefault(), "%.1f %s", s, units[unitIndex])
    }

    private fun formatDate(timestamp: Long): String {
        val sdf = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    private fun openInternalViewer(item: VaultManager.VaultItem) {
        val progressDialog = AlertDialog.Builder(this)
            .setMessage(R.string.processing)
            .setCancelable(false)
            .show()

        lifecycleScope.launch {
            val tempFile = withContext(Dispatchers.IO) {
                try {
                    val tempDir = File(cacheDir, "vault_preview")
                    if (!tempDir.exists()) tempDir.mkdirs()
                    // Clear old preview files to save space
                    tempDir.listFiles()?.forEach { it.delete() }
                    
                    val file = File(tempDir, item.originalName)
                    vaultManager.getDecryptedInputStream(item).use { input ->
                        file.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    file
                } catch (e: Exception) {
                    null
                }
            }

            progressDialog.dismiss()

            if (tempFile != null) {
                if (isImage(tempFile.name)) {
                    val intent = Intent(this@VaultActivity, io.captain.tools.ui.common.ImageViewerActivity::class.java)
                    intent.putExtra("image_path", tempFile.absolutePath)
                    
                    // Shared Element Transition
                    val position = adapter.getItems().indexOf(item)
                    val holder = binding.recyclerView.findViewHolderForAdapterPosition(position)
                    if (holder != null) {
                        val iconView = holder.itemView.findViewById<android.widget.ImageView>(R.id.fileIcon)
                        val options = androidx.core.app.ActivityOptionsCompat.makeSceneTransitionAnimation(
                            this@VaultActivity, iconView, "photoView"
                        )
                        startActivity(intent, options.toBundle())
                    } else {
                        startActivity(intent)
                    }
                } else {
                    FileRouter.open(this@VaultActivity, FileModel(tempFile), editorLauncher)
                }
            } else {
                Toast.makeText(this@VaultActivity, "Failed to prepare preview", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun isImage(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || 
               lower.endsWith(".webp") || lower.endsWith(".bmp")
    }
}
