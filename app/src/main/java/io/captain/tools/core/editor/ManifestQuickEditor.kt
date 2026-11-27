package io.captain.tools.core.editor

import android.content.Context
import io.captain.tools.util.ZLog
import io.captain.tools.core.axml.AXMLPrinter
import io.captain.tools.core.dex.AdvancedDexEngine
import io.captain.tools.core.dex.DexDecompiler
import io.captain.tools.core.dex.DexParser
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.apk.axml.aXMLEncoder
import com.reandroid.arsc.chunk.TableBlock
import com.reandroid.arsc.io.BlockReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.regex.Pattern

object ManifestQuickEditor {

    data class QuickManifestData(
        val label: String?,
        val isLabelReference: Boolean,
        val labelResourceId: Int,
        val labelResourcePath: List<Int> = emptyList(),
        val versionName: String?,
        val versionCode: String?,
        val minSdkVersion: String?,
        val permissions: List<String>,
        val fullXml: String,
        val resolvedLabel: String? = null,
        val resourceKey: String? = null, // The internal name like 'app_name'
        val packageName: String? = null
    )

    fun decodeForQuickEdit(file: File, arscBridge: ArscNativeBridge? = null): QuickManifestData? {
        return try {
            val inputStream: InputStream = FileInputStream(file)
            val xml = AXMLPrinter().convertXml(inputStream).trim()
            inputStream.close()

            val rawLabel = extractAttribute(xml, "android:label")
            var isLabelRef = false
            var labelId = 0
            var resolvedLabel: String? = null
            var resourceKey: String? = null

            if (rawLabel != null && rawLabel.startsWith("@")) {
                try {
                    val hex = rawLabel.substring(1).removePrefix("0x")
                    labelId = hex.toLong(16).toInt()
                    isLabelRef = true
                    
                    if (arscBridge != null) {
                        val result = arscBridge.getValue(labelId)
                        resolvedLabel = result?.first
                        resourceKey = result?.second
                    }
                } catch (e: Exception) {
                    ZLog.w("QuickEdit: Label looks like ref but parse failed: $rawLabel")
                }
            }

            val versionName = extractAttribute(xml, "android:versionName")
            val versionCode = extractAttribute(xml, "android:versionCode")
            val minSdkVersion = extractAttribute(xml, "android:minSdkVersion")
            val packageName = extractPackageName(xml)
            val permissions = extractPermissions(xml)

            QuickManifestData(
                label = rawLabel,
                isLabelReference = isLabelRef,
                labelResourceId = labelId,
                labelResourcePath = emptyList(), 
                versionName = versionName,
                versionCode = versionCode,
                minSdkVersion = minSdkVersion,
                permissions = permissions,
                fullXml = xml,
                resolvedLabel = resolvedLabel,
                resourceKey = resourceKey,
                packageName = packageName
            )
        } catch (e: Exception) {
            ZLog.e("QuickEdit: Decode failed", e)
            null
        }
    }

    fun saveQuickEdit(
        context: Context,
        originalXml: String,
        newName: String,
        newVersionName: String,
        newVersionCode: String,
        newMinSdk: String?,
        newPackageName: String?,
        removedPermissions: Set<String>,
        isLabelRef: Boolean,
        labelResId: Int,
        labelResPath: List<Int> = emptyList(),
        arscData: ByteArray? = null,
        isRemoveAdsEnabled: Boolean = false
    ): SaveResult? {
        return try {
            var modifiedXml = originalXml
            var modifiedArsc: ByteArray? = null
            val oldPackageName = extractPackageName(originalXml) ?: ""

            // 1. Handle Package Name Change (Cloning Logic)
            if (newPackageName != null && newPackageName != oldPackageName) {
                modifiedXml = applyCloningLogic(modifiedXml, oldPackageName, newPackageName)
                
                // Update ARSC package name if arsc exists
                if (arscData != null) {
                    modifiedArsc = updateArscPackageName(arscData, newPackageName)
                }
            }

            // 2. Handle Label Change
            if (isLabelRef && arscData != null) {
                // If we already modified ARSC for package name, use that as base
                val arscToEdit = modifiedArsc ?: arscData
                
                // Try to update the last resource in the chain (The Leaf)
                val targetResId = if (labelResPath.isNotEmpty()) labelResPath.last() else labelResId
                modifiedArsc = updateArscResource(arscToEdit, targetResId, newName)
            } else {
                modifiedXml = updateAttribute(modifiedXml, "android:label", newName)
            }

            // 3. Update Versions & MinSDK
            modifiedXml = updateAttribute(modifiedXml, "android:versionName", newVersionName)
            modifiedXml = updateAttribute(modifiedXml, "android:versionCode", newVersionCode)
            if (newMinSdk != null) {
                modifiedXml = updateAttribute(modifiedXml, "android:minSdkVersion", newMinSdk)
            }

            // 4. Remove Permissions
            for (perm in removedPermissions) {
                val pattern = Pattern.compile("<uses-permission[^>]*android:name=\"$perm\"[^>]*/>\\s*", Pattern.CASE_INSENSITIVE)
                modifiedXml = pattern.matcher(modifiedXml).replaceAll("")
            }

            // 5. Clean Ads if requested (.ads.)
            if (isRemoveAdsEnabled) {
                modifiedXml = cleanAdsFromManifest(modifiedXml)
            }

            val encodedManifest = aXMLEncoder().encodeString(context, modifiedXml)
            
            SaveResult(encodedManifest, modifiedArsc)
        } catch (e: Exception) {
            ZLog.e("QuickEdit: Save failed", e)
            null
        }
    }

    private fun applyCloningLogic(xml: String, oldPkg: String, newPkg: String): String {
        var result = xml

        // A. Replace main package attribute
        result = result.replaceFirst("package=\"$oldPkg\"", "package=\"$newPkg\"")

        // B. Update custom permissions names (to avoid conflicts)
        val permPattern = Pattern.compile("(<permission[^>]*?android:name=\")(.*?)(\")")
        val permMatcher = permPattern.matcher(result)
        val permMap = mutableMapOf<String, String>()
        val sbPerm = StringBuilder()
        var lastEnd = 0
        while (permMatcher.find()) {
            val oldName = permMatcher.group(2) ?: ""
            val newName = if (oldName.startsWith(oldPkg)) {
                newPkg + oldName.substring(oldPkg.length)
            } else {
                "${newPkg}_$oldName"
            }
            permMap[oldName] = newName
            sbPerm.append(result.substring(lastEnd, permMatcher.start(2)))
            sbPerm.append(newName)
            lastEnd = permMatcher.end(2)
        }
        sbPerm.append(result.substring(lastEnd))
        result = sbPerm.toString()

        // C. Update uses-permission names
        val usesPermPattern = Pattern.compile("(<uses-permission[^>]*android:name=\")(.*?)(\")")
        val usesPermMatcher = usesPermPattern.matcher(result)
        val sbUses = StringBuilder()
        lastEnd = 0
        while (usesPermMatcher.find()) {
            val oldName = usesPermMatcher.group(2) ?: ""
            sbUses.append(result.substring(lastEnd, usesPermMatcher.start(2)))
            
            if (!oldName.startsWith("android.") && !oldName.startsWith("com.android.")) {
                val mapped = permMap[oldName]
                if (mapped != null) {
                    sbUses.append(mapped)
                } else if (oldName.startsWith(oldPkg)) {
                    sbUses.append(newPkg + oldName.substring(oldPkg.length))
                } else {
                    sbUses.append("${newPkg}_$oldName")
                }
            } else {
                sbUses.append(oldName)
            }
            lastEnd = usesPermMatcher.end(2)
        }
        sbUses.append(result.substring(lastEnd))
        result = sbUses.toString()

        // D. Update Provider Authorities
        val authPattern = Pattern.compile("(<provider[^>]*?android:authorities=\")(.*?)(\")")
        val authMatcher = authPattern.matcher(result)
        val sbAuth = StringBuilder()
        lastEnd = 0
        while (authMatcher.find()) {
            val oldAuths = authMatcher.group(2) ?: ""
            sbAuth.append(result.substring(lastEnd, authMatcher.start(2)))
            
            val newAuths = oldAuths.split(";").joinToString(";") { auth ->
                if (auth.startsWith(oldPkg)) {
                    newPkg + auth.substring(oldPkg.length)
                } else {
                    "${newPkg}_$auth"
                }
            }
            sbAuth.append(newAuths)
            lastEnd = authMatcher.end(2)
        }
        sbAuth.append(result.substring(lastEnd))
        result = sbAuth.toString()

        // E. Fix Relative Class Names (Prepend old package so DEX works)
        val classPattern = Pattern.compile("<(?:application|activity|service|receiver|activity-alias)[^>]*?android:name=\"(\\..*?)\"")
        val classMatcher = classPattern.matcher(result)
        val sbClass = StringBuilder()
        lastEnd = 0
        while (classMatcher.find()) {
            sbClass.append(result.substring(lastEnd, classMatcher.start(1)))
            sbClass.append(oldPkg) // Transform .Main to com.old.Main
            lastEnd = classMatcher.start(1)
        }
        sbClass.append(result.substring(lastEnd))
        result = sbClass.toString()

        // F. Fix Activity Alias targets
        val aliasPattern = Pattern.compile("<activity-alias[^>]*?android:targetActivity=\"(\\..*?)\"")
        val aliasMatcher = aliasPattern.matcher(result)
        val sbAlias = StringBuilder()
        lastEnd = 0
        while (aliasMatcher.find()) {
            sbAlias.append(result.substring(lastEnd, aliasMatcher.start(1)))
            sbAlias.append(oldPkg)
            lastEnd = aliasMatcher.start(1)
        }
        sbAlias.append(result.substring(lastEnd))
        result = sbAlias.toString()

        // G. Fix sharedUserId
        result = result.replace(
            Regex("""android:sharedUserId="(${Regex.escape(oldPkg)}[^"]*)""""),
            { mr -> """android:sharedUserId="${mr.groupValues[1].replace(oldPkg, newPkg)}"""" }
        )

        // H. Fix taskAffinity
        result = result.replace(
            Regex("""android:taskAffinity="(${Regex.escape(oldPkg)}[^"]*)""""),
            { mr -> """android:taskAffinity="${mr.groupValues[1].replace(oldPkg, newPkg)}"""" }
        )

        return result
    }

    fun cleanAdsFromManifest(xml: String): String {
        var result = xml

        // 1. Remove self-closing XML tags with android:name containing .ads.
        val selfClosingPattern = Pattern.compile(
            "<(meta-data|activity|activity-alias|service|receiver|provider|uses-library|property)[^>]*?android:name=\"[^\"]*?\\.ads\\.[^\"]*\"[^>]*?/>\\s*",
            Pattern.CASE_INSENSITIVE
        )
        result = selfClosingPattern.matcher(result).replaceAll("")

        // 2. Remove block XML tags with android:name containing .ads.
        val blockPattern = Pattern.compile(
            "<(activity|activity-alias|service|receiver|provider|meta-data|property)[^>]*?android:name=\"[^\"]*?\\.ads\\.[^\"]*\"[^>]*?>[\\s\\S]*?</\\1>\\s*",
            Pattern.CASE_INSENSITIVE
        )
        result = blockPattern.matcher(result).replaceAll("")

        // 3. Fallback for any tag containing android:name with .ads.
        val generalPattern = Pattern.compile(
            "<([a-zA-Z0-9_:-]+)[^>]*?android:name=\"[^\"]*?\\.ads\\.[^\"]*\"[^>]*?/>\\s*",
            Pattern.CASE_INSENSITIVE
        )
        result = generalPattern.matcher(result).replaceAll("")

        ZLog.i("🧹 [ManifestQuickEditor] Cleaned all .ads. components from manifest XML.")
        return result
    }

    private fun updateArscPackageName(arscData: ByteArray, newPkg: String): ByteArray? {
        return try {
            val table = TableBlock()
            table.readBytes(BlockReader(arscData))
            for (pkg in table) {
                // PROFESSIONAL FIX: Only rename the primary application package (0x7F)
                // Renaming library packages (like 0x7D, 0x01) will cause app crashes.
                if (pkg.id == 0x7F) {
                    pkg.name = newPkg
                }
            }
            // SOVEREIGN FIX: Use refresh() to preserve sparse ID structure
            table.refresh()
            val out = java.io.ByteArrayOutputStream()
            table.writeBytes(out)
            out.toByteArray()
        } catch (e: Exception) {
            ZLog.e("QuickEdit: ARSC package update failed", e)
            null
        }
    }

    private fun updateArscResource(arscData: ByteArray, resId: Int, newValue: String): ByteArray? {
        return try {
            val table = TableBlock()
            table.readBytes(BlockReader(arscData))
            val resEntry = table.getResource(resId)
            
            if (resEntry != null) {
                for (entry in resEntry) {
                    if (entry != null && !entry.isNull) {
                        entry.setValueAsString(newValue)
                    }
                }
                // SOVEREIGN FIX: Use refresh() to preserve sparse ID structure
                table.refresh()
                val out = java.io.ByteArrayOutputStream()
                table.writeBytes(out)
                out.toByteArray()
            } else null
        } catch (e: Exception) {
            ZLog.e("QuickEdit: ARSC update failed", e)
            null
        }
    }

    class SaveResult(val manifestBytes: ByteArray, val arscBytes: ByteArray?)

    private fun extractAttribute(xml: String, attrName: String): String? {
        val pattern = Pattern.compile("$attrName=\"([^\"]*)\"")
        val matcher = pattern.matcher(xml)
        return if (matcher.find()) matcher.group(1) else null
    }

    private fun extractPackageName(xml: String): String? {
        val pattern = Pattern.compile("package=\"([^\"]*)\"")
        val matcher = pattern.matcher(xml)
        return if (matcher.find()) matcher.group(1) else null
    }

    private fun updateAttribute(xml: String, attrName: String, newValue: String): String {
        val pattern = Pattern.compile("$attrName=\"([^\"]*)\"")
        val matcher = pattern.matcher(xml)
        return if (matcher.find()) {
            matcher.replaceFirst("$attrName=\"$newValue\"")
        } else {
            // Special handling forSdkVersion if missing
            if (attrName == "android:minSdkVersion" && !xml.contains("<uses-sdk")) {
                if (xml.contains("<application")) {
                    xml.replace("<application", "<uses-sdk android:minSdkVersion=\"$newValue\" />\n    <application")
                } else xml
            } else if (attrName == "android:minSdkVersion" && xml.contains("<uses-sdk")) {
                xml.replace("<uses-sdk", "<uses-sdk android:minSdkVersion=\"$newValue\"")
            } else xml
        }
    }

    private fun extractPermissions(xml: String): List<String> {
        val permissions = mutableListOf<String>()
        val pattern = Pattern.compile("<uses-permission[^>]*android:name=\"([^\"]*)\"")
        val matcher = pattern.matcher(xml)
        while (matcher.find()) {
            matcher.group(1)?.let { permissions.add(it) }
        }
        return permissions
    }
}
