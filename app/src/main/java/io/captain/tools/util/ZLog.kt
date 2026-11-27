package io.captain.tools.util

import android.util.Log

/**
 * Unified Logging System for Captain Tools (Kotlin Modernized).
 * Automatically toggles verbosity and provides convenient Kotlin syntax.
 */
object ZLog {
    private const val TAG = "TheCaptain"

    private fun isDebug(): Boolean {
        return true // Force logging for development and performance analysis
    }

    @JvmStatic
    fun d(msg: String) {
        if (isDebug()) Log.d(TAG, "[DEBUG] $msg")
    }

    @JvmStatic
    fun i(msg: String) {
        if (isDebug()) Log.i(TAG, "[INFO] $msg")
    }

    @JvmStatic
    fun w(msg: String) {
        Log.w(TAG, "[WARN] $msg")
    }

    @JvmStatic
    fun e(msg: String) {
        Log.e(TAG, "[ERROR] $msg")
    }

    @JvmStatic
    fun e(msg: String, t: Throwable?) {
        Log.e(TAG, "[ERROR] $msg", t)
    }

    @JvmStatic
    fun getStackTraceString(t: Throwable?): String {
        return Log.getStackTraceString(t)
    }

    /**
     * SENSITIVE LOG: For debugging only. Never use for production data.
     */
    @JvmStatic
    fun sensitive(msg: String) {
        if (isDebug()) {
            Log.v(TAG, "[SENSITIVE] $msg")
        }
    }
}
