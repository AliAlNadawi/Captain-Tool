package io.captain.tools.core.video

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import io.captain.tools.util.ZLog
import java.lang.ref.WeakReference

/**
 * Manages Smart Sleep Mode logic.
 */
object SleepModeManager {
    private const val REDUCTION_INTERVAL_MS = 20 * 60 * 1000L // 20 minutes

    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = false
    private var contextRef: WeakReference<Context>? = null

    private val volumeReductionRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            reduceVolume()
            handler.postDelayed(this, REDUCTION_INTERVAL_MS)
        }
    }

    fun start(ctx: Context, startImmediately: Boolean) {
        if (isRunning) return
        this.contextRef = WeakReference(ctx.applicationContext)
        isRunning = true

        if (startImmediately) {
            handler.post(volumeReductionRunnable)
        } else {
            handler.postDelayed(volumeReductionRunnable, REDUCTION_INTERVAL_MS)
        }
        ZLog.i("Sleep Mode Started. startImmediately: $startImmediately")
    }

    fun stop() {
        isRunning = false
        handler.removeCallbacks(volumeReductionRunnable)
        contextRef = null
        ZLog.i("Sleep Mode Stopped")
    }

    fun isRunning(): Boolean = isRunning

    fun extendTimer() {
        if (!isRunning) return
        val ctx = contextRef?.get() ?: return

        val audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

        // Restore one level if possible
        if (currentVolume < maxVolume) {
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
        }

        // Reset timer
        handler.removeCallbacks(volumeReductionRunnable)
        handler.postDelayed(volumeReductionRunnable, REDUCTION_INTERVAL_MS)
        ZLog.i("Sleep timer extended and volume restored via Shake.")
    }

    private fun reduceVolume() {
        val ctx = contextRef?.get() ?: run {
            stop()
            return
        }

        val audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

        if (currentVolume > 0) {
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
            val newVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            ZLog.i("Volume reduced. Current level: $newVolume")

            if (newVolume == 0) {
                triggerFinalShutdown()
            }
        } else {
            triggerFinalShutdown()
        }
    }

    private fun triggerFinalShutdown() {
        ZLog.i("Volume is zero. Triggering final shutdown.")
        isRunning = false

        handler.postDelayed({
            val ctx = contextRef?.get()
            if (ctx is android.app.Activity) {
                ctx.finish()
            }
            android.os.Process.killProcess(android.os.Process.myPid())
            System.exit(0)
        }, 1500)
    }
}
