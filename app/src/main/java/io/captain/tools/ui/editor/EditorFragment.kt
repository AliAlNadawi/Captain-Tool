package io.captain.tools.ui.editor

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import io.captain.tools.databinding.FragmentEditorBinding
import io.captain.tools.ui.editor.model.EditorTabModel
import io.captain.tools.ui.editor.viewmodel.EditorViewModel
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.event.ContentChangeEvent
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@dagger.hilt.android.AndroidEntryPoint
class EditorFragment : Fragment() {

    private var _binding: FragmentEditorBinding? = null
    private val binding get() = _binding!!
    
    private lateinit var viewModel: EditorViewModel
    private var tabId: String? = null

    companion object {
        fun newInstance(tabId: String): EditorFragment {
            val frag = EditorFragment()
            frag.arguments = Bundle().apply { putString("tabId", tabId) }
            return frag
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tabId = arguments?.getString("tabId")
        viewModel = ViewModelProvider(requireActivity())[EditorViewModel::class.java]
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentEditorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupEditor()
        loadContent()
        observeSettings()
    }

    private fun observeSettings() {
        lifecycleScope.launch {
            viewModel.isRtlMode.collectLatest { isRtl ->
                // STABLE RTL PROTOCOL (MT Manager Mirror)
                // 1. Keep Editor View in LTR to maintain code structure and indentation
                binding.editor.layoutDirection = View.LAYOUT_DIRECTION_LTR
                
                // 2. CRITICAL: Bidi engine MUST be enabled for Arabic characters to be shaped/joined.
                binding.editor.text.setBidiEnabled(true)
                
                // 3. Show direction indicators only when RTL mode is active for power users
                binding.editor.props.showBidiDirectionIndicator = isRtl

                // 5. Force LTR text direction for the editor to prevent "1 = x" reversing
                binding.editor.setTextDirection(View.TEXT_DIRECTION_LTR)
                binding.editor.setLineNumberAlign(android.graphics.Paint.Align.RIGHT)
                
                // Adaptive wordwrap
                binding.editor.setWordwrap(binding.editor.isWordwrap, true, isRtl)
                
                // Force engine to re-calculate Bidi runs and re-draw
                binding.editor.invalidate()
            }
        }

        lifecycleScope.launch {
            viewModel.selectedFont.collectLatest { fontId ->
                try {
                    val typeface = when (fontId) {
                        "noto_arabic" -> android.graphics.Typeface.createFromAsset(requireContext().assets, "fonts/noto_arabic.ttf")
                        "ibm_plex" -> android.graphics.Typeface.createFromAsset(requireContext().assets, "fonts/ibm_plex.ttf")
                        "tajawal" -> android.graphics.Typeface.createFromAsset(requireContext().assets, "fonts/tajawal.ttf")
                        "jetbrains_mono" -> android.graphics.Typeface.createFromAsset(requireContext().assets, "fonts/jetbrains_mono.ttf")
                        else -> android.graphics.Typeface.createFromAsset(requireContext().assets, "fonts/Mono.ttf")
                    }
                    binding.editor.setTypefaceText(typeface)
                } catch (e: Exception) {
                    binding.editor.setTypefaceText(android.graphics.Typeface.MONOSPACE)
                    io.captain.tools.util.ZLog.e("Failed to load font: $fontId", e)
                }
                binding.editor.invalidate()
            }
        }
    }

    private var updateJob: kotlinx.coroutines.Job? = null

    private fun setupEditor() {
        val tab = getTabModel() ?: return
        binding.editor.setEditorLanguage(viewModel.getSyntaxHub().getLanguageForFile(tab.file.name))
        binding.editor.setupCaptainTheme()
        binding.editor.setHighlightCurrentLine(true)
        
        binding.editor.subscribeEvent(SelectionChangeEvent::class.java) { event, _ ->
            tab.cursorLine = event.left.line + 1
            tab.cursorColumn = event.left.column + 1
            (activity as? TextEditorActivityV2)?.updateCursorInfo(tab.cursorLine, tab.cursorColumn)
        }
        
        binding.editor.subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
            updateJob?.cancel()
            updateJob = lifecycleScope.launch {
                kotlinx.coroutines.delay(500) // 500ms debounce
                tabId?.let { id ->
                    viewModel.updateContent(id, binding.editor.text.toString())
                }
            }
        }
    }

    private fun loadContent() {
        val id = tabId ?: return
        val cachedContent = viewModel.getContent(id)
        
        if (cachedContent != null) {
            binding.editor.setText(cachedContent)
            return
        }

        val tab = viewModel.getTab(id) ?: return
        binding.loadingLayout.visibility = View.VISIBLE
        io.captain.tools.core.system.TaskScheduler.submit(object : io.captain.tools.core.system.TaskScheduler.Task("Load Editor Content", io.captain.tools.core.system.TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    val content = tab.file.readText()
                    
                    io.captain.tools.core.system.TaskScheduler.runOnMain {
                        viewModel.setInitialContent(id, content)
                        binding.editor.setText(content)
                        binding.loadingLayout.visibility = View.GONE
                    }
                } catch (e: Exception) {
                    io.captain.tools.core.system.TaskScheduler.runOnMain {
                        binding.loadingLayout.visibility = View.GONE
                        android.widget.Toast.makeText(context, "Error: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
        })
    }

    fun getEditor() = binding.editor
    fun getTabModel(): EditorTabModel? = tabId?.let { viewModel.getTab(it) }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
