package io.captain.tools.core.signature

import android.content.Context
import android.os.Environment
import com.android.apksig.ApkSigner
import io.captain.tools.core.archive.ZipAligner
import io.captain.tools.model.KeyConfig
import io.captain.tools.util.Config
import io.captain.tools.util.SecureStorage
import io.captain.tools.util.ZLog
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.*
import java.security.cert.X509Certificate
import java.util.*

/**
 * Professional Signing Engine for Android (Kotlin Modernized).
 * Optimized, clean, and strictly follows BouncyCastle best practices.
 */
object SignerService {

    private const val KEY_METADATA_PREFIX = "key_meta_"
    private const val PKG_KEY_PREFIX = "pkg_key_"
    private const val PKG_SCHEME_PREFIX = "pkg_scheme_"

    init {
        // Register provider early for BKS/PKCS12 support
        if (Security.getProvider("BC") == null) {
            Security.addProvider(BouncyCastleProvider())
        }
    }

    // --- Key & Package Management ---

    @JvmStatic
    fun getAvailableKeys(context: Context): List<File> {
        val keys = mutableListOf<File>()
        val keysDir = File(Environment.getExternalStorageDirectory(), Config.DIR_KEYS)
        if (!keysDir.exists()) keysDir.mkdirs()

        keysDir.listFiles()?.forEach { f ->
            val name = f.name.lowercase(Locale.ROOT)
            if (name.endsWith(".jks") || name.endsWith(".bks") || name.endsWith(".p12") ||
                name.endsWith(".pkcs12") || name.endsWith(".keystore")
            ) {
                keys.add(f)
            }
        }
        return keys
    }

    @JvmStatic
    fun saveKeyMetadata(context: Context, keyPath: String, config: KeyConfig) {
        SecureStorage(context).putString(
            KEY_METADATA_PREFIX + keyPath,
            "${config.password}|${config.alias}|${config.aliasPassword}"
        )
    }

    @JvmStatic
    fun getKeyMetadata(context: Context, keyPath: String): KeyConfig? {
        val raw = SecureStorage(context).getString(KEY_METADATA_PREFIX + keyPath, null) ?: return null
        return try {
            val p = raw.split("|")
            KeyConfig().apply {
                path = keyPath
                password = p[0]
                alias = p[1]
                aliasPassword = p[2]
            }
        } catch (e: Exception) {
            null
        }
    }

    @JvmStatic
    fun savePackageOptions(context: Context, pkgName: String, keyPath: String, scheme: String) {
        val secure = SecureStorage(context)
        secure.putString(PKG_KEY_PREFIX + pkgName, keyPath)
        secure.putString(PKG_SCHEME_PREFIX + pkgName, scheme)
    }

    @JvmStatic
    fun getPackageKey(context: Context, pkgName: String): String? {
        return SecureStorage(context).getString(PKG_KEY_PREFIX + pkgName, null)
    }

    @JvmStatic
    fun getPackageScheme(context: Context, pkgName: String): String {
        return SecureStorage(context).getString(PKG_SCHEME_PREFIX + pkgName, "V2") ?: "V2"
    }

    // --- Professional Signing Core ---

    fun interface SignProgressCallback {
        fun onProgress(current: Long, total: Long, stage: String)
    }

    @JvmStatic
    @JvmOverloads
    @Throws(Exception::class)
    fun signApk(input: File, output: File, config: KeyConfig, context: Context, callback: SignProgressCallback? = null) {
        if (!input.exists()) throw Exception("Input APK missing")

        output.parentFile?.let { if (!it.exists()) it.mkdirs() }

        // [ELITE FIX] Step 1: Automated ZipAlign (16KB)
        val alignedTmp = File(context.cacheDir, "pre_sign_aligned_${System.currentTimeMillis()}.apk")
        try {
            ZLog.d("[ALIGN] Starting industrial pre-sign alignment (16KB)...")
            ZipAligner.align(input, alignedTmp) { current, total, name ->
                callback?.onProgress(current.toLong(), total.toLong(), "Aligning: $name")
            }

            if (!alignedTmp.exists() || alignedTmp.length() == 0L) {
                throw Exception("Industrial alignment failed. APK might be malformed.")
            }

            callback?.onProgress(100, 100, "Signing APK...")

            val currentInput = alignedTmp
            val pass = (if (config.isDefault) "password" else (config.password ?: "password")).toCharArray()
            val alias = if (config.isDefault) "testkey" else (config.alias ?: "CERT")
            val aliasPass = (if (config.isDefault) "password" else (config.aliasPassword ?: "password")).toCharArray()

            try {
                val ks = if (config.isDefault) {
                    val keysDir = File(Environment.getExternalStorageDirectory(), Config.DIR_KEYS)
                    val defaultKeyFile = File(keysDir, "default.bks")
                    if (!defaultKeyFile.exists()) {
                        val generated = generateKeyStore("BKS", "password", "testkey", "password", null)
                        saveKeyStore(generated, defaultKeyFile, "password")
                        generated
                    } else {
                        KeyStore.getInstance("BKS", BouncyCastleProvider()).apply {
                            FileInputStream(defaultKeyFile).use { load(it, "password".toCharArray()) }
                        }
                    }
                } else {
                    val keyFile = config.keyFile ?: throw Exception("Keystore file not specified")
                    loadKeyStoreRobust(keyFile, pass)
                }

                val privateKey = ks.getKey(alias, aliasPass) as? PrivateKey
                val cert = ks.getCertificate(alias) as? X509Certificate

                if (privateKey == null || cert == null) throw Exception("Key or Certificate not found for alias: $alias")

                val signerName = if (!config.v1Name.isNullOrEmpty()) config.v1Name else "CERT"
                val sc = ApkSigner.SignerConfig.Builder(signerName, privateKey, listOf(cert)).build()
                
                val startTime = System.currentTimeMillis()
                ZLog.d("[SIGN_START] Signing APK: ${input.name} (${input.length() / 1024 / 1024}MB)")

                val signTask = {
                    ApkSigner.Builder(listOf(sc))
                        .setInputApk(currentInput)
                        .setOutputApk(output)
                        .setV1SigningEnabled(config.v1Enabled)
                        .setV2SigningEnabled(config.v2Enabled)
                        .setV3SigningEnabled(config.v3Enabled)
                }

                try {
                    signTask().build().sign()
                } catch (e: Exception) {
                    val msg = e.message
                    if (msg?.contains("minimum supported") == true) {
                        ZLog.w("Manifest parsing failed, retrying with explicit MinSDK 21")
                        signTask().setMinSdkVersion(21).build().sign()
                    } else if (msg?.contains("Malformed ZIP entry") == true) {
                        ZLog.e("Malformed ZIP entry detected during signing: $msg")
                        throw Exception("Signing failed: The APK has a malformed ZIP structure ($msg).", e)
                    } else {
                        throw e
                    }
                }

                ZLog.d("[SIGN_FINISH] Completed in ${System.currentTimeMillis() - startTime}ms")
            } finally {
                pass.fill('0')
                aliasPass.fill('0')
            }
        } finally {
            if (alignedTmp.exists()) alignedTmp.delete()
        }
    }

    private fun loadKeyStoreRobust(file: File, password: CharArray): KeyStore {
        val types = arrayOf("PKCS12", "BKS", "JKS")
        val bc = BouncyCastleProvider()

        for (type in types) {
            try {
                val ks = if (type == "JKS") KeyStore.getInstance(type) else KeyStore.getInstance(type, bc)
                FileInputStream(file).use { fis ->
                    ks.load(fis, password)
                    return ks
                }
            } catch (ignored: Exception) {
            }
        }
        throw Exception("Keystore format not supported or invalid password")
    }

    @JvmStatic
    @Throws(Exception::class)
    fun generateKeyStore(format: String, password: String, alias: String, aliasPass: String, info: CertInfo?): KeyStore {
        val bc = BouncyCastleProvider()
        val ks = try {
            if (format.equals("JKS", true)) KeyStore.getInstance("JKS") else KeyStore.getInstance(format, bc)
        } catch (e: Exception) {
            KeyStore.getInstance("BKS", bc)
        }

        ks.load(null, password.toCharArray())

        val kpg = KeyPairGenerator.getInstance("RSA", bc)
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()

        val cert = generateCertificate(kp, info)
        ks.setKeyEntry(alias, kp.private, aliasPass.toCharArray(), arrayOf(cert))
        return ks
    }

    @JvmStatic
    @Throws(Exception::class)
    fun saveKeyStore(ks: KeyStore, file: File, password: String) {
        FileOutputStream(file).use { ks.store(it, password.toCharArray()) }
    }

    private fun generateCertificate(kp: KeyPair, info: CertInfo?): X509Certificate {
        val bc = BouncyCastleProvider()
        val now = System.currentTimeMillis()
        val dn = X500Name(
            "CN=${info?.commonName ?: "Captain"}, OU=${info?.orgUnit ?: "Z"}, O=${info?.org ?: "Z"}, C=${info?.country ?: "EG"}"
        )

        val cal = Calendar.getInstance().apply { add(Calendar.YEAR, 25) }

        val signer = JcaContentSignerBuilder("SHA512WithRSA").setProvider(bc).build(kp.private)
        val builder = JcaX509v3CertificateBuilder(
            dn, BigInteger.valueOf(now), Date(now), cal.time, dn, kp.public
        )

        return JcaX509CertificateConverter().setProvider(bc).getCertificate(builder.build(signer))
    }

    class CertInfo(
        @JvmField var commonName: String = "Captain",
        @JvmField var orgUnit: String = "Z",
        @JvmField var org: String = "Z",
        @JvmField var country: String = "EG"
    )
}
