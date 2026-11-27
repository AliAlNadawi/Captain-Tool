package io.captain.tools.ui.editor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.Toolbar
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import dagger.hilt.android.AndroidEntryPoint
import io.captain.tools.R
import io.captain.tools.core.editor.FastManifestInjector
import io.captain.tools.core.editor.ManifestQuickEditor
import io.captain.tools.ui.common.BaseActivity
import io.captain.tools.util.ZLog
import io.captain.tools.viewmodel.QuickEditViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.*
import java.util.zip.ZipFile

@AndroidEntryPoint
class ManifestQuickEditActivity : BaseActivity() {

    private lateinit var tabLayout: TabLayout
    private lateinit var viewPager: ViewPager2
    lateinit var btnSaveChanges: MaterialButton

    val viewModel: QuickEditViewModel by viewModels()

    private var filePath: String? = null
    private var nativeBridge: io.captain.tools.core.editor.ArscNativeBridge? = null
    private var progressDialog: AlertDialog? = null

    val sdkOptions = linkedMapOf(
        "Android 5.0 (API 21)" to "21",
        "Android 6.0 (API 23)" to "23",
        "Android 7.0 (API 24)" to "24",
        "Android 8.0 (API 26)" to "26",
        "Android 9.0 (API 28)" to "28",
        "Android 10 (API 29)" to "29",
        "Android 11 (API 30)" to "30",
        "Android 12 (API 31)" to "31",
        "Android 13 (API 33)" to "33",
        "Android 14 (API 34)" to "34",
        "Android 15 (API 35)" to "35",
        "Android 16 (API 36)" to "36"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.apply {
                clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
                addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                statusBarColor = 0xFF000000.toInt()
                navigationBarColor = 0xFF000000.toInt()
            }
        }
        
        setContentView(R.layout.activity_manifest_quick_edit)

        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.apply {
            setDisplayHomeAsUpEnabled(true)
            setTitle("تعديل سريع")
        }
        toolbar.setNavigationOnClickListener { finish() }

        tabLayout = findViewById(R.id.tabLayout)
        viewPager = findViewById(R.id.viewPager)
        btnSaveChanges = findViewById(R.id.btnSaveChanges)

        filePath = intent.getStringExtra("filePath")
        if (filePath == null) {
            finish()
            return
        }

        setupViewPager()
        
        btnSaveChanges.setOnClickListener { saveChanges() }

        if (!viewModel.isDataLoaded) {
            loadData()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        nativeBridge?.release()
        try {
            File(cacheDir, "temp_manifest_quick.xml").delete()
            File(cacheDir, "temp_quick_edit.arsc").delete()
        } catch (ignored: Exception) {}
    }

    private fun setupViewPager() {
        viewPager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount(): Int = 3
            override fun createFragment(position: Int): Fragment {
                return when (position) {
                    0 -> IdentityFragment()
                    1 -> PermissionsFragment()
                    else -> RemoveAdsFragment()
                }
            }
        }

        TabLayoutMediator(tabLayout, viewPager) { tab, position ->
            tab.text = when (position) {
                0 -> "الهوية"
                1 -> "الأذونات"
                else -> "إزالة الإعلانات"
            }
        }.attach()
    }

    private fun showLoading(show: Boolean, message: String = getString(R.string.loading)) {
        if (show) {
            if (progressDialog == null) {
                val inflater = LayoutInflater.from(this)
                val view = inflater.inflate(R.layout.dialog_progress_modern, null)
                val tvMessage = view.findViewById<TextView>(R.id.tvMessage)
                tvMessage.text = message
                
                progressDialog = MaterialAlertDialogBuilder(this, R.style.TransparentDialog)
                    .setView(view)
                    .setCancelable(false)
                    .create()
            } else {
                val tvMessage = progressDialog?.findViewById<TextView>(R.id.tvMessage)
                tvMessage?.text = message
            }
            if (progressDialog?.isShowing == false) {
                progressDialog?.show()
            }
        } else {
            progressDialog?.dismiss()
            progressDialog = null
        }
    }

    private fun loadData() {
        showLoading(true, "جارٍ جلب المعلومات...")
        lifecycleScope.launch(Dispatchers.IO) {
            val path = filePath ?: return@launch
            var manifestFile: File? = null
            var bridge: io.captain.tools.core.editor.ArscNativeBridge? = null
            var tempArscFile: File? = null

            if (path.contains("!")) {
                val parts = path.split("!")
                val apkFile = File(parts[0])
                val internalPath = parts[1].removePrefix("/")
                val extractedManifest = File(cacheDir, "temp_manifest_quick.xml")
                
                try {
                    ZipFile(apkFile).use { zip ->
                        // 1. Extract Manifest
                        zip.getEntry(internalPath)?.let { entry ->
                            zip.getInputStream(entry).use { input ->
                                extractedManifest.outputStream().use { output -> input.copyTo(output) }
                            }
                        }
                        manifestFile = extractedManifest

                        // 2. ELITE EXTRACTION: Pull resources.arsc to temp file for Native mmap
                        zip.getEntry("resources.arsc")?.let { entry ->
                            val extractedArsc = File(cacheDir, "temp_quick_edit.arsc")
                            zip.getInputStream(entry).use { input ->
                                extractedArsc.outputStream().use { output -> input.copyTo(output) }
                            }
                            tempArscFile = extractedArsc
                            bridge = io.captain.tools.core.editor.ArscNativeBridge.open(extractedArsc.absolutePath)
                        }
                    }
                } catch (e: Exception) {
                    ZLog.e("QuickEdit: Extract failed", e)
                }
            } else {
                manifestFile = File(path)
                val potentialArsc = File(manifestFile!!.parent, "resources.arsc")
                if (potentialArsc.exists()) {
                    tempArscFile = potentialArsc
                    bridge = io.captain.tools.core.editor.ArscNativeBridge.open(potentialArsc.absolutePath)
                }
            }

            val data = manifestFile?.let { ManifestQuickEditor.decodeForQuickEdit(it, bridge) }

            withContext(Dispatchers.Main) {
                showLoading(false)
                
                if (data == null) {
                    Toast.makeText(this@ManifestQuickEditActivity, "فشل في تحليل المانفست", Toast.LENGTH_SHORT).show()
                    finish()
                    return@withContext
                }

                viewModel.originalXml = data.fullXml
                viewModel.cachedArscFile = tempArscFile
                nativeBridge = bridge
                viewModel.isLabelRef = data.isLabelReference
                viewModel.labelResId = data.labelResourceId
                viewModel.labelResPath = data.labelResourcePath

                viewModel.currentPackageName = data.packageName ?: ""
                viewModel.currentAppName = data.resolvedLabel ?: data.label ?: ""
                viewModel.currentResourceKey = data.resourceKey ?: ""
                viewModel.currentVersionName = data.versionName ?: ""
                viewModel.currentVersionCode = data.versionCode ?: ""
                viewModel.currentMinSdk = data.minSdkVersion ?: "21"
                viewModel.allPermissions = data.permissions
                viewModel.isDataLoaded = true

                // Notify fragments
                supportFragmentManager.fragments.forEach {
                    if (it is IdentityFragment) it.updateUI()
                    if (it is PermissionsFragment) it.updateUI()
                }
            }
        }
    }

    private fun saveChanges() {

        val xml = viewModel.originalXml ?: return
        showLoading(true, "جارٍ الحفظ...")
        
        lifecycleScope.launch(Dispatchers.IO) {
            // Reuse cached ARSC file if available to prevent double-reading/extracting
            val arscBytes = viewModel.cachedArscFile?.takeIf { it.exists() }?.readBytes()
                ?: if (filePath?.contains("!") == false) {
                    val potentialArsc = File(File(filePath!!).parent, "resources.arsc")
                    if (potentialArsc.exists()) potentialArsc.readBytes() else null
                } else null

            val result = ManifestQuickEditor.saveQuickEdit(
                this@ManifestQuickEditActivity, xml, viewModel.currentAppName, viewModel.currentVersionName, viewModel.currentVersionCode, 
                viewModel.currentMinSdk, viewModel.currentPackageName, viewModel.removedPermissions, viewModel.isLabelRef, viewModel.labelResId, viewModel.labelResPath, arscBytes,
                isRemoveAdsEnabled = viewModel.isRemoveAdsEnabled
            )
            
            withContext(Dispatchers.Main) {
                if (result == null) {
                    showLoading(false)
                    Toast.makeText(this@ManifestQuickEditActivity, "فشل في تشفير التعديلات", Toast.LENGTH_SHORT).show()
                    return@withContext
                }

                val path = filePath ?: return@withContext
                if (path.contains("!")) {
                    val apkPath = path.split("!")[0]
                    try {
                        val originalApk = File(apkPath)
                        // PROFESSIONAL SAFETY: Create a copy for modification instead of touching the original
                        val tempModApk = File(originalApk.parent, originalApk.nameWithoutExtension + "_mod.apk")
                        if (tempModApk.exists()) tempModApk.delete()
                        originalApk.copyTo(tempModApk)

                        val updates = mutableMapOf<String, ByteArray>()
                        updates["AndroidManifest.xml"] = result.manifestBytes
                        if (result.arscBytes != null) {
                            updates["resources.arsc"] = result.arscBytes
                        }

                        val success = FastManifestInjector.injectMultiple(tempModApk, updates)
                        showLoading(false)
                        if (success) {
                            Toast.makeText(this@ManifestQuickEditActivity, "تم الحفظ بنجاح كملف جديد: ${tempModApk.name}", Toast.LENGTH_LONG).show()
                            val resultIntent = Intent().apply {
                                putExtra("filePath", tempModApk.absolutePath)
                                putExtra("originalPath", originalApk.absolutePath)
                            }
                            setResult(RESULT_OK, resultIntent)
                            finish()
                        }
                    } catch (e: Exception) {
                        showLoading(false)
                        ZLog.e("QuickEdit: Injection failed", e)
                        Toast.makeText(this@ManifestQuickEditActivity, "فشل في حقن التعديلات: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                } else {
                    File(path).writeBytes(result.manifestBytes)
                    if (result.arscBytes != null) {
                        val arscFile = File(File(path).parent, "resources.arsc")
                        arscFile.writeBytes(result.arscBytes)
                    }
                    showLoading(false)
                    Toast.makeText(this@ManifestQuickEditActivity, "تم الحفظ بنجاح", Toast.LENGTH_SHORT).show()
                    val resultIntent = Intent().apply {
                        putExtra("filePath", path)
                    }
                    setResult(RESULT_OK, resultIntent)
                    finish()
                }
            }
        }
    }

    class IdentityFragment : Fragment() {
        private var etPackageName: EditText? = null
        private var etAppName: EditText? = null
        private var tvResourceKey: TextView? = null
        private var tvResourceId: TextView? = null
        private var cardResourceMeta: View? = null
        private var etVersionName: EditText? = null
        private var etVersionCode: EditText? = null
        private var spMinSdk: Spinner? = null
        private var btnRandomize: ImageButton? = null

        override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
            return inflater.inflate(R.layout.fragment_quick_edit_identity, container, false)
        }

        override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
            etPackageName = view.findViewById(R.id.etPackageName)
            etAppName = view.findViewById(R.id.etAppName)
            tvResourceKey = view.findViewById(R.id.tvResourceKey)
            tvResourceId = view.findViewById(R.id.tvResourceId)
            cardResourceMeta = view.findViewById(R.id.cardResourceMeta)
            etVersionName = view.findViewById(R.id.etVersionName)
            etVersionCode = view.findViewById(R.id.etVersionCode)
            
            val spinnerId = resources.getIdentifier("spMinSdk", "id", requireContext().packageName)
            if (spinnerId != 0) spMinSdk = view.findViewById(spinnerId)
            
            btnRandomize = view.findViewById(R.id.btnRandomize)

            setupMinSdkSpinner()
            setupListeners()
            updateUI()
        }

        private fun setupMinSdkSpinner() {
            val spinner = spMinSdk ?: return
            val activity = activity as? ManifestQuickEditActivity ?: return
            val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, activity.sdkOptions.keys.toList())
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            spinner.adapter = adapter

            spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val key = activity.sdkOptions.keys.toList()[position]
                    activity.viewModel.currentMinSdk = activity.sdkOptions[key] ?: "21"
                    (view as? TextView)?.setTextColor(0xFFFFFFFF.toInt())
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }

        private fun setupListeners() {
            val activity = activity as? ManifestQuickEditActivity ?: return
            
            btnRandomize?.setOnClickListener {
                val chars = "abcdefghijklmnopqrstuvwxyz"
                val r = Random()
                val newPkg = "com." + 
                    (1..r.nextInt(5) + 3).map { chars[r.nextInt(chars.length)] }.joinToString("") + "." +
                    (1..r.nextInt(5) + 3).map { chars[r.nextInt(chars.length)] }.joinToString("")
                etPackageName?.setText(newPkg)
            }

            etPackageName?.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val pkg = s.toString()
                    activity.viewModel.currentPackageName = pkg
                    val valid = pkg.isEmpty() || pkg.matches(Regex("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+"))
                    etPackageName?.error = if (!valid) "اسم الحزمة غير صالح (مثال: com.example.app)" else null
                    val vcValid = activity.viewModel.currentVersionCode.isEmpty() || activity.viewModel.currentVersionCode.toLongOrNull() != null
                    activity.btnSaveChanges.isEnabled = valid && vcValid
                }
                override fun afterTextChanged(s: Editable?) {}
            })
            etAppName?.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    activity.viewModel.currentAppName = s.toString()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
            etVersionName?.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    activity.viewModel.currentVersionName = s.toString()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
            etVersionCode?.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val vc = s.toString()
                    activity.viewModel.currentVersionCode = vc
                    val valid = vc.isEmpty() || vc.toLongOrNull() != null
                    etVersionCode?.error = if (!valid) "يجب أن يكون رقماً صحيحاً" else null
                    val pkgValid = activity.viewModel.currentPackageName.isEmpty() || activity.viewModel.currentPackageName.matches(Regex("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+"))
                    activity.btnSaveChanges.isEnabled = valid && pkgValid
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }

        fun updateUI() {
            if (!isAdded) return
            val activity = activity as? ManifestQuickEditActivity ?: return
            etPackageName?.setText(activity.viewModel.currentPackageName)
            etAppName?.setText(activity.viewModel.currentAppName)
            
            if (activity.viewModel.currentResourceKey.isNotEmpty() || activity.viewModel.labelResId != 0) {
                cardResourceMeta?.visibility = View.VISIBLE
                tvResourceKey?.text = getString(R.string.resource_name) + ": " + activity.viewModel.currentResourceKey
                tvResourceId?.text = String.format("ID: 0x%08X", activity.viewModel.labelResId)
            } else {
                cardResourceMeta?.visibility = View.GONE
            }

            etVersionName?.setText(activity.viewModel.currentVersionName)
            etVersionCode?.setText(activity.viewModel.currentVersionCode)
            
            val apiValue = activity.viewModel.currentMinSdk
            val index = activity.sdkOptions.values.toList().indexOf(apiValue)
            if (index != -1) spMinSdk?.setSelection(index)
        }
    }

    class PermissionsFragment : Fragment() {
        private lateinit var rvPermissions: RecyclerView
        private lateinit var etSearch: EditText
        private lateinit var tvPermissionsTitle: TextView
        private lateinit var permissionsAdapter: PermissionsAdapter

        inner class PermissionsAdapter(
            private var items: List<String>,
            private val onDelete: (String) -> Unit
        ) : RecyclerView.Adapter<PermissionsAdapter.ViewHolder>() {

            inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
                val tvName: TextView = view.findViewById(R.id.tvPermissionName)
                val tvDesc: TextView = view.findViewById(R.id.tvPermissionDesc)
                val btnDelete: View = view.findViewById(R.id.btnDelete)
            }

            fun updateItems(newItems: List<String>) {
                items = newItems
                notifyDataSetChanged()
            }

            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
                val view = layoutInflater.inflate(R.layout.item_quick_edit_permission, parent, false)
                return ViewHolder(view)
            }

            override fun onBindViewHolder(holder: ViewHolder, position: Int) {
                val perm = items[position]
                val shortName = perm.substringAfterLast(".")
                holder.tvName.text = shortName
                holder.tvDesc.text = io.captain.tools.core.system.PermissionDictionaryManager.getDescription(requireContext(), perm, "ar")
                holder.btnDelete.setOnClickListener {
                    onDelete(perm)
                }
            }

            override fun getItemCount(): Int = items.size
        }

        override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
            return inflater.inflate(R.layout.fragment_quick_edit_permissions, container, false)
        }

        override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
            rvPermissions = view.findViewById(R.id.rvPermissions)
            etSearch = view.findViewById(R.id.etSearchPermissions)
            tvPermissionsTitle = view.findViewById(R.id.tvPermissionsTitle)

            rvPermissions.layoutManager = LinearLayoutManager(requireContext())
            permissionsAdapter = PermissionsAdapter(emptyList()) { perm ->
                val activity = activity as? ManifestQuickEditActivity ?: return@PermissionsAdapter
                activity.viewModel.removedPermissions.add(perm)
                activity.viewModel.permUndoStack.push(perm)
                filterPermissions(etSearch.text.toString())
            }
            rvPermissions.adapter = permissionsAdapter

            etSearch.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    filterPermissions(s.toString())
                }
                override fun afterTextChanged(s: Editable?) {}
            })

            updateUI()
        }

        fun updateUI() {
            if (!isAdded) return
            val activity = activity as? ManifestQuickEditActivity ?: return
            filterPermissions(etSearch.text.toString())
        }

        private fun filterPermissions(query: String) {
            val activity = activity as? ManifestQuickEditActivity ?: return
            val context = context ?: return
            val activeList = activity.viewModel.allPermissions.filter { perm ->
                val desc = io.captain.tools.core.system.PermissionDictionaryManager.getDescription(context, perm, "ar")
                !activity.viewModel.removedPermissions.contains(perm) &&
                (query.isEmpty() || perm.contains(query, ignoreCase = true) || desc.contains(query, ignoreCase = true))
            }
            val activeCount = activity.viewModel.allPermissions.count { !activity.viewModel.removedPermissions.contains(it) }
            tvPermissionsTitle.text = String.format(Locale.getDefault(), "%d - الأذونات", activeCount)
            permissionsAdapter.updateItems(activeList)
        }
    }
}
