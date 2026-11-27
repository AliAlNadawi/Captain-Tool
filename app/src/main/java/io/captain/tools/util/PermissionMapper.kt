package io.captain.tools.util

import io.captain.tools.R

/**
 * Maps technical Android permissions to human-readable labels and icons.
 */
object PermissionMapper {

    data class PermissionDetail(
        @JvmField val titleRes: Int,
        @JvmField val iconRes: Int,
        @JvmField val priority: Int = 0 // Higher means more sensitive
    )

    private val permissionMap = mapOf(
        "android.permission.INTERNET" to PermissionDetail(R.string.perm_internet, R.drawable.ic_open_link),
        "android.permission.ACCESS_FINE_LOCATION" to PermissionDetail(R.string.perm_location, R.drawable.ic_smart_search, 10),
        "android.permission.ACCESS_COARSE_LOCATION" to PermissionDetail(R.string.perm_location_coarse, R.drawable.ic_smart_search, 8),
        "android.permission.CAMERA" to PermissionDetail(R.string.perm_camera, R.drawable.ic_ocr_scan, 10),
        "android.permission.RECORD_AUDIO" to PermissionDetail(R.string.perm_microphone, R.drawable.ic_volume, 10),
        "android.permission.READ_CONTACTS" to PermissionDetail(R.string.perm_contacts, R.drawable.ic_info, 9),
        "android.permission.WRITE_CONTACTS" to PermissionDetail(R.string.perm_contacts_write, R.drawable.ic_edit, 9),
        "android.permission.READ_EXTERNAL_STORAGE" to PermissionDetail(R.string.perm_storage_read, R.drawable.ic_storage, 7),
        "android.permission.WRITE_EXTERNAL_STORAGE" to PermissionDetail(R.string.perm_storage_write, R.drawable.ic_save, 7),
        "android.permission.MANAGE_EXTERNAL_STORAGE" to PermissionDetail(R.string.perm_storage_manage, R.drawable.ic_manage, 10),
        "android.permission.READ_PHONE_STATE" to PermissionDetail(R.string.perm_phone_state, R.drawable.ic_smartphone, 6),
        "android.permission.SEND_SMS" to PermissionDetail(R.string.perm_sms_send, R.drawable.ic_send, 9),
        "android.permission.RECEIVE_SMS" to PermissionDetail(R.string.perm_sms_receive, R.drawable.ic_send, 9),
        "android.permission.POST_NOTIFICATIONS" to PermissionDetail(R.string.perm_notifications, R.drawable.ic_reels, 5),
        "android.permission.BLUETOOTH" to PermissionDetail(R.string.perm_bluetooth, R.drawable.ic_open_link, 4),
        "android.permission.BLUETOOTH_CONNECT" to PermissionDetail(R.string.perm_bluetooth_connect, R.drawable.ic_open_link, 6),
        "android.permission.BLUETOOTH_SCAN" to PermissionDetail(R.string.perm_bluetooth_scan, R.drawable.ic_search, 7),
        "android.permission.ACCESS_WIFI_STATE" to PermissionDetail(R.string.perm_wifi_state, R.drawable.ic_open_link, 3),
        "android.permission.CHANGE_WIFI_STATE" to PermissionDetail(R.string.perm_wifi_change, R.drawable.ic_settings, 5),
        "android.permission.WAKE_LOCK" to PermissionDetail(R.string.perm_wake_lock, R.drawable.ic_hourglass, 2),
        "android.permission.FOREGROUND_SERVICE" to PermissionDetail(R.string.perm_foreground_service, R.drawable.ic_play, 3),
        "android.permission.QUERY_ALL_PACKAGES" to PermissionDetail(R.string.perm_query_packages, R.drawable.ic_manage, 8),
        "android.permission.REQUEST_INSTALL_PACKAGES" to PermissionDetail(0, R.drawable.ic_apk, 9),
        "android.permission.REQUEST_DELETE_PACKAGES" to PermissionDetail(0, R.drawable.ic_delete, 8),
        "android.permission.READ_MEDIA_IMAGES" to PermissionDetail(0, R.drawable.ic_folder_images, 7),
        "android.permission.READ_MEDIA_VIDEO" to PermissionDetail(0, R.drawable.ic_folder_movies, 7),
        "android.permission.READ_MEDIA_AUDIO" to PermissionDetail(0, R.drawable.ic_folder_music, 7)
    )

    private val arabicNames = mapOf(
        "android.permission.INTERNET" to "الوصول الكامل للإنترنت",
        "android.permission.ACCESS_FINE_LOCATION" to "الموقع الدقيق",
        "android.permission.ACCESS_COARSE_LOCATION" to "الموقع التقريبي",
        "android.permission.CAMERA" to "الكاميرا (صور وفيديو)",
        "android.permission.RECORD_AUDIO" to "الميكروفون (تسجيل الصوت)",
        "android.permission.READ_CONTACTS" to "قراءة جهات الاتصال",
        "android.permission.WRITE_CONTACTS" to "تعديل جهات الاتصال",
        "android.permission.READ_EXTERNAL_STORAGE" to "قراءة الملفات (الصور والوسائط)",
        "android.permission.WRITE_EXTERNAL_STORAGE" to "تعديل وحذف الملفات",
        "android.permission.MANAGE_EXTERNAL_STORAGE" to "الوصول الكامل للملفات",
        "android.permission.READ_PHONE_STATE" to "حالة الهاتف وهويته",
        "android.permission.SEND_SMS" to "إرسال رسائل SMS",
        "android.permission.RECEIVE_SMS" to "استقبال رسائل SMS",
        "android.permission.POST_NOTIFICATIONS" to "إرسال الإشعارات",
        "android.permission.REQUEST_INSTALL_PACKAGES" to "تثبيت التطبيقات",
        "android.permission.REQUEST_DELETE_PACKAGES" to "حذف التطبيقات",
        "android.permission.QUERY_ALL_PACKAGES" to "رؤية كافة التطبيقات المثبتة",
        "android.permission.BLUETOOTH" to "اتصال بلوتوث",
        "android.permission.VIBRATE" to "التحكم في الاهتزاز",
        "android.permission.WAKE_LOCK" to "منع الهاتف من السكون"
    )

    fun getDetail(permission: String): PermissionDetail {
        return permissionMap[permission] ?: PermissionDetail(0, R.drawable.ic_lock, 0)
    }

    fun getFriendlyName(permission: String): String {
        return arabicNames[permission] ?: permission.substringAfterLast(".").replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }
    }
}
