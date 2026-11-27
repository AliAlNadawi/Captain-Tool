package io.captain.tools.util

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Resources
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.WindowManager
import io.captain.tools.R
import io.captain.tools.model.InfoModel
import java.io.BufferedReader
import java.io.File
import java.io.FileReader
import java.io.RandomAccessFile
import java.util.*

/**
 * Utility class to provide various device and system information.
 */
object DeviceInfoProvider {

    private var cachedFeatures: List<InfoModel>? = null

    fun getDeviceBasicInfo(context: Context): List<InfoModel> {
        val list = mutableListOf<InfoModel>()
        
        list.add(InfoModel(context.getString(R.string.model_label), Build.MODEL))
        
        val brand = Build.BRAND.replaceFirstChar { it.uppercase() }
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        if (brand == manufacturer) {
            list.add(InfoModel(context.getString(R.string.brand_label), brand))
        } else {
            list.add(InfoModel(context.getString(R.string.brand_label), brand))
            list.add(InfoModel(context.getString(R.string.manufacturer_label), manufacturer))
        }

        list.add(InfoModel(context.getString(R.string.board_label), Build.BOARD))
        list.add(InfoModel(context.getString(R.string.hardware_label), Build.HARDWARE))
        list.add(InfoModel("Android ID", Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: context.getString(R.string.unknown)))

        return list
    }

    fun getSystemInfo(context: Context): List<InfoModel> {
        val list = mutableListOf<InfoModel>()
        
        // Android Version Header Card
        list.add(getAndroidVersionHeader(context))
        
        list.add(InfoModel(context.getString(R.string.codename_label), getAndroidCodename()))
        list.add(InfoModel(context.getString(R.string.api_level_label), Build.VERSION.SDK_INT.toString()))
        list.add(InfoModel(context.getString(R.string.released_with_label), getReleasedWith()))
        list.add(InfoModel(context.getString(R.string.security_patch_label), Build.VERSION.SECURITY_PATCH))
        list.add(InfoModel(context.getString(R.string.bootloader_label), Build.BOOTLOADER))
        list.add(InfoModel(context.getString(R.string.build_number_label), Build.DISPLAY))
        list.add(InfoModel(context.getString(R.string.baseband_label), Build.getRadioVersion() ?: context.getString(R.string.unknown)))
        list.add(InfoModel("Java VM", System.getProperty("java.vm.version") ?: context.getString(R.string.unknown)))
        list.add(InfoModel(context.getString(R.string.kernel_label), System.getProperty("os.version") ?: context.getString(R.string.unknown)))
        
        val locale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.resources.configuration.locales[0]
        } else {
            context.resources.configuration.locale
        }
        list.add(InfoModel(context.getString(R.string.language_label), "${locale.displayLanguage} (${locale})"))
        
        val tz = TimeZone.getDefault()
        list.add(InfoModel(context.getString(R.string.timezone_label), "${tz.id} (${tz.getDisplayName(false, TimeZone.SHORT)})"))

        return list
    }

    private fun getAndroidVersionHeader(context: Context): InfoModel {
        val version = "Android ${Build.VERSION.RELEASE}"
        val codename = getAndroidCodename()
        val extra = "${context.getString(R.string.security_patch_label)}: ${Build.VERSION.SECURITY_PATCH}"
        
        // Use reflection to find the internal platlogo resource or a custom mapping
        val iconRes = getOSLogoResource()
        
        return InfoModel(version, codename, type = InfoModel.TYPE_VERSION_CARD, extra = extra, iconRes = iconRes)
    }

    private fun getOSLogoResource(): Int {
        // Since we don't have all version PNGs in drawable, 
        // we can fallback to the system platlogo if possible or use a default
        // For a professional look, we should ideally have ic_android_14, ic_android_13, etc.
        // For now, I'll return the generic one, but I'll add logic to detect if we can get it from system
        return try {
            val platLogoId = Resources.getSystem().getIdentifier("android_logo", "drawable", "android")
            if (platLogoId != 0) platLogoId else R.drawable.ic_android_logo
        } catch (e: Exception) {
            R.drawable.ic_android_logo
        }
    }

    private fun getAndroidCodename(): String {
        // Codenames are internal Google names, usually kept in English or translated descriptively
        return when (Build.VERSION.SDK_INT) {
            35 -> "Vanilla Ice Cream"
            34 -> "Upside Down Cake"
            33 -> "Tiramisu"
            32, 31 -> "Snow Cone"
            30 -> "Red Velvet Cake"
            29 -> "Quince Tart"
            28 -> "Pie"
            27, 26 -> "Oreo"
            else -> "Android ${Build.VERSION.RELEASE}"
        }
    }

    private fun getReleasedWith(): String {
        // This is a simplified estimation
        val release = try { Build.VERSION.RELEASE.toInt() } catch (e: Exception) { 0 }
        return if (Build.VERSION.SDK_INT >= 34) "Android 14"
        else if (Build.VERSION.SDK_INT >= 33) "Android 13"
        else if (release > 0) "Android ${release - 1}"
        else "Android ${Build.VERSION.RELEASE}"
    }

    fun getHardwareFeatures(context: Context): List<InfoModel> {
        cachedFeatures?.let { return it }
        
        val list = mutableListOf<InfoModel>()
        val pm = context.packageManager

        val features = mapOf(
            context.getString(R.string.feature_nfc) to PackageManager.FEATURE_NFC,
            context.getString(R.string.feature_bluetooth) to PackageManager.FEATURE_BLUETOOTH,
            context.getString(R.string.feature_wifi) to PackageManager.FEATURE_WIFI,
            context.getString(R.string.feature_gps) to PackageManager.FEATURE_LOCATION_GPS,
            context.getString(R.string.feature_fingerprint) to PackageManager.FEATURE_FINGERPRINT,
            context.getString(R.string.feature_camera) to PackageManager.FEATURE_CAMERA_ANY,
            context.getString(R.string.feature_microphone) to PackageManager.FEATURE_MICROPHONE,
            context.getString(R.string.feature_usb_host) to PackageManager.FEATURE_USB_HOST
        )

        features.forEach { (name, feature) ->
            list.add(InfoModel(name, "", type = InfoModel.TYPE_FEATURE, isSupported = pm.hasSystemFeature(feature)))
        }

        cachedFeatures = list
        return list
    }

    fun getDisplayInfo(context: Context): List<InfoModel> {
        val list = mutableListOf<InfoModel>()
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val display = windowManager.defaultDisplay
        val metrics = DisplayMetrics()
        display.getRealMetrics(metrics)

        val res = "${metrics.widthPixels} x ${metrics.heightPixels}"
        list.add(InfoModel(context.getString(R.string.resolution_label), res))
        
        val dpi = "${metrics.densityDpi} (x${metrics.density})"
        list.add(InfoModel("DPI", dpi))
        
        val refreshRate = String.format(Locale.US, "%.0f Hz", display.refreshRate)
        list.add(InfoModel(context.getString(R.string.refresh_rate_label), refreshRate))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val modes = display.supportedModes
            val rates = modes.map { String.format(Locale.US, "%.0fHz", it.refreshRate) }.distinct().joinToString(", ")
            list.add(InfoModel(context.getString(R.string.supported_rates_label), rates))
        }

        val x = Math.pow(metrics.widthPixels.toDouble() / metrics.xdpi.toDouble(), 2.0)
        val y = Math.pow(metrics.heightPixels.toDouble() / metrics.ydpi.toDouble(), 2.0)
        val screenInches = Math.sqrt(x + y)
        val sizeStr = String.format(Locale.US, "%.2f\"", screenInches)
        list.add(InfoModel(context.getString(R.string.screen_size_label), sizeStr))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val hdrCaps = display.hdrCapabilities
            val hdrTypes = hdrCaps.supportedHdrTypes
            if (hdrTypes.isNotEmpty()) {
                val hdrStr = hdrTypes.joinToString(", ") { type ->
                    when (type) {
                        1 -> "Dolby Vision"
                        2 -> "HDR10"
                        3 -> "HLG"
                        4 -> "HDR10+"
                        else -> context.getString(R.string.unknown)
                    }
                }
                list.add(InfoModel(context.getString(R.string.hdr_support_label), hdrStr))
            } else {
                list.add(InfoModel(context.getString(R.string.hdr_support_label), context.getString(R.string.not_supported)))
            }
        }
        
        return list
    }

    fun getBatteryInfo(context: Context, intent: Intent?): List<InfoModel> {
        val list = mutableListOf<InfoModel>()
        val batteryIntent = intent ?: context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        
        batteryIntent?.let {
            val level = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val percent = (level * 100 / scale.toFloat()).toInt()
            list.add(InfoModel(context.getString(R.string.battery_level_label), "$percent%"))

            val status = it.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val statusStr = when (status) {
                BatteryManager.BATTERY_STATUS_CHARGING -> context.getString(R.string.battery_status_charging)
                BatteryManager.BATTERY_STATUS_DISCHARGING -> context.getString(R.string.battery_status_discharging)
                BatteryManager.BATTERY_STATUS_FULL -> context.getString(R.string.battery_status_full)
                BatteryManager.BATTERY_STATUS_NOT_CHARGING -> context.getString(R.string.battery_status_not_charging)
                else -> context.getString(R.string.unknown)
            }
            list.add(InfoModel(context.getString(R.string.battery_status_label), statusStr))

            val health = it.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)
            val healthStr = when (health) {
                BatteryManager.BATTERY_HEALTH_GOOD -> context.getString(R.string.battery_health_good)
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> context.getString(R.string.battery_health_overheat)
                BatteryManager.BATTERY_HEALTH_DEAD -> context.getString(R.string.battery_health_dead)
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> context.getString(R.string.battery_health_voltage)
                else -> context.getString(R.string.battery_health_normal)
            }
            list.add(InfoModel(context.getString(R.string.battery_health_label), healthStr))

            val temp = it.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) / 10.0
            list.add(InfoModel(context.getString(R.string.battery_temp_label), "$temp °C"))

            val voltage = it.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) / 1000.0
            list.add(InfoModel(context.getString(R.string.voltage), "$voltage V"))
            
            val tech = it.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: context.getString(R.string.unknown)
            list.add(InfoModel(context.getString(R.string.technology), tech))
        }
        return list
    }

    fun getCpuInfo(context: Context): List<InfoModel> {
        val list = mutableListOf<InfoModel>()
        
        list.add(InfoModel(context.getString(R.string.cpu_processor_label), Build.HARDWARE))
        
        val cores = Runtime.getRuntime().availableProcessors()
        list.add(InfoModel(context.getString(R.string.cpu_cores_label), cores.toString()))
        
        // Frequencies for each core
        for (i in 0 until cores) {
            val freq = getCpuFrequency(i)
            if (freq != "Unknown") {
                list.add(InfoModel(context.getString(R.string.core_label, i), freq))
            }
        }

        val abis = Build.SUPPORTED_ABIS.joinToString(", ")
        list.add(InfoModel(context.getString(R.string.architecture_label), abis))

        // CPU Features (NEON, etc)
        val features = getCpuFeatures()
        if (features.isNotEmpty()) {
            list.add(InfoModel(context.getString(R.string.cpu_features_label), features))
        }

        // GPU Info
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val configInfo = am.deviceConfigurationInfo
        list.add(InfoModel(context.getString(R.string.gpu_version_label), configInfo.glEsVersion))

        return list
    }

    private fun getCpuFeatures(): String {
        return try {
            val reader = BufferedReader(FileReader("/proc/cpuinfo"))
            var line: String?
            var features = ""
            while (reader.readLine().also { line = it } != null) {
                if (line!!.startsWith("Features") || line!!.startsWith("flags")) {
                    features = line!!.substringAfter(":").trim()
                    break
                }
            }
            reader.close()
            features
        } catch (e: Exception) {
            ""
        }
    }

    private fun getCpuFrequency(core: Int): String {
        return try {
            val file = File("/sys/devices/system/cpu/cpu$core/cpufreq/cpuinfo_max_freq")
            if (file.exists()) {
                val reader = RandomAccessFile(file, "r")
                val freqKHz = reader.readLine().toLong()
                reader.close()
                "${freqKHz / 1000} MHz"
            } else "Unknown"
        } catch (e: Exception) {
            "Unknown"
        }
    }

}
