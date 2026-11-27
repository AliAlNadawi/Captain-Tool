package io.captain.tools.util

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import androidx.core.content.edit
import java.io.File
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * مدير إعدادات التطبيق المطور باستخدام Kotlin Delegates.
 */
class Config(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    // إعدادات المسارات
    var lastPathLeft by stringPref(KEY_LAST_PATH_LEFT, Environment.getExternalStorageDirectory().absolutePath)
    var lastPathRight by stringPref(KEY_LAST_PATH_RIGHT, Environment.getExternalStorageDirectory().absolutePath)
    var startPathLeft by nullableStringPref(KEY_START_PATH_LEFT)
    var startPathRight by nullableStringPref(KEY_START_PATH_RIGHT)

    companion object {
        private const val PREF_NAME = "z_settings"
        private const val KEY_LAST_PATH_LEFT = "last_path_left"
        private const val KEY_LAST_PATH_RIGHT = "last_path_right"

        const val KEY_START_PATH_LEFT = "start_path_left"
        const val KEY_START_PATH_RIGHT = "start_path_right"
        
        const val APP_FOLDER_NAME = "z"
        const val APP_FOLDER_DISPLAY = "\uD835\uDC19"
        const val DIR_KEYS = "z/keys"

        @JvmStatic
        fun getSafeRoot(): File {
            return Environment.getExternalStorageDirectory()
        }
    }

    // ─── ميكانيكية الـ Delegates لتبسيط الكود ──────────────────

    private fun stringPref(key: String, defaultValue: String) = object : ReadWriteProperty<Config, String> {
        override fun getValue(thisRef: Config, property: KProperty<*>): String =
            prefs.getString(key, defaultValue) ?: defaultValue

        override fun setValue(thisRef: Config, property: KProperty<*>, value: String) =
            prefs.edit { putString(key, value) }
    }

    private fun intPref(key: String, defaultValue: Int) = object : ReadWriteProperty<Config, Int> {
        override fun getValue(thisRef: Config, property: KProperty<*>): Int =
            prefs.getInt(key, defaultValue)

        override fun setValue(thisRef: Config, property: KProperty<*>, value: Int) =
            prefs.edit { putInt(key, value) }
    }

    private fun booleanPref(key: String, defaultValue: Boolean) = object : ReadWriteProperty<Config, Boolean> {
        override fun getValue(thisRef: Config, property: KProperty<*>): Boolean =
            prefs.getBoolean(key, defaultValue)

        override fun setValue(thisRef: Config, property: KProperty<*>, value: Boolean) =
            prefs.edit { putBoolean(key, value) }
    }

    private fun nullableStringPref(key: String) = object : ReadWriteProperty<Config, String?> {
        override fun getValue(thisRef: Config, property: KProperty<*>): String? =
            prefs.getString(key, null)

        override fun setValue(thisRef: Config, property: KProperty<*>, value: String?) =
            prefs.edit { putString(key, value) }
    }
}

