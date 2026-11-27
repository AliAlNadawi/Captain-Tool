package io.captain.tools.core.system.shizuku

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import io.captain.tools.BuildConfig
import io.captain.tools.core.security.IntegrityStateManager
import io.captain.tools.util.ZLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

/**
 * Single Source of Truth (SSoT) for all Shizuku privileged system interactions.
 * Automatically manages lifecycle, permission requests, and user service binding.
 */
object ShizukuManager {

    private const val TAG = "ShizukuManager"
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val REQUEST_CODE_PERMISSION = 7001

    enum class Status {
        NOT_INSTALLED,
        NOT_RUNNING,
        PERMISSION_DENIED,
        CONNECTING,
        READY
    }

    private val _status = MutableStateFlow(Status.NOT_RUNNING)
    val status: StateFlow<Status> = _status.asStateFlow()

    var service: IShizukuService? = null
        private set

    private var isInitialized = false

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(
                BuildConfig.APPLICATION_ID,
                ShizukuUserService::class.java.name
            )
        )
            .daemon(false)
            .processNameSuffix("privileged_service")
            .debuggable(BuildConfig.DEBUG)
            .version(1)
    }

    private val userServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            ZLog.d("$TAG: Shizuku UserService connected successfully")
            service = IShizukuService.Stub.asInterface(binder)
            _status.value = Status.READY
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            ZLog.d("$TAG: Shizuku UserService disconnected")
            service = null
            updateStatus()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        ZLog.d("$TAG: Shizuku binder received")
        updateStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        ZLog.d("$TAG: Shizuku binder dead")
        service = null
        _status.value = Status.NOT_RUNNING
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQUEST_CODE_PERMISSION) {
            val granted = grantResult == PackageManager.PERMISSION_GRANTED
            ZLog.d("$TAG: Permission request result: granted=$granted")
            updateStatus()
        }
    }

    fun init(context: Context) {
        if (isInitialized) return
        isInitialized = true

        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
            updateStatus(context)
        } catch (e: Exception) {
            ZLog.e("$TAG: Error initializing ShizukuManager", e)
        }
    }

    fun updateStatus(context: Context? = null) {


        if (context != null && !isShizukuInstalled(context)) {
            _status.value = Status.NOT_INSTALLED
            return
        }

        if (!Shizuku.pingBinder()) {
            _status.value = Status.NOT_RUNNING
            return
        }

        if (!hasPermission()) {
            _status.value = Status.PERMISSION_DENIED
            return
        }

        if (service != null && service?.asBinder()?.isBinderAlive == true) {
            _status.value = Status.READY
        } else {
            _status.value = Status.CONNECTING
            bindUserService()
        }
    }

    fun isShizukuInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun isAvailable(): Boolean {
        return status.value == Status.READY && service != null
    }

    fun hasPermission(): Boolean {
        return try {
            if (Shizuku.getVersion() < 11) {
                false
            } else {
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }
        } catch (e: Exception) {
            false
        }
    }

    fun requestPermission(activity: Activity) {
        try {
            if (Shizuku.getVersion() < 11) {
                ZLog.w("$TAG: Pre-V11 Shizuku is unsupported")
            } else if (!hasPermission()) {
                Shizuku.requestPermission(REQUEST_CODE_PERMISSION)
            }
        } catch (e: Exception) {
            ZLog.e("$TAG: Failed to request Shizuku permission", e)
        }
    }

    fun bindUserService() {
        try {
            ZLog.d("$TAG: Binding Shizuku UserService...")
            Shizuku.bindUserService(userServiceArgs, userServiceConnection)
        } catch (e: Exception) {
            ZLog.e("$TAG: Failed to bind Shizuku UserService", e)
            _status.value = Status.NOT_RUNNING
        }
    }

    fun unbindUserService() {
        try {
            Shizuku.unbindUserService(userServiceArgs, userServiceConnection, true)
            service = null
        } catch (e: Exception) {
            ZLog.e("$TAG: Failed to unbind Shizuku UserService", e)
        }
    }
}
