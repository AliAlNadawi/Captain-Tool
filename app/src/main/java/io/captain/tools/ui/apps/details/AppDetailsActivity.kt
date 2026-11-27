package io.captain.tools.ui.apps.details

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import io.captain.tools.R
import io.captain.tools.databinding.ActivityAppDetailsBinding
import io.captain.tools.model.AppModel
import io.captain.tools.ui.main.MainActivity
import io.captain.tools.ui.studio.StudioActivity
import io.captain.tools.util.PermissionMapper
import io.captain.tools.viewmodel.AppsViewModel
import java.io.File
import java.util.Date

class AppDetailsActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_APP_MODEL = "extra_app_model"

        @JvmStatic
        fun getIntent(context: Context, model: AppModel): Intent {
            return Intent(context, AppDetailsActivity::class.java).apply {
                putExtra(EXTRA_APP_MODEL, model)
            }
        }
    }

    private lateinit var binding: ActivityAppDetailsBinding
    private var appModel: AppModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAppDetailsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        appModel = intent.getParcelableExtra(EXTRA_APP_MODEL)
        val app = appModel
        if (app == null) {
            finish()
            return
        }

        setupToolbar()
        setupHeader(app)
        setupActions(app)
        setupGeneralInfo(app)
        setupPaths(app)
        setupPermissions(app)
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.apply {
            setDisplayHomeAsUpEnabled(true)
            setTitle(R.string.app_info_title)
        }
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupHeader(app: AppModel) {
        val ivIcon = findViewById<ImageView>(R.id.ivAppIcon)
        val tvLabel = findViewById<TextView>(R.id.tvAppLabel)
        val tvPkg = findViewById<TextView>(R.id.tvPackageName)
        val tvVer = findViewById<TextView>(R.id.tvVersionInfo)
        val cgBadges = findViewById<ChipGroup>(R.id.cgBadges)

        Glide.with(this).load(app.info).into(ivIcon)
        tvLabel.text = app.label
        tvPkg.text = app.packageName
        tvVer.text = getString(R.string.version_fmt, app.version)

        cgBadges.removeAllViews()
        val isSystem = (app.info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        addBadge(cgBadges, if (isSystem) getString(R.string.system_app) else getString(R.string.user_app), R.color.success)

        if (app.isSplit) {
            addBadge(cgBadges, "SPLIT", R.color.blue_mountain)
        }
        if (!app.architecture.isNullOrEmpty() && app.architecture != "Unknown") {
            addBadge(cgBadges, app.architecture, R.color.lilac_bush_purple)
        }
        if (app.isDebuggable) {
            addBadge(cgBadges, "Debuggable", R.color.pure_red)
        }
    }

    private fun addBadge(group: ChipGroup, text: String, colorRes: Int) {
        val chip = Chip(this).apply {
            this.text = text
            setChipBackgroundColorResource(colorRes)
            setTextColor(getColor(android.R.color.white))
            chipStrokeWidth = 0f
            isClickable = false
            textSize = 10f
        }
        group.addView(chip)
    }

    private fun setupActions(app: AppModel) {
        setupAction(findViewById(R.id.actionOpen), R.string.open, R.drawable.ic_play) {
            val i = packageManager.getLaunchIntentForPackage(app.packageName)
            if (i != null) startActivity(i)
            else Toast.makeText(this, R.string.cannot_launch_app, Toast.LENGTH_SHORT).show()
        }
        setupAction(findViewById(R.id.actionShare), R.string.share, R.drawable.ic_share) { shareApk(app) }
        setupAction(findViewById(R.id.actionExtract), R.string.extract, R.drawable.ic_save) { extractApk(app) }
        setupAction(findViewById(R.id.actionDelete), R.string.delete, R.drawable.ic_delete) { uninstallApp(app) }
    }

    private fun setupAction(view: View, labelRes: Int, iconRes: Int, listener: View.OnClickListener) {
        view.findViewById<TextView>(R.id.tvActionLabel)?.setText(labelRes)
        view.findViewById<ImageView>(R.id.ivActionIcon)?.setImageResource(iconRes)
        view.setOnClickListener(listener)
    }

    private fun openInStudio(app: AppModel) {
        val studioIntent = Intent(this, StudioActivity::class.java).apply {
            putExtra("apk_path", app.info.sourceDir)
            putExtra("package_name", app.packageName)
        }
        startActivity(studioIntent)
        Toast.makeText(this, getString(R.string.nav_studio) + ": " + app.label, Toast.LENGTH_SHORT).show()
    }

    private fun setupGeneralInfo(app: AppModel) {
        val container = findViewById<ViewGroup>(R.id.llGeneralInfo)
        container.removeAllViews()
        addInfoRow(container, getString(R.string.package_name), app.packageName)
        addInfoRow(container, getString(R.string.version), app.version)
        addInfoRow(container, "Target SDK", app.targetSdk.toString())
        addInfoRow(container, "Min SDK", app.minSdk.toString())

        try {
            val pi = packageManager.getPackageInfo(app.packageName, 0)
            addInfoRow(container, getString(R.string.install_time), Date(pi.firstInstallTime).toString())
            addInfoRow(container, getString(R.string.last_update), Date(pi.lastUpdateTime).toString())
        } catch (ignored: Exception) {
        }
    }

    private fun addInfoRow(container: ViewGroup, title: String, value: String) {
        val row = layoutInflater.inflate(R.layout.item_app_info_row, container, false)
        row.findViewById<TextView>(R.id.tvRowTitle).text = title
        row.findViewById<TextView>(R.id.tvRowValue).text = value
        container.addView(row)
    }

    private fun setupPaths(app: AppModel) {
        setupPathRow(findViewById(R.id.pathSource), getString(R.string.source_dir), app.info.sourceDir)
        setupPathRow(findViewById(R.id.pathData), getString(R.string.data_dir), app.info.dataDir)

        val nativeRow = findViewById<View>(R.id.pathNative)
        if (app.info.nativeLibraryDir != null) {
            setupPathRow(nativeRow, getString(R.string.native_lib_dir), app.info.nativeLibraryDir)
        } else {
            nativeRow.visibility = View.GONE
        }
    }

    private fun setupPathRow(view: View, title: String, path: String) {
        view.findViewById<TextView>(R.id.tvPathTitle)?.text = title
        view.findViewById<TextView>(R.id.tvPathValue)?.text = path
        view.setOnClickListener { openInExplorer(path) }
    }

    private fun openInExplorer(path: String) {
        val file = File(path)
        val targetPath = if (file.isDirectory) file.absolutePath else file.parent ?: file.absolutePath

        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra("open_folder", targetPath)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
        finish()
    }

    private fun setupPermissions(app: AppModel) {
        val rv = findViewById<RecyclerView>(R.id.rvPermissions)
        rv.layoutManager = LinearLayoutManager(this)

        val permissions = mutableListOf<PermissionRowItem>()
        try {
            val pi = packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
            val requested = pi.requestedPermissions
            val flags = pi.requestedPermissionsFlags
            if (requested != null) {
                for (i in requested.indices) {
                    val perm = requested[i]
                    val granted = flags != null && i < flags.size && (flags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                    if (granted) {
                        val detail = PermissionMapper.getDetail(perm)
                        permissions.add(PermissionRowItem(perm, detail))
                    }
                }
            }
        } catch (e: Exception) {
            io.captain.tools.util.ZLog.e("AppDetailsActivity: Failed to load permissions", e)
        }

        permissions.sortByDescending { it.detail.priority }
        rv.adapter = PermissionAdapter(permissions)
    }

    private fun shareApk(app: AppModel) {
        val source = File(app.info.sourceDir)
        if (!source.exists()) return
        val uri = FileProvider.getUriForFile(this, "$packageName.provider", source)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share)))
    }

    private fun extractApk(app: AppModel) {
        val dir = File(android.os.Environment.getExternalStorageDirectory(), "z/apk")
        if (dir.exists() || dir.mkdirs()) {
            val list = listOf(app)
            ViewModelProvider(this)[AppsViewModel::class.java].extractApps(list, dir)
        }
    }

    private fun uninstallApp(app: AppModel) {
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))
        startActivity(intent)
    }

    class PermissionRowItem(
        val name: String,
        val detail: PermissionMapper.PermissionDetail
    )

    private inner class PermissionAdapter(
        private val items: List<PermissionRowItem>
    ) : RecyclerView.Adapter<PermissionViewHolder>() {

        override fun onCreateViewHolder(p: ViewGroup, t: Int): PermissionViewHolder {
            return PermissionViewHolder(
                LayoutInflater.from(p.context).inflate(R.layout.item_permission_modern, p, false)
            )
        }

        override fun onBindViewHolder(h: PermissionViewHolder, p: Int) {
            val item = items[p]
            val friendlyName = if (item.detail.titleRes != 0) {
                getString(item.detail.titleRes)
            } else {
                PermissionMapper.getFriendlyName(item.name)
            }
            h.tvTitle.text = getString(R.string.perm_format, friendlyName)
            h.tvTechnical.text = item.name
            h.ivIcon.setImageResource(item.detail.iconRes)
        }

        override fun getItemCount(): Int = items.size
    }

    private class PermissionViewHolder(v: View) : RecyclerView.ViewHolder(v) {
        val tvTitle: TextView = v.findViewById(R.id.perm_title)
        val tvTechnical: TextView = v.findViewById(R.id.perm_technical_name)
        val ivIcon: ImageView = v.findViewById(R.id.perm_icon)
    }
}
