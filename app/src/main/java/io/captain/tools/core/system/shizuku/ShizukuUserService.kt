package io.captain.tools.core.system.shizuku

import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.annotation.Keep
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import kotlin.system.exitProcess

/**
 * High-performance privileged daemon running inside Shizuku service with UID 2000 (Shell) or UID 0 (Root).
 * Provides direct filesystem access and system package management without UI lag.
 */
@Keep
class ShizukuUserService : IShizukuService.Stub() {

    override fun getUid(): Int = Process.myUid()

    override fun getPid(): Int = Process.myPid()

    override fun destroy() {
        exitProcess(0)
    }

    override fun listFiles(path: String?): List<ShizukuFileEntry> {
        if (path.isNullOrEmpty()) return emptyList()
        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory) return emptyList()

        val files = dir.listFiles() ?: return emptyList()
        val result = ArrayList<ShizukuFileEntry>(files.size)
        for (f in files) {
            result.add(
                ShizukuFileEntry(
                    name = f.name,
                    path = f.absolutePath,
                    isDirectory = f.isDirectory,
                    size = if (f.isDirectory) -1L else f.length(),
                    lastModified = f.lastModified(),
                    canRead = f.canRead(),
                    canWrite = f.canWrite()
                )
            )
        }
        return result
    }

    override fun createDirectory(path: String?): Boolean {
        if (path.isNullOrEmpty()) return false
        val dir = File(path)
        return if (dir.exists()) dir.isDirectory else dir.mkdirs()
    }

    override fun createFile(path: String?): Boolean {
        if (path.isNullOrEmpty()) return false
        val file = File(path)
        if (file.exists()) return file.isFile
        file.parentFile?.mkdirs()
        return try {
            file.createNewFile()
        } catch (e: Exception) {
            false
        }
    }

    override fun deletePath(path: String?): Boolean {
        if (path.isNullOrEmpty()) return false
        val file = File(path)
        return if (file.isDirectory) file.deleteRecursively() else file.delete()
    }

    override fun copyFile(source: String?, dest: String?): Boolean {
        if (source.isNullOrEmpty() || dest.isNullOrEmpty()) return false
        val srcFile = File(source)
        val dstFile = File(dest)
        if (!srcFile.exists()) return false

        dstFile.parentFile?.mkdirs()
        return try {
            FileInputStream(srcFile).channel.use { inChannel ->
                FileOutputStream(dstFile).channel.use { outChannel ->
                    inChannel.transferTo(0, inChannel.size(), outChannel)
                }
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    override fun moveFile(source: String?, dest: String?): Boolean {
        if (source.isNullOrEmpty() || dest.isNullOrEmpty()) return false
        val srcFile = File(source)
        val dstFile = File(dest)
        if (!srcFile.exists()) return false

        dstFile.parentFile?.mkdirs()
        if (srcFile.renameTo(dstFile)) return true

        val copied = copyFile(source, dest)
        if (copied) {
            srcFile.delete()
            return true
        }
        return false
    }

    override fun openRead(path: String?): ParcelFileDescriptor? {
        if (path.isNullOrEmpty()) return null
        val file = File(path)
        return try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (e: Exception) {
            null
        }
    }

    override fun openWrite(path: String?): ParcelFileDescriptor? {
        if (path.isNullOrEmpty()) return null
        val file = File(path)
        file.parentFile?.mkdirs()
        return try {
            ParcelFileDescriptor.open(
                file,
                ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE
            )
        } catch (e: Exception) {
            null
        }
    }

    override fun exists(path: String?): Boolean {
        if (path.isNullOrEmpty()) return false
        return File(path).exists()
    }

    override fun getFileSize(path: String?): Long {
        if (path.isNullOrEmpty()) return -1L
        return File(path).length()
    }

    override fun installPackage(apkPath: String?, installFlags: Int): Int {
        if (apkPath.isNullOrEmpty()) return -1
        val cmd = "pm install -r -d \"$apkPath\""
        val output = runShellCommand(cmd)
        return if (output.contains("Success", ignoreCase = true)) 0 else -1
    }

    override fun installSplitPackages(apkPaths: List<String>?, installFlags: Int): Int {
        if (apkPaths.isNullOrEmpty()) return -1
        // Create session via pm install-create
        val createCmd = "pm install-create -r -d"
        val createOutput = runShellCommand(createCmd)
        val sessionMatch = Regex("\\[(\\d+)\\]").find(createOutput)
        val sessionId = sessionMatch?.groupValues?.get(1) ?: return -1

        var success = true
        for ((idx, apk) in apkPaths.withIndex()) {
            val file = File(apk)
            val writeCmd = "pm install-write -S ${file.length()} $sessionId split_$idx \"$apk\""
            val writeOutput = runShellCommand(writeCmd)
            if (!writeOutput.contains("Success", ignoreCase = true)) {
                success = false
                break
            }
        }

        if (success) {
            val commitOutput = runShellCommand("pm install-commit $sessionId")
            return if (commitOutput.contains("Success", ignoreCase = true)) 0 else -2
        } else {
            runShellCommand("pm install-abandon $sessionId")
            return -3
        }
    }

    override fun uninstallPackage(packageName: String?, keepData: Boolean, userId: Int): Boolean {
        if (packageName.isNullOrEmpty()) return false
        val keepFlag = if (keepData) "-k " else ""
        val cmd = "pm uninstall $keepFlag--user $userId $packageName"
        val output = runShellCommand(cmd)
        return output.contains("Success", ignoreCase = true)
    }

    override fun setApplicationEnabled(packageName: String?, newState: Int, userId: Int): Boolean {
        if (packageName.isNullOrEmpty()) return false
        // newState: 2 = COMPONENT_ENABLED_STATE_DISABLED_USER, 1 = COMPONENT_ENABLED_STATE_ENABLED
        val cmd = if (newState == 2) {
            "pm disable-user --user $userId $packageName"
        } else {
            "pm enable --user $userId $packageName"
        }
        val output = runShellCommand(cmd)
        return output.contains("new state", ignoreCase = true) || output.contains("enabled", ignoreCase = true) || output.contains("disabled", ignoreCase = true)
    }

    override fun clearUserData(packageName: String?, userId: Int): Boolean {
        if (packageName.isNullOrEmpty()) return false
        val cmd = "pm clear --user $userId $packageName"
        val output = runShellCommand(cmd)
        return output.contains("Success", ignoreCase = true)
    }

    override fun clearCache(packageName: String?, userId: Int): Boolean {
        if (packageName.isNullOrEmpty()) return false
        val cacheDir = "/data/data/$packageName/cache"
        val codeCacheDir = "/data/data/$packageName/code_cache"
        deletePath(cacheDir)
        deletePath(codeCacheDir)
        return true
    }

    override fun setAppOpMode(packageName: String?, opCode: Int, mode: Int): Boolean {
        if (packageName.isNullOrEmpty()) return false
        val modeStr = when (mode) {
            0 -> "allow"
            1 -> "ignore"
            2 -> "deny"
            else -> "default"
        }
        val cmd = "cmd appops set $packageName $opCode $modeStr"
        val output = runShellCommand(cmd)
        return !output.contains("Error", ignoreCase = true)
    }

    override fun getAppOpMode(packageName: String?, opCode: Int): Int {
        if (packageName.isNullOrEmpty()) return -1
        val cmd = "cmd appops get $packageName $opCode"
        val output = runShellCommand(cmd)
        return when {
            output.contains("allow", ignoreCase = true) -> 0
            output.contains("ignore", ignoreCase = true) -> 1
            output.contains("deny", ignoreCase = true) -> 2
            else -> 3
        }
    }

    override fun grantRuntimePermission(packageName: String?, permission: String?, userId: Int): Boolean {
        if (packageName.isNullOrEmpty() || permission.isNullOrEmpty()) return false
        val cmd = "pm grant --user $userId $packageName $permission"
        val output = runShellCommand(cmd)
        return !output.contains("Exception", ignoreCase = true) && !output.contains("Error", ignoreCase = true)
    }

    override fun revokeRuntimePermission(packageName: String?, permission: String?, userId: Int): Boolean {
        if (packageName.isNullOrEmpty() || permission.isNullOrEmpty()) return false
        val cmd = "pm revoke --user $userId $packageName $permission"
        val output = runShellCommand(cmd)
        return !output.contains("Exception", ignoreCase = true) && !output.contains("Error", ignoreCase = true)
    }

    override fun runShellCommand(command: String?): String {
        if (command.isNullOrEmpty()) return ""
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val errReader = BufferedReader(InputStreamReader(process.errorStream))
            val sb = java.lang.StringBuilder()
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                sb.append(line).append("\n")
            }
            while (errReader.readLine().also { line = it } != null) {
                sb.append(line).append("\n")
            }
            process.waitFor()
            sb.toString().trim()
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }
}
