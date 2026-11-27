package io.captain.tools.ui.device

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.lifecycle.lifecycleScope
import io.captain.tools.util.DeviceInfoProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BatteryFragment : BaseInfoFragment() {
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (context != null) {
                // For battery updates, we don't show the full-screen loader to avoid flickering
                viewLifecycleOwner.lifecycleScope.launch {
                    val info = withContext(Dispatchers.IO) {
                        DeviceInfoProvider.getBatteryInfo(context, intent)
                    }
                    updateItems(info)
                }
            }
        }
    }

    override fun loadData() {
        showLoading(isLoading = true)
        viewLifecycleOwner.lifecycleScope.launch {
            val info = withContext(Dispatchers.IO) {
                DeviceInfoProvider.getBatteryInfo(requireContext(), null)
            }
            updateItems(info)
            showLoading(isLoading = false)
        }
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requireContext().registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            requireContext().registerReceiver(batteryReceiver, filter)
        }
    }

    override fun onPause() {
        super.onPause()
        requireContext().unregisterReceiver(batteryReceiver)
    }
}
