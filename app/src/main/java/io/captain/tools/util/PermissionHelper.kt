package io.captain.tools.util

import android.app.AppOpsManager
import android.content.Context
import android.os.Build
import android.os.Process
import androidx.annotation.StringRes
import io.captain.tools.R

object PermissionHelper {

    /**
     * Shows a rationale dialog if permission is not granted.
     * @param context The context to show the dialog.
     * @param rationaleMsgRes The resource ID of the rationale message.
     * @param onAccept Callback to execute when user accepts the rationale.
     * @param onCancel Optional callback to execute when user cancels.
     */
    fun requestWithRationale(
        context: Context,
        @StringRes rationaleMsgRes: Int,
        onCancel: (() -> Unit)? = null,
        onAccept: () -> Unit
    ) {
        context.showModernAlertInternal(
            R.string.rationale_title,
            context.getString(rationaleMsgRes),
            R.string.ok,
            R.string.cancel,
            onPos = onAccept,
            onNeg = onCancel
        )
    }

    /**
     * Checks if the app has the PACKAGE_USAGE_STATS permission.
     */
    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /**
     * Checks if the app can install packages (Android 8+).
     */
    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }
}
