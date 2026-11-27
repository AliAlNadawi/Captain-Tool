@file:JvmName("SafHelper")

package io.captain.tools.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File

const val DATA_PATH = "Android/data"
const val OBB_PATH = "Android/obb"

/**
 * التحقق مما إذا كان المسار يتبع مجلدات Android المحمية.
 */
@JvmName("isDataOrObb")
fun String.isDataOrObb(): Boolean {
    return endsWith("/Android/data") || endsWith("/Android/obb") ||
            contains("/Android/data/") || contains("/Android/obb/")
}

/**
 * الحصول على Uri المخصص لـ SAF بناءً على المسار.
 */
@JvmName("getFolderUri")
fun String.getSafFolderUri(): Uri? {
    return when {
        contains(DATA_PATH) -> Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AAndroid%2Fdata/document/primary%3AAndroid%2Fdata")
        contains(OBB_PATH) -> Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AAndroid%2Fobb/document/primary%3AAndroid%2Fobb")
        else -> null
    }
}

/**
 * التحقق من وجود تصريح للوصول لـ Uri معين.
 */
@JvmName("hasPermission")
fun Context.hasSafPermission(uri: Uri?): Boolean {
    if (uri == null) return false
    return contentResolver.persistedUriPermissions.any {
        it.uri == uri && it.isReadPermission
    }
}

/**
 * إنشاء Intent لطلب تصريح SAF.
 */
@JvmName("getRequestIntent")
fun Uri.getRequestSafIntent(): Intent {
    return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
        putExtra("android.provider.extra.INITIAL_URI", this@getRequestSafIntent)
        putExtra("android.content.extra.SHOW_ADVANCED", true)
        addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION
                    or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                    or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        )
    }
}

/**
 * الحصول على DocumentFile لملف معين باستخدام SAF.
 * نسخة مخصصة للكوتلن كـ Extension.
 */
fun File.getDocumentFileInternal(context: Context): DocumentFile? {
    val path = absolutePath
    val treeUri = path.getSafFolderUri() ?: return null
    if (!context.hasSafPermission(treeUri)) return null

    var df = DocumentFile.fromTreeUri(context, treeUri) ?: return null

    val rootPathSegment = if (path.contains(DATA_PATH)) DATA_PATH else OBB_PATH
    val relativePath = path.substringAfter(rootPathSegment).removePrefix("/")
    if (relativePath.isEmpty()) return df

    val parts = relativePath.split("/")
    for (part in parts) {
        if (part.isEmpty()) continue
        df = df.findFile(part) ?: return null
    }
    return df
}

/**
 * Java Compatibility: SafHelper.getDocumentFile(context, file)
 */
@JvmName("getDocumentFile")
fun getDocumentFile(context: Context, targetFile: File): DocumentFile? = targetFile.getDocumentFileInternal(context)

