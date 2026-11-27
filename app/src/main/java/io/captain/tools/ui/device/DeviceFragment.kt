package io.captain.tools.ui.device

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import io.captain.tools.R
import io.captain.tools.model.InfoModel
import io.captain.tools.util.DeviceInfoProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DeviceFragment : BaseInfoFragment() {

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        loadData()
    }

    override val adapter = InfoAdapter { permission ->
        permissionLauncher.launch(permission)
    }

    override fun loadData() {
        showLoading(isLoading = true)
        viewLifecycleOwner.lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) {
                val data = mutableListOf<InfoModel>()
                
                // Basic Info
                data.add(InfoModel(getString(R.string.section_basic), type = InfoModel.TYPE_HEADER))
                data.addAll(DeviceInfoProvider.getDeviceBasicInfo(requireContext()))

                // Features Checklist
                data.add(InfoModel(getString(R.string.section_features), type = InfoModel.TYPE_HEADER))
                data.addAll(DeviceInfoProvider.getHardwareFeatures(requireContext()))
                data
            }
            updateItems(list)
            showLoading(isLoading = false)
        }
    }
}
