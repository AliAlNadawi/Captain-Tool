package io.captain.tools.ui.editor.component

import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import androidx.core.widget.addTextChangedListener
import io.captain.tools.R
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.EditorSearcher

class SearchOverlay(private val root: View, initialEditor: CodeEditor? = null) {

    private var editor: CodeEditor? = initialEditor
    private val etSearchInput: EditText = root.findViewById(R.id.etSearchInput)
    private val etReplaceInput: EditText = root.findViewById(R.id.etReplaceInput)
    private val tvMatchCount: TextView = root.findViewById(R.id.tvMatchCount)
    private val replaceContainer: View = root.findViewById(R.id.replaceContainer)

    init {
        setupListeners()
    }

    fun setEditor(newEditor: CodeEditor) {
        this.editor = newEditor
        if (isVisible()) {
            updateSearch()
        }
    }

    private fun setupListeners() {
        etSearchInput.addTextChangedListener {
            updateSearch()
        }

        etSearchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_NULL) {
                navigateNext()
                true
            } else {
                false
            }
        }
        
        root.findViewById<com.google.android.material.checkbox.MaterialCheckBox>(R.id.cbMatchCase).setOnCheckedChangeListener { _, _ ->
            updateSearch()
        }

        root.findViewById<com.google.android.material.checkbox.MaterialCheckBox>(R.id.cbRegex).setOnCheckedChangeListener { _, _ ->
            updateSearch()
        }

        root.findViewById<View>(R.id.btnSearchNext).setOnClickListener {
            navigateNext()
        }

        root.findViewById<View>(R.id.btnSearchPrev).setOnClickListener {
            navigatePrev()
        }

        root.findViewById<View>(R.id.btnCloseSearch).setOnClickListener {
            hide()
        }

        root.findViewById<View>(R.id.btnReplace).setOnClickListener {
            val replaceText = etReplaceInput.text.toString()
            editor?.searcher?.replaceCurrentMatch(replaceText)
            updateMatchCount()
        }

        root.findViewById<View>(R.id.btnReplaceAll).setOnClickListener {
            val replaceText = etReplaceInput.text.toString()
            editor?.searcher?.replaceAll(replaceText)
            updateMatchCount()
        }
    }

    private fun navigateNext() {
        val currentEditor = editor ?: return
        try {
            currentEditor.searcher.gotoNext()
            currentEditor.ensureSelectionVisible()
            updateMatchCount()
        } catch (e: Exception) {
            // Ignore
        }
    }

    private fun navigatePrev() {
        val currentEditor = editor ?: return
        try {
            currentEditor.searcher.gotoPrevious()
            currentEditor.ensureSelectionVisible()
            updateMatchCount()
        } catch (e: Exception) {
            // Ignore
        }
    }

    private fun updateSearch() {
        val query = etSearchInput.text.toString()
        val currentEditor = editor ?: return
        
        if (query.isEmpty()) {
            currentEditor.searcher.stopSearch()
            tvMatchCount.text = "0/0"
            return
        }

        val cbMatchCase = root.findViewById<com.google.android.material.checkbox.MaterialCheckBox>(R.id.cbMatchCase)
        val cbRegex = root.findViewById<com.google.android.material.checkbox.MaterialCheckBox>(R.id.cbRegex)

        val options = EditorSearcher.SearchOptions(cbRegex.isChecked, cbMatchCase.isChecked)
        try {
            currentEditor.searcher.search(query, options)
            currentEditor.ensureSelectionVisible()
            updateMatchCount()
        } catch (e: Exception) {
            tvMatchCount.text = "Error"
        }
    }

    private fun updateMatchCount() {
        val currentEditor = editor ?: return
        val total = currentEditor.searcher.matchedPositionCount
        val current = currentEditor.searcher.currentMatchedPositionIndex
        tvMatchCount.text = "${if (total > 0) current + 1 else 0}/$total"
    }

    fun show(allowReplace: Boolean = true) {
        root.visibility = View.VISIBLE
        replaceContainer.visibility = if (allowReplace) View.VISIBLE else View.GONE
        etSearchInput.requestFocus()
        updateSearch()
    }

    fun hide() {
        root.visibility = View.GONE
        editor?.searcher?.stopSearch()
    }

    fun isVisible() = root.visibility == View.VISIBLE
}
