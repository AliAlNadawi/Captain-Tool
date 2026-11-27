package io.captain.tools.core.signature

import android.content.Context
import android.os.Build

import io.captain.tools.util.ZLog
import com.aefyr.pseudoapksigner.PseudoApkSigner
import com.android.apksig.ApkSigner
import java.io.*
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.*

/**
 * Standard APK Signing Utility (Kotlin Modernized).
 * Handles v1, v2, v3 schemes and legacy PseudoApkSigner for older Android versions.
 */
object SignUtil {

    @JvmStatic
    @Throws(Exception::class)
    fun signApk(keyStream: InputStream, password: String, inputApk: File, output: File, v1: Boolean = true, v2: Boolean = true, v3: Boolean = true) {
        val pw = password.toCharArray()

        val keystore = KeyStore.getInstance("BKS")
        keyStream.use { keystore.load(it, pw) }

        val alias = keystore.aliases().nextElement()
        val privateKeyEntry = keystore.getEntry(alias, KeyStore.PasswordProtection(pw)) as KeyStore.PrivateKeyEntry
        val cert = keystore.getCertificate(alias) as X509Certificate

        val signerConfig = ApkSigner.SignerConfig.Builder(
            "CERT",
            privateKeyEntry.privateKey,
            listOf(cert)
        ).build()

        ApkSigner.Builder(listOf(signerConfig))
            .setInputApk(inputApk)
            .setOutputApk(output)
            .setCreatedBy("Captain Tools Modern Signer")
            .setV1SigningEnabled(v1)
            .setV2SigningEnabled(v2)
            .setV3SigningEnabled(v3)
            .build()
            .sign()
    }

    @JvmStatic
    @JvmOverloads
    @Throws(Exception::class)
    fun signDebugKey(context: Context, inputApk: File, output: File, v1: Boolean = true, v2: Boolean = true, v3: Boolean = true) {
        val keyAsset = context.assets.open("debug23.keystore")
        signApk(keyAsset, "android", inputApk, output, v1, v2, v3)
    }

    @JvmStatic
    fun signPseudoApkSigner(temp: File, context: Context, outputApk: File, originalException: Exception) {
        if (Build.VERSION.SDK_INT < 30) {
            try {
                val fileNamePast = "testkey.past"
                val fileNamePrivateKey = "testkey.pk8"
                val signingEnvironment = File(context.filesDir, "signing")
                val pastFile = File(signingEnvironment, fileNamePast)
                val privateKeyFile = File(signingEnvironment, fileNamePrivateKey)

                if (!pastFile.exists() || !privateKeyFile.exists()) {
                    signingEnvironment.mkdir()
                    copyFileFromAssets(context, fileNamePast, pastFile)
                    copyFileFromAssets(context, fileNamePrivateKey, privateKeyFile)
                }

                FileInputStream(temp).use { isStream ->
                    FileOutputStream(outputApk).use { osStream ->
                        PseudoApkSigner.sign(isStream, osStream, pastFile, privateKeyFile)
                    }
                }
            } catch (e: Exception) {
                ZLog.e("PseudoApkSigner failed", e)
                temp.copyTo(outputApk)
                throw e
            }
        } else {
            temp.copyTo(outputApk)
            throw originalException
        }
    }

    private fun copyFileFromAssets(context: Context, assetName: String, dest: File) {
        context.assets.open(assetName).use { inputStream ->
            FileOutputStream(dest).use { outputStream ->
                inputStream.copyTo(outputStream)
            }
        }
    }
}
