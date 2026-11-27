package io.captain.tools.ui.main

import android.animation.ValueAnimator
import android.content.Context
import android.os.PowerManager
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.GravityCompat
import com.google.android.material.progressindicator.CircularProgressIndicator
import io.captain.tools.R
import io.captain.tools.core.NativeEngine
import io.captain.tools.util.ZLog
import io.captain.tools.viewmodel.MainViewModel
import javax.inject.Inject

/**
 * Controller to handle System-level monitoring (Thermal, Storage) in MainActivity.
 */
class SystemController @Inject constructor() {

    private var thermalListener: PowerManager.OnThermalStatusChangedListener? = null
    private var isStorageAnimationDone = false

    fun updateStorageUI(activity: MainActivity, info: MainViewModel.StorageInfo) {
        val drawerBinding = activity.binding.navView.findViewById<View>(R.id.navDrawerLayout) ?: return

        val tvPercent = drawerBinding.findViewById<TextView>(R.id.tvStoragePercent)
        val progressCircular = drawerBinding.findViewById<CircularProgressIndicator>(R.id.storageProgressCircular)
        val progressLinear = drawerBinding.findViewById<ProgressBar>(R.id.storageProgressLinear)
        val tvDetails = drawerBinding.findViewById<TextView>(R.id.tvStorageDetails)

        tvDetails?.text = activity.getString(R.string.storage_details_fmt, info.totalStr, info.freeStr)

        if (activity.binding.drawerLayout.isDrawerOpen(GravityCompat.START) && !isStorageAnimationDone) {
            startStorageAnimation(info.percentage, tvPercent, progressCircular, progressLinear)
        } else if (isStorageAnimationDone) {
            tvPercent?.text = "${info.percentage}%"
            progressCircular?.progress = info.percentage
            progressLinear?.progress = info.percentage
        }
    }

    fun resetAnimation() {
        isStorageAnimationDone = false
    }

    fun startStorageAnimation(percent: Int, tvPercent: TextView?, circular: CircularProgressIndicator?, linear: ProgressBar?) {
        if (isStorageAnimationDone) return
        isStorageAnimationDone = true

        ValueAnimator.ofInt(0, percent).apply {
            duration = 1200
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener { animator ->
                val animatedValue = animator.animatedValue as Int
                tvPercent?.text = "$animatedValue%"
                circular?.progress = animatedValue
                linear?.progress = animatedValue
            }
            start()
        }
    }

    fun setupThermalMonitoring(activity: MainActivity) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            try {
                val powerManager = activity.getSystemService(Context.POWER_SERVICE) as PowerManager
                thermalListener = PowerManager.OnThermalStatusChangedListener { status ->
                    ZLog.d("SYSTEM: Thermal Status Changed: $status")
                    NativeEngine.updateThermalStatus(status)
                }
                powerManager.addThermalStatusListener(thermalListener!!)
            } catch (e: Exception) {
                ZLog.e("SYSTEM: Failed to setup thermal monitoring", e)
            }
        }
    }

    fun cleanup(activity: MainActivity) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            thermalListener?.let {
                val powerManager = activity.getSystemService(Context.POWER_SERVICE) as PowerManager
                powerManager.removeThermalStatusListener(it)
            }
        }
    }
}
