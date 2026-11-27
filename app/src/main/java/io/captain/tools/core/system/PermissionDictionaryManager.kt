package io.captain.tools.core.system

import android.content.Context
import io.captain.tools.util.ZLog
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentHashMap

/**
 * PermissionDictionaryManager — المصدر الموحد (SSoT) لشرح وترجمة أذونات أندرويد.
 * يدعم أكثر من 250 إذن باللغة العربية والإنجليزية، مع تخزين مؤقت فائق السرعة في الذاكرة.
 */
object PermissionDictionaryManager {

    private val arabicCache = ConcurrentHashMap<String, String>()
    private val englishCache = ConcurrentHashMap<String, String>()
    @Volatile
    private var isLoadedArabic = false
    @Volatile
    private var isLoadedEnglish = false

    /**
     * تحميل القاموس العربي من ملف assets.
     */
    @Synchronized
    fun ensureLoaded(context: Context, lang: String = "ar") {
        if (lang == "ar" && isLoadedArabic) return
        if (lang == "en" && isLoadedEnglish) return

        val fileName = if (lang == "ar") "permissions/permissions_info_ar.txt" else "permissions/permissions_info_en.txt"
        val targetMap = if (lang == "ar") arabicCache else englishCache

        try {
            context.assets.open(fileName).use { inputStream ->
                BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
                    var currentPermission: String? = null
                    var line: String?

                    while (reader.readLine().also { line = it } != null) {
                        val trimmed = line!!.trim()
                        if (trimmed.isEmpty()) continue

                        if (currentPermission == null) {
                            currentPermission = trimmed
                        } else {
                            val desc = trimmed
                            targetMap[currentPermission] = desc
                            
                            // Map short name as well (e.g. "ACCESS_FINE_LOCATION")
                            val shortName = currentPermission.substringAfterLast(".")
                            targetMap[shortName] = desc
                            
                            currentPermission = null
                        }
                    }
                }
            }

            if (lang == "ar") isLoadedArabic = true else isLoadedEnglish = true
            ZLog.d("PermissionDictionaryManager: Loaded ${targetMap.size / 2} permissions ($lang)")
        } catch (e: Exception) {
            ZLog.e("PermissionDictionaryManager: Failed to load $fileName", e)
        }
    }

    /**
     * الحصول على وصف الإذن باللغة المحددة.
     * يقبل الاسم الكامل (android.permission.CAMERA) أو المختصر (CAMERA).
     */
    fun getDescription(context: Context, permission: String, lang: String = "ar"): String {
        ensureLoaded(context, lang)

        val targetMap = if (lang == "ar") arabicCache else englishCache
        val clean = permission.trim()
        val short = clean.substringAfterLast(".")

        return targetMap[clean] 
            ?: targetMap[short] 
            ?: targetMap["android.permission.$short"]
            ?: if (lang == "ar") "إذن وصول خاص بالتطبيق ($short)" else "Custom application permission ($short)"
    }

    /**
     * الحصول على الخريطة الكاملة للأذونات (للبحث والفلترة السريعة).
     */
    fun getAll(context: Context, lang: String = "ar"): Map<String, String> {
        ensureLoaded(context, lang)
        return if (lang == "ar") arabicCache else englishCache
    }
}
