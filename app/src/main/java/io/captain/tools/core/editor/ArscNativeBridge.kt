package io.captain.tools.core.editor

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import io.captain.tools.core.NativeEngine
import java.io.File

/**
 * Sovereign Bridge for Native ARSC Scanner.
 * Manages mmap lifecycle and native memory safely.
 */
class ArscNativeBridge private constructor(private val handle: Long) {

    companion object {
        fun open(path: String): ArscNativeBridge? {
            val h = NativeEngine.nativeArscOpen(path)
            return if (h != 0L) ArscNativeBridge(h) else null
        }

        fun openUri(context: Context, uri: Uri): ArscNativeBridge? {
            return try {
                val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                if (pfd != null) {
                    val h = NativeEngine.nativeArscOpenFd(pfd.fd)
                    // Note: nativeArscOpenFd should dup the fd if it wants to keep it,
                    // but since we mmap, we can close the pfd after mapping.
                    pfd.close()
                    if (h != 0L) ArscNativeBridge(h) else null
                } else null
            } catch (e: Exception) {
                null
            }
        }
    }

    fun getPackages(): List<Pair<Int, Int>> {
        val pkgs = NativeEngine.nativeArscGetPackages(handle) ?: return emptyList()
        return pkgs.map {
            val parts = it.split("|")
            parts[0].toInt() to parts[1].toInt()
        }
    }

    fun getTypes(pkgId: Int): List<Pair<Int, Int>> {
        val types = NativeEngine.nativeArscGetTypes(handle, pkgId) ?: return emptyList()
        return types.map {
            val parts = it.split("|")
            parts[0].toInt() to parts[1].toInt()
        }
    }

    fun getEntries(typeId: Int, start: Int, count: Int): List<String> {
        return NativeEngine.nativeArscGetEntries(handle, typeId, start, count)?.toList() ?: emptyList()
    }

    fun getValue(resId: Int): Pair<String, String>? {
        val raw = io.captain.tools.core.NativeEngine.nativeArscGetValue(handle, resId) ?: return null
        val parts = raw.split("|", limit = 2)
        return if (parts.size == 2) parts[0] to parts[1] else parts[0] to ""
    }

    fun release() {
        NativeEngine.nativeArscClose(handle)
    }
}
