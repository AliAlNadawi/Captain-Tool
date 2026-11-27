package io.captain.tools.ui.tools

import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import io.captain.tools.R
import io.captain.tools.databinding.ActivityDebloaterBinding
import io.captain.tools.model.DebloatAppModel
import io.captain.tools.viewmodel.DebloaterViewModel

import android.view.Menu
import android.view.MenuItem
import androidx.appcompat.widget.SearchView
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.captain.tools.databinding.LayoutDebloaterFilterSheetBinding

class DebloaterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDebloaterBinding
    private val viewModel: DebloaterViewModel by viewModels()
    private lateinit var adapter: DebloaterAdapter

    private var filterSheet: BottomSheetDialog? = null
    private var filterBinding: LayoutDebloaterFilterSheetBinding? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityDebloaterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.appBarLayout.setPadding(0, systemBars.top, 0, 0)
            v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom)
            insets
        }

        setupToolbar()
        setupRecyclerView()
        observeViewModel()

        viewModel.loadApps()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnFilter.setOnClickListener { showFilterSheet() }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_debloater, menu)
        
        val searchItem = menu.findItem(R.id.action_search)
        val searchView = searchItem.actionView as SearchView
        searchView.queryHint = getString(R.string.search_apps_hint)
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean = false
            override fun onQueryTextChange(newText: String?): Boolean {
                viewModel.setSearchQuery(newText ?: "")
                return true
            }
        })
        
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return super.onOptionsItemSelected(item)
    }


    private fun showFilterSheet() {
        if (filterSheet == null) {
            filterSheet = BottomSheetDialog(this)
            filterBinding = LayoutDebloaterFilterSheetBinding.inflate(layoutInflater)
            filterSheet?.setContentView(filterBinding!!.root)
            
            filterBinding?.btnApply?.setOnClickListener { filterSheet?.dismiss() }
            
            // Sync with current viewmodel state if needed
            // But for simplicity, we bind listeners here
            filterBinding?.chipGroupSafety?.setOnCheckedStateChangeListener { _, checkedIds ->
                val id = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
                viewModel.setSafetyFilter(id)
            }
            
            filterBinding?.chipGroupType?.setOnCheckedStateChangeListener { _, checkedIds ->
                val id = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
                viewModel.setTypeFilter(id)
            }

            filterBinding?.btnSelectAllSafe?.setOnClickListener {
                viewModel.selectAll("safe")
                filterSheet?.dismiss()
                Toast.makeText(this, R.string.select_all_safe_msg, Toast.LENGTH_SHORT).show()
            }
        }

        filterSheet?.show()
    }

    private fun setupRecyclerView() {

        adapter = DebloaterAdapter { pkgName ->
            viewModel.toggleSelection(pkgName)
        }
        binding.rvDebloat.layoutManager = LinearLayoutManager(this)
        binding.rvDebloat.adapter = adapter
        
        binding.swipeRefresh.setOnRefreshListener { viewModel.loadApps() }
    }

    private fun setupFilters() {
        // Filters now handled in BottomSheet
    }



    private fun observeViewModel() {
        viewModel.debloatApps.observe(this) { apps ->
            adapter.submitList(apps)
            binding.swipeRefresh.isRefreshing = false
            updateFab(apps)
            
            // Re-check current filter to keep chips consistent if needed
            // but chips are managed by UI state normally.
        }

        viewModel.isLoading.observe(this) { loading ->
            binding.loadingIndicator.visibility = if (loading) View.VISIBLE else View.GONE
        }
    }

    private fun updateFab(apps: List<DebloatAppModel>) {
        val selectedCount = apps.count { it.isSelected }
        if (selectedCount > 0) {
            binding.fabAction.text = getString(R.string.actions_count_fmt, selectedCount)
            binding.fabAction.show()
            binding.fabAction.setOnClickListener { 
                showBatchActionDialog(apps.filter { it.isSelected })
            }
        } else {
            binding.fabAction.hide()
        }
    }

    private fun showBatchActionDialog(selectedApps: List<DebloatAppModel>) {
        val options = arrayOf(
            getString(R.string.disable_selected),
            getString(R.string.enable_selected),
            getString(R.string.uninstall_selected_user0)
        )
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.batch_actions)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> performBatchDisable(selectedApps)
                    1 -> performBatchEnable(selectedApps)
                    2 -> performBatchUninstall(selectedApps)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun performBatchEnable(selectedApps: List<DebloatAppModel>) {
        if (selectedApps.isEmpty()) return
        if (io.captain.tools.core.system.shizuku.ShizukuManager.isAvailable()) {
            Toast.makeText(this, R.string.processing, Toast.LENGTH_SHORT).show()
            viewModel.batchEnable(selectedApps) { success, fail ->
                Toast.makeText(this, "Enabled: $success, Failed: $fail", Toast.LENGTH_SHORT).show()
                viewModel.clearSelection()
            }
        } else {
            promptShizukuElevation()
        }
    }

    private fun performBatchUninstall(selectedApps: List<DebloatAppModel>) {
        if (selectedApps.isEmpty()) return
        if (io.captain.tools.core.system.shizuku.ShizukuManager.isAvailable()) {
            Toast.makeText(this, R.string.processing, Toast.LENGTH_SHORT).show()
            viewModel.batchUninstall(selectedApps) { success, fail ->
                Toast.makeText(this, "Uninstalled: $success, Failed: $fail", Toast.LENGTH_SHORT).show()
                viewModel.clearSelection()
            }
        } else {
            promptShizukuElevation {
                selectedApps.forEach { app ->
                    try {
                        val intent = android.content.Intent(android.content.Intent.ACTION_DELETE).apply {
                            data = android.net.Uri.parse("package:${app.packageName}")
                        }
                        startActivity(intent)
                    } catch (e: Exception) {
                        // Ignore
                    }
                }
                viewModel.clearSelection()
                viewModel.loadApps()
            }
        }
    }

    private fun performBatchDisable(selectedApps: List<DebloatAppModel>) {
        if (selectedApps.isEmpty()) return
        if (io.captain.tools.core.system.shizuku.ShizukuManager.isAvailable()) {
            Toast.makeText(this, R.string.processing, Toast.LENGTH_SHORT).show()
            viewModel.batchDisable(selectedApps) { success, fail ->
                Toast.makeText(this, "Disabled: $success, Failed: $fail", Toast.LENGTH_SHORT).show()
                viewModel.clearSelection()
            }
        } else {
            promptShizukuElevation {
                selectedApps.forEach { app ->
                    try {
                        val intent = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = android.net.Uri.parse("package:${app.packageName}")
                        }
                        startActivity(intent)
                    } catch (e: Exception) {
                        // Ignore
                    }
                }
                viewModel.clearSelection()
                viewModel.loadApps()
            }
        }
    }

    private fun promptShizukuElevation(onFallback: (() -> Unit)? = null) {
        val sheet = io.captain.tools.ui.dialog.ShizukuSetupBottomSheet()
        sheet.show(supportFragmentManager, "ShizukuSetupBottomSheet")
        onFallback?.let {
            // If user doesn't enable Shizuku, fallback is available
        }
    }
}

