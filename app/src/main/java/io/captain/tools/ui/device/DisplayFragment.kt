package io.captain.tools.ui.device

import androidx.lifecycle.lifecycleScope
import io.captain.tools.util.DeviceInfoProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DisplayFragment : BaseInfoFragment() {
    override fun loadData() {
        showLoading(isLoading = true)
        viewLifecycleOwner.lifecycleScope.launch {
            val info = withContext(Dispatchers.IO) {
                DeviceInfoProvider.getDisplayInfo(requireContext())
            }
            updateItems(info)
            showLoading(isLoading = false)
        }
    }
}
