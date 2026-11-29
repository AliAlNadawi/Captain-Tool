package io.captain.tools.core.system

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import io.captain.tools.R
import io.captain.tools.util.ZLog
import io.captain.tools.util.formatSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * FileTransferService — خدمة أندرويد بالواجهة (Foreground Service) لضمان استمرار عمليات النسخ والنقل.
 * تماثل تماماً ما تفعله التطبيقات العالمية (Solid Explorer / MT Manager / MiXplorer):
 * - تمنع قتل أندرويد لعملية النقل إذا انطفأت الشاشة أو خرج المستخدم من التطبيق.
 * - إشعار حي يعرض: اسم الملف، السرعة (MB/s)، الحجم المنقول، وشريط التقدم.
 * - زر "إلغاء" مباشر في الإشعار لإيقاف العملية في أي لحظة.
 * - حجز WakeLock مؤقت لمنع الدخول في Doze Mode أثناء النقل.
 */
class FileTransferService : Service() {

    companion object {
        private const val TAG = "FileTransferService"
        const val CHANNEL_ID = "file_transfer_channel"
        const val NOTIFICATION_ID = 2001

        const val ACTION_START_TRANSFER = "io.captain.tools.action.START_TRANSFER"
        const val ACTION_CANCEL_TRANSFER = "io.captain.tools.action.CANCEL_TRANSFER"

        const val EXTRA_IS_COPY = "extra_is_copy"
        const val EXTRA_TOTAL_FILES = "extra_total_files"

        // جسر اتصال متزامن وتفاعلي بين الخدمة وأي واجهة مستخدم نشطة
        private val _transferState = MutableStateFlow<FileTransferEngine.ProgressInfo?>(null)
        val transferState: StateFlow<FileTransferEngine.ProgressInfo?> = _transferState.asStateFlow()

        private val _isServiceActive = MutableStateFlow(false)
        val isServiceActive: StateFlow<Boolean> = _isServiceActive.asStateFlow()

        @Volatile
        var isCancelledRequested = false
            private set

        fun notifyProgress(info: FileTransferEngine.ProgressInfo) {
            _transferState.value = info
        }

        fun resetState() {
            isCancelledRequested = false
            _transferState.value = null
            _isServiceActive.value = false
        }

        fun requestCancel() {
            ZLog.d("$TAG: Cancellation requested from UI or Notification.")
            isCancelledRequested = true
        }

        fun start(context: Context, isCopy: Boolean, totalFiles: Int) {
            resetState()
            _isServiceActive.value = true
            val intent = Intent(context, FileTransferService::class.java).apply {
                action = ACTION_START_TRANSFER
                putExtra(EXTRA_IS_COPY, isCopy)
                putExtra(EXTRA_TOTAL_FILES, totalFiles)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FileTransferService::class.java)
            context.stopService(intent)
            resetState()
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var notificationManager: NotificationManager
    private var isCopyOperation = true
    private var lastNotificationUpdateTime = 0L

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()

        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CaptainTools:FileTransferWakeLock")?.apply {
            setReferenceCounted(false)
            acquire(30 * 60 * 1000L /* 30 minutes max */)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_TRANSFER -> {
                requestCancel()
                updateNotificationWithCancelling()
            }
            ACTION_START_TRANSFER -> {
                isCopyOperation = intent.getBooleanExtra(EXTRA_IS_COPY, true)
                startForegroundWithInitialNotification()
            }
        }
        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "File Operations",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows live file copy and move progress with transfer speeds"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun startForegroundWithInitialNotification() {
        val title = if (isCopyOperation) getString(R.string.copying_progress, 0L, 0L, "...") else getString(R.string.processing)
        val notification = buildNotification(title, "0 B / 0 B (0 B/s)", 0)

        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else 0

        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundType)
        } catch (e: Exception) {
            ZLog.e("Failed to start foreground service: ${e.message}", e)
        }
    }

    fun updateProgressNotification(info: FileTransferEngine.ProgressInfo) {
        val now = System.currentTimeMillis()
        // تحديث الإشعار كل 500 ميلي ثانية لتجنب الضغط على نظام إشعارات أندرويد
        if (now - lastNotificationUpdateTime < 500 && info.totalPercent < 100) return
        lastNotificationUpdateTime = now

        val title = if (isCopyOperation) "جاري النسخ: ${info.currentFileName}" else "جاري النقل: ${info.currentFileName}"
        val text = "${info.bytesTransferred.formatSize()} / ${info.totalBytes.formatSize()} • ${info.formattedSpeed} • ${info.totalPercent}%"

        val notification = buildNotification(title, text, info.totalPercent)
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun updateNotificationWithCancelling() {
        val notification = buildNotification("جاري الإلغاء...", "يتم إيقاف النقل وتنظيف الملفات...", -1)
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(title: String, content: String, progress: Int): android.app.Notification {
        val cancelIntent = Intent(this, FileTransferService::class.java).apply {
            action = ACTION_CANCEL_TRANSFER
        }
        val cancelPendingIntent = PendingIntent.getService(
            this,
            0,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(content)
            .setSmallIcon(R.drawable.ic_manage)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.cancel), cancelPendingIntent)

        if (progress in 0..100) {
            builder.setProgress(100, progress, false)
        } else {
            builder.setProgress(0, 0, true)
        }

        return builder.build()
    }

    override fun onDestroy() {
        super.onDestroy()
        resetState()
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {}
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        ZLog.d("$TAG: FileTransferService destroyed and WakeLock released.")
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
