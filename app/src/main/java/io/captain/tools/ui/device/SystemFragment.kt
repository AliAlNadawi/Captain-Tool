package io.captain.tools.ui.device

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import io.captain.tools.R
import io.captain.tools.model.InfoModel
import io.captain.tools.util.DeviceInfoProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SystemFragment : BaseInfoFragment() {

    override fun loadData() {
        showLoading(isLoading = true)
        viewLifecycleOwner.lifecycleScope.launch {
            val info = withContext(Dispatchers.IO) {
                DeviceInfoProvider.getSystemInfo(requireContext())
            }
            
            val list = mutableListOf<InfoModel>()
            // Android Version Card first
            if (info.isNotEmpty() && info[0].type == InfoModel.TYPE_VERSION_CARD) {
                list.add(info[0])
            }
            
            // Add the rest of system info
            if (info.size > 1) {
                list.addAll(info.subList(1, info.size))
            }
            
            updateItems(list)
            showLoading(isLoading = false)
        }
    }

    override val adapter = InfoAdapter { action ->
        // No special actions for now
    }
}
