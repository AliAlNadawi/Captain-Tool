package io.captain.tools.ui.editor

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.captain.tools.R
import io.captain.tools.ui.editor.model.EditorTabModel
import io.captain.tools.ui.editor.viewmodel.EditorViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@dagger.hilt.android.AndroidEntryPoint
class FragmentTabManager : Fragment() {

    private lateinit var rvTabs: RecyclerView
    private var adapter: TabListAdapter? = null
    private lateinit var viewModel: EditorViewModel

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val v = inflater.inflate(R.layout.fragment_tabs_manager, container, false)
        rvTabs = v.findViewById(R.id.rvTabs)
        v.findViewById<View>(R.id.btnSaveAll).setOnClickListener {
            (activity as? TextEditorActivityV2)?.saveAllTabs()
        }
        v.findViewById<View>(R.id.btnAddTab).setOnClickListener {
            (activity as? TextEditorActivityV2)?.showImportCreateDialog()
        }
        return v
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewModel = ViewModelProvider(requireActivity())[EditorViewModel::class.java]
        rvTabs.layoutManager = LinearLayoutManager(context)
        observeTabs()
    }

    private fun observeTabs() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.openTabs.collectLatest { tabs ->
                val activity = activity as? TextEditorActivityV2 ?: return@collectLatest
                adapter = TabListAdapter(tabs) { tab, action ->
                    when (action) {
                        TabAction.CLOSE -> activity.closeTab(tab)
                        TabAction.SELECT -> activity.selectTab(tab)
                    }
                }
                rvTabs.adapter = adapter
            }
        }
    }

    fun refreshList() {
        // Now handled by observation
    }

    private enum class TabAction { CLOSE, SELECT }

    private class TabListAdapter(
        private val tabs: List<EditorTabModel>,
        private val onAction: (EditorTabModel, TabAction) -> Unit
    ) : RecyclerView.Adapter<TabListAdapter.ViewHolder>() {

        class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val title: TextView = v.findViewById(R.id.tvTabTitle)
            val path: TextView = v.findViewById(R.id.tvTabPath)
            val close: ImageView = v.findViewById(R.id.btnCloseTab)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_editor_tab_list, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val tab = tabs[position]
            holder.title.text = if (tab.isModified) "${tab.title} *" else tab.title
            holder.path.text = tab.file.parent ?: "/"
            
            holder.itemView.setOnClickListener { onAction(tab, TabAction.SELECT) }
            holder.close.setOnClickListener { onAction(tab, TabAction.CLOSE) }
        }

        override fun getItemCount() = tabs.size
    }
}
