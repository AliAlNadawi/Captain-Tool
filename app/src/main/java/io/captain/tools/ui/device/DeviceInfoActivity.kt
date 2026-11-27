package io.captain.tools.ui.device

import io.captain.tools.ui.common.BaseActivity




import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.Menu
import android.view.MenuItem
import android.view.animation.AnimationUtils
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayoutMediator
import io.captain.tools.R
import io.captain.tools.databinding.ActivityDeviceInfoBinding
import io.captain.tools.databinding.BottomSheetExportBinding
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.util.ReportGenerator
import kotlinx.coroutines.launch
import java.io.File
import androidx.core.content.FileProvider

class DeviceInfoActivity : BaseActivity() {

    private lateinit var binding: ActivityDeviceInfoBinding

    // ─── Tab configuration ────────────────────────────────────────────────────

    private data class TabConfig(val labelRes: Int, val iconRes: Int)

    private val tabs = listOf(
        TabConfig(R.string.tab_device,  R.drawable.ic_tab_device),
        TabConfig(R.string.tab_system,  R.drawable.ic_tab_system),
        TabConfig(R.string.tab_display, R.drawable.ic_tab_display),
        TabConfig(R.string.tab_battery, R.drawable.ic_tab_battery),
        TabConfig(R.string.tab_cpu,     R.drawable.ic_tab_cpu),
        TabConfig(R.string.tab_sensors, R.drawable.ic_tab_sensors)
    )

    // ─── Lifecycle ────────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        val startTime = System.currentTimeMillis()
        io.captain.tools.util.ZLog.i("⏱️ [Performance] DeviceInfoActivity: onCreate START")
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityDeviceInfoBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyWindowInsets()
        setupStatusBar()
        setupToolbar()
        setupDeviceHeader()
        setupViewPager()
        animateHeaderEntrance()
        io.captain.tools.util.ZLog.i("⏱️ [Performance] DeviceInfoActivity: onCreate FINISHED in ${System.currentTimeMillis() - startTime}ms")
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.menu_device_info, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_share -> { showExportBottomSheet(); true }
        else -> super.onOptionsItemSelected(item)
    }

    // ─── UI Setup ─────────────────────────────────────────────────────────────

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.appBarLayout.updatePadding(top = bars.top)
            binding.root.updatePadding(left = bars.left, right = bars.right, bottom = bars.bottom)
            insets
        }
    }

    private fun setupStatusBar() {
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    /** Populate the collapsible header with live device data. */
    private fun setupDeviceHeader() {
        val manufacturer = Build.MANUFACTURER
            .replaceFirstChar { it.uppercaseChar() }
        val model = Build.MODEL.removePrefix(manufacturer).trim()

        binding.tvDeviceBrand.text = manufacturer
        binding.tvDeviceModel.text = model.ifBlank { Build.MODEL }
        binding.tvAndroidVersion.text = getString(
            R.string.android_version_fmt,
            Build.VERSION.RELEASE,
            Build.VERSION.SDK_INT
        )

        // Chip: security patch date (API 23+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val chipText = getString(R.string.security_patch_fmt, Build.VERSION.SECURITY_PATCH)
            binding.chipSecurityPatch.text = chipText
            binding.chipSecurityPatch.visibility = android.view.View.VISIBLE
        }
    }

    private fun animateHeaderEntrance() {
        val fadeSlide = AnimationUtils.loadAnimation(this, R.anim.fade_slide_up)
        binding.headerContent.startAnimation(fadeSlide)
    }

    // ─── ViewPager + Tabs ─────────────────────────────────────────────────────

    private fun setupViewPager() {
        binding.viewPager.adapter = InfoPagerAdapter(this)
        binding.viewPager.offscreenPageLimit = tabs.size

        // Smooth fade+scale transition between pages
        binding.viewPager.setPageTransformer { page, position ->
            val absPos = Math.abs(position)
            page.alpha = 1f - absPos * 0.25f
            page.scaleY = 1f - absPos * 0.02f
        }

        TabLayoutMediator(binding.tabLayout, binding.viewPager) { tab, position ->
            tab.setText(tabs[position].labelRes)
            tab.setIcon(tabs[position].iconRes)
        }.attach()

        // Keep the AppBarLayout expanded when scrolling back to page 0
        binding.viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                if (position == 0) binding.appBarLayout.setExpanded(true, true)
            }
        })
    }

    // ─── Export Bottom Sheet ──────────────────────────────────────────────────

    /**
     * Modern Bottom Sheet replaces the chained AlertDialogs for a cleaner UX.
     */
    private fun showExportBottomSheet() {
        val sheetBinding = BottomSheetExportBinding.inflate(layoutInflater)
        val sheet = BottomSheetDialog(this, R.style.BottomSheetTheme)
        sheet.setContentView(sheetBinding.root)

        sheetBinding.btnSharePdf.setOnClickListener  { sheet.dismiss(); exportPdf(share = true) }
        sheetBinding.btnSavePdf.setOnClickListener   { sheet.dismiss(); exportPdf(share = false) }
        sheetBinding.btnShareText.setOnClickListener { sheet.dismiss(); exportText(share = true) }
        sheetBinding.btnSaveText.setOnClickListener  { sheet.dismiss(); exportText(share = false) }

        sheet.show()
    }

    // ─── Export logic ─────────────────────────────────────────────────────────

    private fun exportPdf(share: Boolean) {
        val progress = showProgressDialog(getString(R.string.generating_report))
        lifecycleScope.launch {
            runCatching { ReportGenerator.generatePdfReport(this@DeviceInfoActivity) }
                .onSuccess { file ->
                    progress.dismiss()
                    if (file != null) {
                        if (share) shareFile(file, "application/pdf")
                        else saveReport(file, "Captain_Device_Report.pdf")
                    } else {
                        showSnackbar(getString(R.string.export_failed))
                    }
                }
                .onFailure { e ->
                    progress.dismiss()
                    showSnackbar("${getString(R.string.export_failed)}: ${e.localizedMessage}")
                }
        }
    }

    private fun exportText(share: Boolean) {
        lifecycleScope.launch {
            runCatching { ReportGenerator.generateTextReport(this@DeviceInfoActivity) }
                .onSuccess { text ->
                    if (share) {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        startActivity(Intent.createChooser(intent, getString(R.string.share_report)))
                    } else {
                        val file = File(cacheDir, "Captain_Device_Report.txt")
                        file.writeText(text)
                        saveReport(file, "Captain_Device_Report.txt")
                    }
                }
                .onFailure { e ->
                    showSnackbar("${getString(R.string.export_failed)}: ${e.localizedMessage}")
                }
        }
    }

    // ─── File Saving ──────────────────────────────────────────────────────────

    private fun saveReport(sourceFile: File, fileName: String) {
        val dir = File(Environment.getExternalStorageDirectory(), "z/apk")
        if (!dir.exists()) dir.mkdirs()

        runCatching {
            val target = File(dir, fileName)
            sourceFile.copyTo(target, overwrite = true)
            onFileSaved(dir)
        }.onFailure { e ->
            showSnackbar("${getString(R.string.save_failed)}: ${e.localizedMessage}")
        }
    }

    private fun onFileSaved(dir: File) {
        Snackbar.make(binding.root, getString(R.string.saved_successfully), Snackbar.LENGTH_LONG)
            .setAction(getString(R.string.open_folder)) {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        putExtra("open_folder", dir.absolutePath)
                        flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                )
            }
            .setBackgroundTint(ContextCompat.getColor(this, R.color.colorAccent))
            .setTextColor(Color.WHITE)
            .setActionTextColor(Color.WHITE)
            .show()
    }

    private fun shareFile(file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(this, "${packageName}.provider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share_report)))
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    private fun showProgressDialog(message: String): androidx.appcompat.app.AlertDialog =
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setMessage(message)
            .setCancelable(false)
            .show()

    private fun showSnackbar(message: String) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).show()
    }

    // ─── Pager Adapter ────────────────────────────────────────────────────────

    private class InfoPagerAdapter(activity: AppCompatActivity) : FragmentStateAdapter(activity) {

        override fun getItemCount(): Int = 6

        override fun createFragment(position: Int): Fragment = when (position) {
            0 -> DeviceFragment()
            1 -> SystemFragment()
            2 -> DisplayFragment()
            3 -> BatteryFragment()
            4 -> CpuFragment()
            5 -> SensorsFragment()
            else -> throw IllegalStateException("Unknown tab position: $position")
        }
    }
}
