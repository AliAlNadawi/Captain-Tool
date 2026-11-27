package io.captain.tools.core.video

import android.app.*
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import io.captain.tools.R
import io.captain.tools.ui.common.VideoViewerActivity
import io.captain.tools.util.ShakeDetector

/**
 * Foreground service to keep Sleep Mode and Audio alive.
 * Includes background shake detection for timer extension.
 */
class SleepModeService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private val binder = LocalBinder()
    
    private var sensorManager: SensorManager? = null
    private var shakeDetector: ShakeDetector? = null

    inner class LocalBinder : Binder() {
        fun getService(): SleepModeService = this@SleepModeService
    }

    companion object {
        private const val CHANNEL_ID = "sleep_mode_channel"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, SleepModeService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SleepModeService::class.java))
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        setupShakeDetection()
    }

    private fun setupShakeDetection() {
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        shakeDetector = ShakeDetector {
            if (SleepModeManager.isRunning()) {
                SleepModeManager.extendTimer()
                vibrateFeedback()
            }
        }
        
        sensorManager?.registerListener(
            shakeDetector,
            sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER),
            SensorManager.SENSOR_DELAY_UI
        )
    }

    private fun vibrateFeedback() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            manager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(100, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(100)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, createNotification())
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onBind(intent: Intent?): IBinder? {
        return if (intent?.action == null) binder else super.onBind(intent)
    }

    fun setPlayer(player: androidx.media3.common.Player) {
        if (mediaSession?.player == player) return
        mediaSession?.release()
        mediaSession = MediaSession.Builder(this, player).build()
    }

    override fun onDestroy() {
        sensorManager?.unregisterListener(shakeDetector)
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    private fun createNotification(): Notification {
        val notificationIntent = Intent(this, VideoViewerActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent,
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.sleep_mode))
            .setContentText(getString(R.string.sleep_mode_activated))
            .setSmallIcon(R.drawable.ic_volume)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "Sleep Mode Service Channel",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(serviceChannel)
        }
    }
}
