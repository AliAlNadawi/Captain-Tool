package io.captain.tools.ui.main

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.textfield.TextInputEditText
import io.captain.tools.R
import io.captain.tools.core.system.SearchManager
import io.captain.tools.model.FileModel
import io.captain.tools.model.SearchOptions
import io.captain.tools.ui.adapter.FileAdapter
import io.captain.tools.util.formatSize
import javax.inject.Inject

/**
 * Controller to handle all Search UI and logic, decoupling it from MainActivity.
 */
class SearchController @Inject constructor() {

    private var searchProgressDialog: AlertDialog? = null
    private var searchResultsDialog: BottomSheetDialog? = null
    private var currentSearchOptions: SearchOptions? = null

    fun showAdvancedSearchDialog(activity: MainActivity, onSearchRequested: (SearchOptions) -> Unit) {
        val view = activity.layoutInflater.inflate(R.layout.dialog_advanced_search, null)
        val dialog = AlertDialog.Builder(activity, R.style.CustomAlertDialog).setView(view).create()

        val etSearch = view.findViewById<TextInputEditText>(R.id.etSearchQuery)
        val cbSubdirs = view.findViewById<CheckBox>(R.id.cbSearchSubdirs)
        val cbAdvanced = view.findViewById<CheckBox>(R.id.cbAdvancedSearch)
        val advancedSection = view.findViewById<View>(R.id.advancedSection)
        val tvSizeFilter = view.findViewById<TextView>(R.id.tvSizeFilter)
        val etTextToFind = view.findViewById<TextInputEditText>(R.id.etTextToFind)
        val cbMatchCase = view.findViewById<CheckBox>(R.id.cbMatchCase)
        val cbRegex = view.findViewById<CheckBox>(R.id.cbRegex)

        var minSize: Long = -1
        var maxSize: Long = -1

        tvSizeFilter.text = activity.getString(R.string.size_filter) + ": Unlimited - Unlimited"
        etTextToFind.hint = activity.getString(R.string.text_to_find)

        cbAdvanced.setOnCheckedChangeListener { _, isChecked ->
            advancedSection.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        tvSizeFilter.setOnClickListener {
            showSizeFilterDialog(activity) { min, max ->
                minSize = min
                maxSize = max
                val minStr = if (min == -1L) "Unlimited" else min.formatSize()
                val maxStr = if (max == -1L) "Unlimited" else max.formatSize()
                tvSizeFilter.text = activity.getString(R.string.size_filter) + ": $minStr - $maxStr"
            }
        }

        view.findViewById<View>(R.id.btnSearchHistory).setOnClickListener {
            showSearchHistoryDialog(activity) { selectedQuery ->
                etSearch.setText(selectedQuery)
            }
        }

        view.findViewById<View>(R.id.btnCancel).setOnClickListener { dialog.dismiss() }
        view.findViewById<View>(R.id.btnOk).setOnClickListener {
            var query = etSearch.text.toString()
            val textToFind = etTextToFind.text.toString()

            if (query.isEmpty()) {
                if (cbAdvanced.isChecked && textToFind.isNotEmpty()) {
                    query = "*" 
                } else {
                    etSearch.error = activity.getString(R.string.required_with_wildcard)
                    return@setOnClickListener
                }
            }

            saveSearchHistory(activity, query)

            val options = SearchOptions(
                query = query,
                searchSubdirs = cbSubdirs.isChecked,
                advancedSearch = cbAdvanced.isChecked,
                minSize = minSize,
                maxSize = maxSize,
                textToFind = textToFind,
                matchCase = cbMatchCase.isChecked,
                isRegex = cbRegex.isChecked
            )

            dialog.dismiss()
            onSearchRequested(options)
        }

        dialog.show()
    }

    fun startNewSearch(activity: MainActivity, options: SearchOptions, rootPath: String) {
        currentSearchOptions = options

        val progressView = activity.layoutInflater.inflate(R.layout.dialog_search_progress_modern, null)
        searchProgressDialog = AlertDialog.Builder(activity, R.style.CustomAlertDialog).setView(progressView).setCancelable(false).create()

        searchProgressDialog?.show()
        searchProgressDialog?.window?.let { window ->
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window.setLayout((activity.resources.displayMetrics.widthPixels * 0.90).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        progressView.findViewById<TextView>(R.id.tvProgressTitle)?.text = activity.getString(R.string.searching)
        val tvCurrentName = progressView.findViewById<TextView>(R.id.tvCurrentName)
        val tvCurrentPath = progressView.findViewById<TextView>(R.id.tvCurrentPath)
        val tvFoundCount = progressView.findViewById<TextView>(R.id.tvFoundCount)

        val btnStop = progressView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnStopSearch)
        btnStop.text = activity.getString(R.string.stop_search)
        btnStop.setOnClickListener {
            SearchManager.stopSearch()
            searchProgressDialog?.dismiss()
        }

        val btnShow = progressView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnShowResults)
        btnShow.text = activity.getString(R.string.show_results)
        btnShow.setOnClickListener {
            showSearchResultsDialog(activity, SearchManager.getResults())
        }

        SearchManager.startSearch(rootPath, options, object : SearchManager.SearchListener {
            override fun onMatchFound(item: FileModel) {
                activity.runOnUiThread {
                    tvCurrentName.text = item.name
                    searchResultsDialog?.let { dialog ->
                        if (dialog.isShowing) {
                            val rv = dialog.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvResults)
                            val adapter = rv?.adapter as? FileAdapter
                            adapter?.let {
                                it.addItem(item)
                                dialog.findViewById<TextView>(R.id.tvResultsTitle)?.text = activity.getString(R.string.search_results_title, it.itemCount)
                            }
                        }
                    }
                }
            }

            override fun onProgress(currentPath: String, foundCount: Int) {
                activity.runOnUiThread {
                    tvCurrentPath.text = currentPath
                    tvFoundCount.text = activity.getString(R.string.found_label) + ": $foundCount"
                }
            }

            override fun onFinished(results: List<FileModel>) {
                activity.runOnUiThread {
                    searchProgressDialog?.dismiss()
                    if (results.isEmpty()) {
                        Toast.makeText(activity, R.string.no_results_found, Toast.LENGTH_LONG).show()
                    } else {
                        showSearchResultsDialog(activity, results)
                    }
                }
            }
        })
    }

    private fun showSearchResultsDialog(activity: MainActivity, results: List<FileModel>) {
        if (searchResultsDialog?.isShowing == true) return

        val view = activity.layoutInflater.inflate(R.layout.dialog_search_results, null)
        searchResultsDialog = BottomSheetDialog(activity)
        searchResultsDialog?.setContentView(view)

        val tvTitle = view.findViewById<TextView>(R.id.tvResultsTitle)
        tvTitle.text = activity.getString(R.string.search_results_title, results.size)

        val tilFilter = view.findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.tilFilter)
        val etFilter = view.findViewById<EditText>(R.id.etFilterResults)
        etFilter.hint = activity.getString(R.string.filter_hint)

        val rv = view.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvResults)
        rv.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(activity)

        val adapter = FileAdapter(
            results.toMutableList(),
            activity.activePane?.getSelectedPaths() ?: mutableSetOf(),
            activity.getModifiedPaths() ?: mutableSetOf(),
            activity.getThumbnailCache(),
            activity.getThumbnailExecutor(),
            activity.getIconCacheDir(),
            activity.getSettingsManager(),
            object : FileAdapter.OnFileItemClickListener {
                override fun onFileClick(file: FileModel, position: Int) {
                    searchResultsDialog?.dismiss()
                    activity.goToLocation(file, true)
                }
                override fun onFileLongClick(file: FileModel, position: Int) {
                    activity.showContextMenu(file, activity.activePane!!)
                }
                override fun onIconClick(file: FileModel, position: Int) {}
            }
        )

        rv.adapter = adapter

        view.findViewById<View>(R.id.btnResultsSearch).setOnClickListener {
            if (tilFilter.visibility == View.VISIBLE) {
                tilFilter.visibility = View.GONE
                etFilter.text.clear()
                adapter.filterLocally("")
            } else {
                tilFilter.visibility = View.VISIBLE
                etFilter.requestFocus()
                val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(etFilter, InputMethodManager.SHOW_IMPLICIT)
            }
        }

        etFilter.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                adapter.filterLocally(s?.toString() ?: "")
                tvTitle.text = "search results (${adapter.itemCount})"
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        view.findViewById<View>(R.id.btnExpand).setOnClickListener {
            searchResultsDialog?.dismiss()
            searchProgressDialog?.dismiss()
            SearchManager.stopSearch()
            activity.activePane?.getViewModel()?.setResults(adapter.getItems(), currentSearchOptions?.query)
            // MainActivity should handle the closing button visibility
        }

        val btnSelectAll = view.findViewById<android.widget.Button>(R.id.btnSelectAll)
        btnSelectAll.text = activity.getString(R.string.select_all)
        btnSelectAll.setOnClickListener {
            adapter.toggleSelectAllVisible()
            val hasSelection = adapter.getSelectedPaths().isNotEmpty()
            btnSelectAll.text = if (hasSelection) activity.getString(R.string.deselect_all) else activity.getString(R.string.select_all)
        }

        view.findViewById<android.widget.Button>(R.id.btnClose).setOnClickListener { searchResultsDialog?.dismiss() }

        searchResultsDialog?.show()
    }

    private fun showSizeFilterDialog(activity: MainActivity, callback: (Long, Long) -> Unit) {
        val view = activity.layoutInflater.inflate(R.layout.dialog_edit_text_modern, null)
        val etInput = view.findViewById<TextInputEditText>(R.id.etDialogInput)
        val tvTitle = view.findViewById<TextView>(R.id.tvDialogTitle)
        
        tvTitle.text = activity.getString(R.string.size_filter)
        etInput.hint = activity.getString(R.string.min_size_hint)
        etInput.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        
        val dialog = AlertDialog.Builder(activity, R.style.CustomAlertDialog).setView(view).create()
            
        view.findViewById<View>(R.id.btnPositive).setOnClickListener {
            val minMb = etInput.text.toString().toLongOrNull() ?: -1L
            val minBytes = if (minMb > 0) minMb * 1024 * 1024 else -1L
            callback(minBytes, -1L)
            dialog.dismiss()
        }
        
        view.findViewById<View>(R.id.btnNegative).setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun saveSearchHistory(context: Context, query: String) {
        val prefs = context.getSharedPreferences("search_history", Context.MODE_PRIVATE)
        val history = prefs.getStringSet("queries", mutableSetOf())?.toMutableSet() ?: mutableSetOf()
        history.add(query)
        prefs.edit().putStringSet("queries", history).apply()
    }

    private fun showSearchHistoryDialog(activity: MainActivity, onSelected: (String) -> Unit) {
        val prefs = activity.getSharedPreferences("search_history", Context.MODE_PRIVATE)
        val history = prefs.getStringSet("queries", emptySet())?.toList()?.sorted() ?: emptyList()
        
        if (history.isEmpty()) {
            Toast.makeText(activity, R.string.no_history, Toast.LENGTH_SHORT).show()
            return
        }

        AlertDialog.Builder(activity, R.style.CustomAlertDialog)
            .setTitle(R.string.search_history)
            .setItems(history.toTypedArray()) { _, which -> onSelected(history[which]) }
            .show()
    }
}
