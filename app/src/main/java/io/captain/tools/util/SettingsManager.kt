package io.captain.tools.util

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import java.util.Locale
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

class SettingsManager(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    var language: String by pref("app_language", "en")
    var theme: Int by intPref("app_theme", AppCompatDelegate.MODE_NIGHT_YES) // Force Dark

    var isUndoEnabled: Boolean
        get() = prefs.getBoolean("enable_undo", true)
        set(value) = prefs.edit().putBoolean("enable_undo", value).apply()

    var isAutoTrashCleanupEnabled: Boolean
        get() = prefs.getBoolean("auto_trash_cleanup", true)
        set(value) = prefs.edit().putBoolean("auto_trash_cleanup", value).apply()

    var isHideBottomBarEnabled: Boolean
        get() = prefs.getBoolean("hide_bottom_bar", false)
        set(value) = prefs.edit().putBoolean("hide_bottom_bar", value).apply()

    var isDataCollectionEnabled: Boolean
        get() = prefs.getBoolean("is_data_collection_enabled", true)
        set(value) = prefs.edit().putBoolean("is_data_collection_enabled", value).apply()

    var isSinglePaneMode: Boolean
        get() = prefs.getBoolean("is_single_pane_mode", false)
        set(value) = prefs.edit().putBoolean("is_single_pane_mode", value).apply()

    var folderIconSize: Int by intPref("folder_icon_size", 36)
    var folderTextSize: Int by intPref("folder_text_size", 12)
    var verticalPadding: Int by intPref("vertical_padding", 5)
    var folderColor: Int by intPref("folder_color", 0xFFE0E0E0.toInt())
    var folderOpacity: Int by intPref("folder_opacity", 255)
    
    var isSmartIconsEnabled: Boolean
        get() = prefs.getBoolean("smart_icons", true)
        set(value) = prefs.edit().putBoolean("smart_icons", value).apply()

    var isShowHiddenFilesEnabled: Boolean
        get() = prefs.getBoolean("show_hidden_files", false)
        set(value) = prefs.edit().putBoolean("show_hidden_files", value).apply()
        
    var isShowFolderContentsCountEnabled: Boolean
        get() = prefs.getBoolean("show_folder_contents_count", false)
        set(value) = prefs.edit().putBoolean("show_folder_contents_count", value).apply()
        
    var isShowFolderSizesEnabled: Boolean
        get() = prefs.getBoolean("show_folder_sizes", false)
        set(value) = prefs.edit().putBoolean("show_folder_sizes", value).apply()

    var isApkInstallVerificationEnabled: Boolean
        get() = prefs.getBoolean("apk_install_verification", true)
        set(value) = prefs.edit().putBoolean("apk_install_verification", value).apply()

    /**
     * Resets UI customizations to factory defaults.
     * Enforced when PRO membership expires.
     */
    fun resetCustomizationsToDefault() {
        folderIconSize = 36
        folderTextSize = 12
        verticalPadding = 5
        folderColor = 0xFFE0E0E0.toInt()
        folderOpacity = 255
    }

    fun applyAppTheme() {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
    }

    fun setAppLanguage(lang: String) {
        language = lang
        applyAppLocale()
    }

    fun applyConfig(context: Context): Context {
        val locale = Locale(language)
        Locale.setDefault(locale)
        val config = Configuration(context.resources.configuration)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocales(LocaleList(locale))
        } else {
            @Suppress("DEPRECATION")
            config.locale = locale
        }
        return context.createConfigurationContext(config)
    }

    fun applyAppLocale() {
        val locale = Locale(language)
        Locale.setDefault(locale)
    }

    private fun pref(key: String, defaultValue: String) = object : ReadWriteProperty<SettingsManager, String> {
        override fun getValue(thisRef: SettingsManager, property: KProperty<*>): String {
            return prefs.getString(key, defaultValue) ?: defaultValue
        }

        override fun setValue(thisRef: SettingsManager, property: KProperty<*>, value: String) {
            prefs.edit().putString(key, value).apply()
        }
    }

    private fun intPref(key: String, defaultValue: Int) = object : ReadWriteProperty<SettingsManager, Int> {
        override fun getValue(thisRef: SettingsManager, property: KProperty<*>): Int {
            return prefs.getInt(key, defaultValue)
        }

        override fun setValue(thisRef: SettingsManager, property: KProperty<*>, value: Int) {
            prefs.edit().putInt(key, value).apply()
        }
    }

    companion object {
        private const val PREF_NAME = "captain_settings"
    }
}
