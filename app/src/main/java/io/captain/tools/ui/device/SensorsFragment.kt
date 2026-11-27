package io.captain.tools.ui.device

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.view.View
import io.captain.tools.R
import io.captain.tools.model.InfoModel
import java.util.Locale

class SensorsFragment : BaseInfoFragment(), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    private var accelerometer: Sensor? = null
    private var gyroscope: Sensor? = null
    private var magnetometer: Sensor? = null
    private var proximity: Sensor? = null
    private var light: Sensor? = null

    private val sensorData = mutableMapOf<Int, String>()
    private var lastUpdateTimestamp = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sensorManager = requireContext().getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        gyroscope = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        proximity = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        light = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        showLoading(false) // Data is live, no need for initial loader
        loadInitialList()
    }

    private fun loadInitialList() {
        val list = mutableListOf<InfoModel>()
        
        // Live Data Section
        list.add(InfoModel(getString(R.string.section_sensors), type = InfoModel.TYPE_HEADER))
        if (accelerometer != null) list.add(InfoModel(getString(R.string.sensor_accelerometer), "0|0|0", type = InfoModel.TYPE_SENSOR_LIVE))
        if (gyroscope != null) list.add(InfoModel(getString(R.string.sensor_gyroscope), "0|0|0", type = InfoModel.TYPE_SENSOR_LIVE))
        if (magnetometer != null) list.add(InfoModel(getString(R.string.sensor_magnetometer), "0|0|0", type = InfoModel.TYPE_SENSOR_LIVE))

        // Interactive Tests Section
        list.add(InfoModel(getString(R.string.section_tests), type = InfoModel.TYPE_HEADER))
        if (proximity != null) list.add(InfoModel(getString(R.string.sensor_proximity), getString(R.string.proximity_far), type = InfoModel.TYPE_SENSOR_TEST, extra = getString(R.string.proximity_hint)))
        if (light != null) list.add(InfoModel(getString(R.string.sensor_light), "0.0 Lux", type = InfoModel.TYPE_SENSOR_TEST, extra = getString(R.string.light_hint)))
        
        updateItems(list)
    }

    override fun loadData() {
        // Handled by live listeners
    }

    override fun onResume() {
        super.onResume()
        accelerometer?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        gyroscope?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        magnetometer?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        proximity?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        light?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return
        
        val currentTime = System.currentTimeMillis()
        
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE, Sensor.TYPE_MAGNETIC_FIELD -> {
                val dataString = "${event.values[0]}|${event.values[1]}|${event.values[2]}"
                sensorData[event.sensor.type] = dataString
            }
            Sensor.TYPE_PROXIMITY -> {
                val isNear = event.values[0] < event.sensor.maximumRange
                sensorData[Sensor.TYPE_PROXIMITY] = if (isNear) getString(R.string.proximity_near) else getString(R.string.proximity_far)
            }
            Sensor.TYPE_LIGHT -> {
                sensorData[Sensor.TYPE_LIGHT] = String.format(Locale.US, getString(R.string.light_lux), event.values[0])
            }
        }
        
        // Throttle UI updates to 10fps (every 100ms) to prevent lag/stutter
        if (currentTime - lastUpdateTimestamp >= 100) {
            updateLiveList()
            lastUpdateTimestamp = currentTime
        }
    }

    private fun updateLiveList() {
        val list = mutableListOf<InfoModel>()
        
        // Live Data Section
        list.add(InfoModel(getString(R.string.section_sensors), type = InfoModel.TYPE_HEADER))
        if (accelerometer != null) {
            list.add(InfoModel(getString(R.string.sensor_accelerometer), sensorData[Sensor.TYPE_ACCELEROMETER] ?: "0|0|0", type = InfoModel.TYPE_SENSOR_LIVE))
        }
        if (gyroscope != null) {
            list.add(InfoModel(getString(R.string.sensor_gyroscope), sensorData[Sensor.TYPE_GYROSCOPE] ?: "0|0|0", type = InfoModel.TYPE_SENSOR_LIVE))
        }
        if (magnetometer != null) {
            list.add(InfoModel(getString(R.string.sensor_magnetometer), sensorData[Sensor.TYPE_MAGNETIC_FIELD] ?: "0|0|0", type = InfoModel.TYPE_SENSOR_LIVE))
        }

        // Interactive Tests Section
        list.add(InfoModel(getString(R.string.section_tests), type = InfoModel.TYPE_HEADER))
        if (proximity != null) {
            list.add(InfoModel(getString(R.string.sensor_proximity), sensorData[Sensor.TYPE_PROXIMITY] ?: getString(R.string.proximity_far), type = InfoModel.TYPE_SENSOR_TEST, extra = getString(R.string.proximity_hint)))
        }
        if (light != null) {
            list.add(InfoModel(getString(R.string.sensor_light), sensorData[Sensor.TYPE_LIGHT] ?: "0.0 Lux", type = InfoModel.TYPE_SENSOR_TEST, extra = getString(R.string.light_hint)))
        }
        
        updateItems(list)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
