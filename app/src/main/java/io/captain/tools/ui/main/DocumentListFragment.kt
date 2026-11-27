package io.captain.tools.ui.main

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import io.captain.tools.R
import io.captain.tools.databinding.FragmentDocumentListBinding
import io.captain.tools.model.FileModel
import io.captain.tools.ui.adapter.DocumentAdapter
import io.captain.tools.viewmodel.DocumentsViewModel

class DocumentListFragment : Fragment() {

    private var _binding: FragmentDocumentListBinding? = null
    private val binding get() = _binding!!
    
    private lateinit var viewModel: DocumentsViewModel
    private var categoryId: String? = null
    private var adapter: DocumentAdapter? = null
    private var currentFiles: List<FileModel> = emptyList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDocumentListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewModel = ViewModelProvider(requireActivity())[DocumentsViewModel::class.java]
        
        arguments?.let {
            categoryId = it.getString(ARG_CAT_ID)
        }
        
        setupRecyclerView()
        observeViewModel()
    }

    private fun setupRecyclerView() {
        adapter = DocumentAdapter(
            emptyList(),
            viewModel.selectedPaths.value ?: emptySet(),
            onItemClick = { (requireActivity() as? DocumentsActivity)?.onFileClicked(it) },
            onItemLongClick = { (requireActivity() as? DocumentsActivity)?.onFileLongClicked(it) },
            onMoreClick = { /* Optional */ }
        )

        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerView.adapter = adapter
        updateUI(emptyList())
    }

    private fun observeViewModel() {
        viewModel.categories.observe(viewLifecycleOwner) { cats ->
            val myFiles = cats.find { it.id == categoryId }?.files?.map { FileModel(it) } ?: emptyList()
            currentFiles = myFiles
            adapter?.updateData(myFiles, viewModel.selectedPaths.value ?: emptySet())
            updateUI(myFiles)
        }

        viewModel.selectedPaths.observe(viewLifecycleOwner) { selectedPaths ->
            adapter?.updateData(currentFiles, selectedPaths)
        }
    }

    private fun updateUI(files: List<FileModel>) {
        if (_binding == null) return
        if (files.isEmpty()) {
            binding.emptyLayout.visibility = View.VISIBLE
            binding.tvEmpty.text = getString(R.string.no_results)
            binding.recyclerView.visibility = View.GONE
        } else {
            binding.emptyLayout.visibility = View.GONE
            binding.recyclerView.visibility = View.VISIBLE
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_CAT_ID = "category_id"

        fun newInstance(categoryId: String): DocumentListFragment {
            return DocumentListFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_CAT_ID, categoryId)
                }
            }
        }
    }
}
