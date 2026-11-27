package io.captain.tools.ui.apps

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.tabs.TabLayout
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.ActivityAppsGridBinding
import io.captain.tools.model.AppModel
import io.captain.tools.ui.apps.details.AppDetailsActivity
import io.captain.tools.ui.common.BaseActivity
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.util.ZLog
import io.captain.tools.viewmodel.AppsViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.LinkedList
import java.util.Queue

class AppsActivity : BaseActivity() {

    companion object {
        private const val PAYLOAD_SELECTION = "sel"
    }

    private lateinit var binding: ActivityAppsGridBinding
    private val viewModel: AppsViewModel by viewModels()

    private lateinit var adapter: AppGridAdapter

    private var bottomSheet: BottomSheetDialog? = null
    private var tvSheetSummary: TextView? = null
    private var tvProgressTask: TextView? = null
    private var sheetProgress: LinearProgressIndicator? = null
    private var progressContainer: View? = null
    private var actionsContainer: View? = null

    private val uninstallationQueue: Queue<String> = LinkedList()
    private lateinit var uninstallLauncher: ActivityResultLauncher<Intent>

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action
            if (Intent.ACTION_PACKAGE_REMOVED == action || Intent.ACTION_PACKAGE_ADDED == action) {
                viewModel.loadApps()
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var searchRunnable: Runnable? = null

    private enum class SortOrder { NONE, NAME_ASC, SIZE_DESC, DATE_DESC, TARGET_SDK_DESC }
    private var currentSort = SortOrder.NAME_ASC

    override fun onCreate(savedInstanceState: Bundle?) {
        val startTime = System.currentTimeMillis()
        ZLog.i("⏱️ [Performance] AppsActivity: onCreate START")
        super.onCreate(savedInstanceState)
        
        binding = ActivityAppsGridBinding.inflate(layoutInflater)
        setContentView(binding.root)

        uninstallLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            mainHandler.postDelayed({ processNextUninstall() }, 500)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (viewModel.selectedPkgs.isNotEmpty()) {
                    clearAllSelections()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        initViews()
        initBottomSheet()
        observeViewModel()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addDataScheme("package")
        }
        registerReceiver(packageReceiver, filter)

        if (viewModel.currentDisplayList.value.isEmpty()) {
            viewModel.loadApps()
        }
        ZLog.i("⏱️ [Performance] AppsActivity: onCreate FINISHED in ${System.currentTimeMillis() - startTime}ms")
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(packageReceiver)
        } catch (ignored: Exception) {
        }
        searchRunnable?.let { mainHandler.removeCallbacks(it) }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(Menu.NONE, 100, 0, R.string.sort_by_date)
        menu.add(Menu.NONE, 101, 1, R.string.sort_by_name)
        menu.add(Menu.NONE, 102, 2, R.string.sort_by_size)
        menu.add(Menu.NONE, 103, 3, R.string.menu_select_all)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            100 -> {
                currentSort = SortOrder.DATE_DESC
                applySortAndRefresh()
                true
            }
            101 -> {
                currentSort = SortOrder.NAME_ASC
                applySortAndRefresh()
                true
            }
            102 -> {
                currentSort = SortOrder.SIZE_DESC
                applySortAndRefresh()
                true
            }
            103 -> {
                selectAllVisible()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun initViews() {
        setSupportActionBar(binding.toolbar)
        binding.toolbar.setNavigationOnClickListener { finish() }

        setupFilterChips()

        binding.rvApps.layoutManager = GridLayoutManager(this, 3)
        binding.rvApps.setHasFixedSize(true)
        binding.rvApps.setItemViewCacheSize(20)

        adapter = AppGridAdapter()
        binding.rvApps.adapter = adapter

        binding.tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                viewModel.setMode(tab.position == 0)
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        binding.swipeRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.success))
        binding.swipeRefresh.setOnRefreshListener { viewModel.loadApps() }

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchRunnable?.let { mainHandler.removeCallbacks(it) }
                searchRunnable = Runnable { viewModel.setQuery(s?.toString() ?: "") }
                mainHandler.postDelayed(searchRunnable!!, 300)
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.fabExtract.setOnClickListener { bottomSheet?.show() }
        binding.btnSelectAll.setOnClickListener { selectAllVisible() }
        binding.btnClearSelection.setOnClickListener { clearAllSelections() }
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.currentDisplayList.collectLatest { list ->
                        val sorted = applySortOrder(list)
                        adapter.setList(sorted)
                        updateSelectionUI()
                        updateEmptyState(sorted)
                        updateToolbarSubtitle(sorted.size)
                        if (binding.rvApps.scrollState == RecyclerView.SCROLL_STATE_IDLE) {
                            binding.rvApps.post { binding.rvApps.scrollToPosition(0) }
                        }
                    }
                }

                launch {
                    viewModel.selectedSizeInfo.collectLatest { summary ->
                        tvSheetSummary?.text = summary
                    }
                }

                launch {
                    viewModel.isLoading.collectLatest { loading ->
                        binding.loadingIndicator.visibility = if (loading) View.VISIBLE else View.GONE
                        binding.swipeRefresh.isRefreshing = loading
                    }
                }

                launch {
                    viewModel.toastMessage.collectLatest { msg ->
                        if (msg.isNotEmpty()) {
                            Toast.makeText(this@AppsActivity, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                launch {
                    viewModel.extractionSuccess.collectLatest { count ->
                        if (count != -1) {
                            bottomSheet?.dismiss()
                            adapter.notifySelectionChanged()
                            updateSelectionUI()
                            showSuccessDialog(count)
                        }
                    }
                }

                launch {
                    viewModel.operationProgress.collectLatest { progress ->
                        if (progress != null) {
                            progressContainer?.visibility = View.VISIBLE
                            actionsContainer?.visibility = View.GONE
                            sheetProgress?.isIndeterminate = false
                            sheetProgress?.max = progress.total.toInt()
                            sheetProgress?.progress = progress.current.toInt()
                            tvProgressTask?.text = getString(
                                R.string.processing_progress,
                                progress.current,
                                progress.total,
                                progress.taskName
                            )
                            bottomSheet?.setCancelable(false)
                        } else {
                            progressContainer?.visibility = View.GONE
                            actionsContainer?.visibility = View.VISIBLE
                            bottomSheet?.setCancelable(true)
                        }
                    }
                }
            }
        }
    }

    private fun updateSelectionUI() {
        val count = viewModel.selectedPkgs.size
        if (count > 0) {
            binding.fabExtract.show()
            binding.fabExtract.text = "${getString(R.string.manage)} ($count)"
            binding.fabExtract.setIconResource(R.drawable.ic_manage)
            binding.selectionBar.visibility = View.VISIBLE
            binding.tvSelectionCount.text = getString(R.string.selected_count_fmt, count)
            viewModel.updateSelectedSize()
        } else {
            binding.fabExtract.hide()
            binding.selectionBar.visibility = View.GONE
            if (bottomSheet?.isShowing == true) bottomSheet?.dismiss()
        }
    }

    private fun setupFilterChips() {
        binding.chipGroupFilters.setOnCheckedChangeListener { _, checkedId ->
            val filter = when (checkedId) {
                R.id.chipRunning -> "RUNNING"
                R.id.chip64bit -> "64BIT"
                R.id.chipSplit -> "SPLIT"
                R.id.chipLarge -> "LARGE"
                else -> "NONE"
            }
            viewModel.setQuickFilter(filter)
        }
    }

    private fun showUninstallConfirmDialog() {
        val selected = viewModel.getSelectedApps()
        if (selected.isEmpty()) return

        val count = selected.size
        val title = getString(R.string.delete)
        val msg = getString(R.string.delete_confirm_desc, count)

        AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle(title)
            .setMessage(msg)
            .setPositiveButton(R.string.delete) { _, _ ->
                bottomSheet?.dismiss()
                startSequentialUninstall()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun initBottomSheet() {
        bottomSheet = BottomSheetDialog(this)
        val sheetView = layoutInflater.inflate(R.layout.layout_apps_management_sheet, null)
        bottomSheet?.setContentView(sheetView)

        tvSheetSummary = sheetView.findViewById(R.id.tvSheetSummary)
        tvProgressTask = sheetView.findViewById(R.id.tvProgressTask)
        sheetProgress = sheetView.findViewById(R.id.sheetProgress)
        progressContainer = sheetView.findViewById(R.id.progressContainer)
        actionsContainer = sheetView.findViewById(R.id.actionsContainer)

        sheetView.findViewById<View>(R.id.btnSheetInfo).setOnClickListener {
            val selected = viewModel.getSelectedApps()
            if (selected.size > 1) {
                Toast.makeText(this, R.string.msg_select_one_app, Toast.LENGTH_SHORT).show()
            } else if (selected.isNotEmpty()) {
                startActivity(AppDetailsActivity.getIntent(this, selected[0]))
                bottomSheet?.dismiss()
            } else {
                bottomSheet?.dismiss()
            }
        }
        sheetView.findViewById<View>(R.id.btnSheetZip).setOnClickListener { showZipDialog() }
        sheetView.findViewById<View>(R.id.btnSheetExtract).setOnClickListener {
            val dir = File(android.os.Environment.getExternalStorageDirectory(), "z/apk")
            if (dir.exists() || dir.mkdirs()) viewModel.extractSelected(dir)
        }
        sheetView.findViewById<View>(R.id.btnSheetShare).setOnClickListener { shareSelectedApps() }
        sheetView.findViewById<View>(R.id.btnSheetDelete).setOnClickListener {
            showUninstallConfirmDialog()
        }
        sheetView.findViewById<View>(R.id.btnSheetLaunch).setOnClickListener {
            val selected = viewModel.getSelectedApps()
            if (selected.size > 1) {
                Toast.makeText(this, R.string.msg_select_one_app_launch, Toast.LENGTH_SHORT).show()
            } else if (selected.isNotEmpty()) {
                val pkg = selected[0].info.packageName
                val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
                if (launchIntent != null) {
                    startActivity(launchIntent)
                    bottomSheet?.dismiss()
                } else {
                    Toast.makeText(this, R.string.err_no_launcher_activity, Toast.LENGTH_SHORT).show()
                }
            } else {
                bottomSheet?.dismiss()
            }
        }
        sheetView.findViewById<View>(R.id.btnSheetSettings).setOnClickListener {
            val selected = viewModel.getSelectedApps()
            if (selected.size > 1) {
                Toast.makeText(this, R.string.msg_select_one_app, Toast.LENGTH_SHORT).show()
            } else if (selected.isNotEmpty()) {
                val pkg = selected[0].info.packageName
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$pkg")
                }
                startActivity(intent)
                bottomSheet?.dismiss()
            } else {
                bottomSheet?.dismiss()
            }
        }
        sheetView.findViewById<View>(R.id.btnSheetClearCache).setOnClickListener {
            val selected = viewModel.getSelectedApps()
            if (selected.isNotEmpty()) {
                val pkg = selected[0].info.packageName
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$pkg")
                }
                startActivity(intent)
                bottomSheet?.dismiss()
            }
        }
        sheetView.findViewById<View>(R.id.btnSheetFreeze).setOnClickListener {
            val selected = viewModel.getSelectedApps()
            if (selected.isNotEmpty()) {
                val pkg = selected[0].info.packageName
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$pkg")
                }
                startActivity(intent)
                bottomSheet?.dismiss()
            }
        }
        sheetView.findViewById<View>(R.id.btnSheetUnfreeze).setOnClickListener {
            val selected = viewModel.getSelectedApps()
            if (selected.isNotEmpty()) {
                val pkg = selected[0].info.packageName
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$pkg")
                }
                startActivity(intent)
                bottomSheet?.dismiss()
            }
        }
        sheetView.findViewById<View>(R.id.btnSheetBackup).setOnClickListener { showBackupDialog() }
    }

    private fun showBackupDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_edit_text_modern, null)
        val et = dialogView.findViewById<EditText>(R.id.etDialogInput)
        val tvTitle = dialogView.findViewById<TextView>(R.id.tvDialogTitle)
        val btnPositive = dialogView.findViewById<MaterialButton>(R.id.btnPositive)
        val btnNegative = dialogView.findViewById<MaterialButton>(R.id.btnNegative)

        tvTitle.setText(R.string.nav_extract_apk)
        et.setHint(R.string.password_label)
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

        val dialog = AlertDialog.Builder(this, R.style.CustomAlertDialog).setView(dialogView).create()
        btnPositive.setText(R.string.system_apps_extract)
        btnPositive.setOnClickListener {
            val pass = et.text.toString().trim()
            val dir = File(android.os.Environment.getExternalStorageDirectory(), "z/backups")
            viewModel.backupSelected(dir, pass.ifEmpty { "" }, true)
            dialog.dismiss()
        }
        btnNegative.setOnClickListener { dialog.dismiss() }
        dialog.show()

        dialog.window?.let { window ->
            window.setLayout((resources.displayMetrics.widthPixels * 0.9).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
            window.setBackgroundDrawableResource(android.R.color.transparent)
        }
    }

    private fun shareSelectedApps() {
        val selected = viewModel.getSelectedApps()
        if (selected.isEmpty()) return
        TaskScheduler.submit(object : TaskScheduler.Task("Share", TaskScheduler.Priority.LOW) {
            override fun onExecute() {
                val uris = ArrayList<Uri>()
                val cacheDir = File(externalCacheDir, "shared_apks")
                if (cacheDir.exists() || cacheDir.mkdirs()) {
                    for (app in selected) {
                        val src = File(app.info.sourceDir)
                        val dest = File(cacheDir, app.label.replace("[^a-zA-Z0-9]".toRegex(), "_") + ".apk")
                        FileInputStream(src).channel.use { s ->
                            FileOutputStream(dest).channel.use { d ->
                                d.transferFrom(s, 0, s.size())
                            }
                        }
                        uris.add(
                            androidx.core.content.FileProvider.getUriForFile(
                                this@AppsActivity,
                                "$packageName.provider",
                                dest
                            )
                        )
                    }
                }
                TaskScheduler.runOnMain {
                    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                        type = "application/vnd.android.package-archive"
                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent, getString(R.string.share)))
                }
            }
        })
    }

    private fun startSequentialUninstall() {
        uninstallationQueue.clear()
        uninstallationQueue.addAll(viewModel.selectedPkgs)
        processNextUninstall()
    }

    private fun processNextUninstall() {
        if (uninstallationQueue.isEmpty()) {
            viewModel.clearSelection()
            adapter.notifySelectionChanged()
            updateSelectionUI()
            return
        }
        val pkg = uninstallationQueue.poll()
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
        try {
            uninstallLauncher.launch(intent)
        } catch (e: Exception) {
            processNextUninstall()
        }
    }

    private fun updateEmptyState(list: List<AppModel>?) {
        val empty = list.isNullOrEmpty()
        binding.emptyState.visibility = if (empty) View.VISIBLE else View.GONE
        binding.rvApps.visibility = if (empty) View.GONE else View.VISIBLE
    }

    private fun updateToolbarSubtitle(count: Int) {
        supportActionBar?.subtitle = getString(R.string.apps_count_fmt, count)
    }

    private fun applySortOrder(source: List<AppModel>?): List<AppModel> {
        if (source.isNullOrEmpty()) return source ?: emptyList()
        val sorted = ArrayList(source)
        when (currentSort) {
            SortOrder.NAME_ASC -> sorted.sortWith { a, b -> a.label.compareTo(b.label, ignoreCase = true) }
            SortOrder.SIZE_DESC -> sorted.sortWith { a, b -> b.rawSize.compareTo(a.rawSize) }
            SortOrder.DATE_DESC -> sorted.sortWith { a, b -> b.installTime.compareTo(a.installTime) }
            SortOrder.TARGET_SDK_DESC -> sorted.sortWith { a, b -> b.targetSdk.compareTo(a.targetSdk) }
            else -> {}
        }
        return sorted
    }

    private fun applySortAndRefresh() {
        val current = viewModel.currentDisplayList.value
        val sorted = applySortOrder(current)
        adapter.setList(sorted)
        adapter.notifySelectionChanged()
        binding.rvApps.scrollToPosition(0)
    }

    private fun selectAllVisible() {
        val current = viewModel.currentDisplayList.value
        for (app in current) {
            viewModel.selectedPkgs.add(app.info.packageName)
        }
        viewModel.updateSelectedSize()
        adapter.notifySelectionChanged()
        updateSelectionUI()
    }

    private fun clearAllSelections() {
        viewModel.clearSelection()
        adapter.notifySelectionChanged()
        updateSelectionUI()
    }

    private fun showZipDialog() {
        val v = LayoutInflater.from(this).inflate(R.layout.dialog_edit_text_modern, null)
        val et = v.findViewById<EditText>(R.id.etDialogInput)
        val tvTitle = v.findViewById<TextView>(R.id.tvDialogTitle)
        val btnPositive = v.findViewById<MaterialButton>(R.id.btnPositive)
        val btnNegative = v.findViewById<MaterialButton>(R.id.btnNegative)

        tvTitle.setText(R.string.zip_selection)
        et.setHint(R.string.enter_zip_name)
        et.setText("Backup_${System.currentTimeMillis() / 1000}")

        val dialog = AlertDialog.Builder(this, R.style.CustomAlertDialog).setView(v).create()

        btnPositive.setText(R.string.compress)
        btnPositive.setOnClickListener {
            val name = et.text.toString().trim()
            if (name.isNotEmpty()) {
                viewModel.zipSelected(File(android.os.Environment.getExternalStorageDirectory(), "z/apk"), name)
                dialog.dismiss()
            }
        }

        btnNegative.setOnClickListener { dialog.dismiss() }

        dialog.show()

        dialog.window?.let { window ->
            window.setLayout((resources.displayMetrics.widthPixels * 0.9).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
            window.setBackgroundDrawableResource(android.R.color.transparent)
        }
    }

    private fun showSuccessDialog(count: Int) {
        AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle(R.string.extraction_complete)
            .setMessage(R.string.extract_success_msg)
            .setPositiveButton(R.string.ok, null)
            .setNeutralButton(R.string.go_to_folder) { _, _ ->
                val dir = File(android.os.Environment.getExternalStorageDirectory(), "z/apk")
                val intent = Intent(this, MainActivity::class.java).apply {
                    putExtra("open_folder", dir.absolutePath)
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
                finish()
            }
            .show()
    }

    private inner class AppGridAdapter : RecyclerView.Adapter<AppGridAdapter.ViewHolder>() {
        private var list: List<AppModel> = ArrayList()

        fun setList(newList: List<AppModel>?) {
            val validList = newList ?: ArrayList()
            for (app in validList) {
                app.isSelected = viewModel.selectedPkgs.contains(app.info.packageName)
            }
            list = validList
            notifyDataSetChanged()
        }

        fun notifySelectionChanged() {
            for (i in list.indices) {
                list[i].isSelected = viewModel.selectedPkgs.contains(list[i].info.packageName)
                notifyItemChanged(i, PAYLOAD_SELECTION)
            }
        }

        override fun onCreateViewHolder(p: ViewGroup, t: Int): ViewHolder {
            return ViewHolder(LayoutInflater.from(p.context).inflate(R.layout.item_app_grid_modern, p, false))
        }

        override fun onBindViewHolder(h: ViewHolder, p: Int, py: List<Any>) {
            if (py.isNotEmpty() && py.contains(PAYLOAD_SELECTION)) {
                val isSel = viewModel.selectedPkgs.contains(list[p].info.packageName)
                list[p].isSelected = isSel
                h.applySelectionState(isSel)
                return
            }
            onBindViewHolder(h, p)
        }

        override fun onBindViewHolder(h: ViewHolder, p: Int) {
            val app = list[p]
            app.isSelected = viewModel.selectedPkgs.contains(app.info.packageName)
            h.tvName.text = app.label
            h.tvSize.text = app.size

            h.tvSplitBadge?.visibility = if (app.isSplit) View.VISIBLE else View.GONE
            h.tvArchBadge?.visibility = View.GONE
            h.ivRunningStatus?.visibility = if (app.isRunning) View.VISIBLE else View.GONE
            h.tvTargetSdkBadge?.visibility = View.GONE

            h.applySelectionState(app.isSelected)

            Glide.with(h.itemView.context.applicationContext)
                .load(app.info)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .placeholder(R.drawable.ic_apps_placeholder)
                .into(h.imgIcon)

            h.itemView.setOnClickListener {
                viewModel.toggleSelection(app.info.packageName)
                app.isSelected = viewModel.selectedPkgs.contains(app.info.packageName)
                h.applySelectionState(app.isSelected)
                updateSelectionUI()
            }

            h.itemView.setOnLongClickListener {
                viewModel.toggleSelection(app.info.packageName)
                app.isSelected = viewModel.selectedPkgs.contains(app.info.packageName)
                h.applySelectionState(app.isSelected)
                updateSelectionUI()
                true
            }
        }

        override fun getItemCount(): Int = list.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val imgIcon: ImageView = v.findViewById(R.id.imgAppIcon)
            val ivRunningStatus: ImageView? = v.findViewById(R.id.ivRunningStatus)
            val tvName: TextView = v.findViewById(R.id.tvAppName)
            val tvSize: TextView = v.findViewById(R.id.tvAppSize)
            val tvSplitBadge: TextView? = v.findViewById(R.id.tvSplitBadge)
            val tvArchBadge: TextView? = v.findViewById(R.id.tvArchBadge)
            val tvTargetSdkBadge: TextView? = v.findViewById(R.id.tvTargetSdkBadge)
            val cb: CheckBox? = v.findViewById(R.id.cbSelect)

            fun applySelectionState(s: Boolean) {
                itemView.isSelected = s
                if (itemView is MaterialCardView) {
                    val card = itemView as MaterialCardView
                    card.isChecked = s
                    if (s) {
                        card.setCardBackgroundColor(Color.parseColor("#261B5E20"))
                        card.strokeColor = Color.parseColor("#4CAF50")
                        card.strokeWidth = (2.5f * itemView.context.resources.displayMetrics.density).toInt()
                    } else {
                        card.setCardBackgroundColor(Color.parseColor("#1E1E1E"))
                        card.strokeColor = Color.parseColor("#333333")
                        card.strokeWidth = (1f * itemView.context.resources.displayMetrics.density).toInt()
                    }
                }
                cb?.isChecked = s
            }
        }
    }
}
