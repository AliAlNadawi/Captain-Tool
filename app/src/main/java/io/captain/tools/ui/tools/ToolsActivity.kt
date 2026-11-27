package io.captain.tools.ui.tools

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.captain.tools.R
import io.captain.tools.databinding.ActivityToolsBinding
import io.captain.tools.ui.tools.cleaner.JunkCleanerActivity
import io.captain.tools.ui.device.DeviceInfoActivity
import io.captain.tools.ui.apps.AppsActivity

class ToolsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityToolsBinding
    private lateinit var adapter: ToolsAdapter
    private var allTools = mutableListOf<ToolItem>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityToolsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.appBarLayout.setPadding(0, systemBars.top, 0, 0)
            v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom)
            insets
        }

        setupToolbar()
        setupRecyclerView()
        setupSearch()
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupRecyclerView() {
        allTools = mutableListOf(
            ToolItem(R.id.tool_junk_cleaner, R.string.junk_cleaner_short, R.string.junk_cleaner_desc, R.drawable.ic_broom),
            ToolItem(R.id.tool_debloater, R.string.debloater_title, R.string.debloater_desc, R.drawable.ic_trash_bin),
            ToolItem(R.id.tool_pdf_tools, R.string.pdf_tools_short, R.string.pdf_tools_desc, R.drawable.ic_tc_pdf),
            ToolItem(R.id.tool_text_editor, R.string.text_editor_short, R.string.text_editor_desc, R.drawable.ic_tc_editor),
            ToolItem(R.id.tool_key_management, R.string.create_signing_key, R.string.create_signing_key_desc, R.drawable.ic_key),
            ToolItem(R.id.tool_device_info, R.string.nav_device_info, R.string.device_info_desc, R.drawable.ic_device)
        )

        adapter = ToolsAdapter(allTools.toMutableList()) { tool ->
            handleToolClick(tool)
        }

        binding.rvTools.layoutManager = GridLayoutManager(this, 2)
        binding.rvTools.adapter = adapter
        
        binding.rvTools.animation = AnimationUtils.loadAnimation(this, android.R.anim.fade_in)
    }

    private fun setupSearch() {
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterTools(s.toString())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun filterTools(query: String) {
        if (query.isEmpty()) {
            adapter.updateItems(allTools)
            return
        }

        val filtered = allTools.filter { 
            getString(it.titleRes).contains(query, ignoreCase = true) 
        }
        adapter.updateItems(filtered)
    }

    private fun handleToolClick(tool: ToolItem) {
        when (tool.id) {
            R.id.tool_junk_cleaner -> {
                startActivity(Intent(this, JunkCleanerActivity::class.java))
            }
            R.id.tool_pdf_tools -> {
                startActivity(Intent(this, PdfToolsActivity::class.java))
            }
            R.id.tool_text_editor -> {
                val intent = Intent(this, io.captain.tools.ui.editor.TextEditorActivityV2::class.java).apply {
                    putExtra("isNewFile", true)
                }
                startActivity(intent)
            }
            R.id.tool_debloater -> {
                startActivity(Intent(this, DebloaterActivity::class.java))
            }
            R.id.tool_device_info -> {
                startActivity(Intent(this, DeviceInfoActivity::class.java))
            }
            R.id.tool_key_management -> {
                startActivity(Intent(this, io.captain.tools.ui.common.KeyManagementActivity::class.java))
            }
        }
    }

    data class ToolItem(val id: Int, val titleRes: Int, val descRes: Int, val iconRes: Int)

    inner class ToolsAdapter(
        private var items: MutableList<ToolItem>,
        private val onItemClick: (ToolItem) -> Unit
    ) : RecyclerView.Adapter<ToolsAdapter.ViewHolder>() {

        fun updateItems(newItems: List<ToolItem>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_tool_card, parent, false))
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount() = items.size

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.ivToolIcon)
            val title: TextView = view.findViewById(R.id.tvToolTitle)
            val desc: TextView = view.findViewById(R.id.tvToolDesc)

            fun bind(item: ToolItem) {
                icon.setImageResource(item.iconRes)
                title.setText(item.titleRes)
                desc.setText(item.descRes)
                itemView.setOnClickListener { onItemClick(item) }
            }
        }
    }
}
