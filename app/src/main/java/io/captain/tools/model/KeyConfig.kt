package io.captain.tools.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import java.io.File

/**
 * كلاس بيانات موحد يمثل إعدادات المفتاح وخيارات التوقيع.
 * يحل محل KeyMetadata و SignerService.KeyConfig.
 */
@Parcelize
class KeyConfig(
    @JvmField var isDefault: Boolean = true,
    @JvmField var path: String? = null, // Key path for metadata lookup
    @JvmField var keyFile: File? = null,
    @JvmField var format: String = "JKS", // JKS, BKS, PKCS12
    @JvmField var password: String? = null,
    @JvmField var alias: String? = null,
    @JvmField var aliasPassword: String? = null,

    // خيارات التوقيع (Signing Options)
    @JvmField var v1Name: String? = null, // اسم ملف التوقيع (مثل CERT)
    @JvmField var v1Enabled: Boolean = true,
    @JvmField var v2Enabled: Boolean = true,
    @JvmField var v3Enabled: Boolean = true
) : Parcelable {
    companion object {
        /**
         * إنشاء إعدادات افتراضية بسرعة.
         */
        @JvmStatic
        fun createDefault(): KeyConfig {
            return KeyConfig()
        }

        /**
         * إنشاء إعدادات لمفتاح خارجي (Custom Key).
         */
        @JvmStatic
        fun createCustom(
            keyFile: File,
            format: String,
            password: String,
            alias: String,
            aliasPassword: String
        ): KeyConfig {
            return KeyConfig().apply {
                this.isDefault = false
                this.keyFile = keyFile
                this.format = format
                this.password = password
                this.alias = alias
                this.aliasPassword = aliasPassword
            }
        }
    }
}
