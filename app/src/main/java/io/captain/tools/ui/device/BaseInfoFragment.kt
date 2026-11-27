package io.captain.tools.ui.device

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import io.captain.tools.databinding.FragmentInfoListBinding
import io.captain.tools.model.InfoModel

/**
 * Base fragment for device info tabs to ensure UI consistency and code reuse.
 */
abstract class BaseInfoFragment : Fragment() {

    private var _binding: FragmentInfoListBinding? = null
    protected val binding get() = _binding!!
    
    protected open val adapter = InfoAdapter()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentInfoListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerView.adapter = adapter
        
        loadData()
    }

    /**
     * Subclasses must implement this to provide their specific data.
     */
    abstract fun loadData()

    protected fun showLoading(isLoading: Boolean) {
        binding.progressBar.isVisible = isLoading
        binding.recyclerView.isVisible = !isLoading
    }

    protected fun updateItems(items: List<InfoModel>) {
        adapter.submitList(items)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
