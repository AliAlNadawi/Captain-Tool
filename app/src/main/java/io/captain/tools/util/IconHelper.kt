package io.captain.tools.util

import androidx.annotation.DrawableRes
import io.captain.tools.R
import io.captain.tools.model.FileModel

object IconHelper {

    @DrawableRes
    @JvmStatic
    fun getVaultItemIcon(item: io.captain.tools.core.security.VaultManager.VaultItem): Int {
        if (item.isFolder) return R.drawable.ic_folder
        return getFileIconByName(item.originalName)
    }

    @DrawableRes
    @JvmStatic
    fun getFileIconByName(fileName: String): Int {
        val name = fileName.lowercase()
        return when {
            // ── Manifest & APK tools ───────────────────────────────────────
            name == "androidmanifest.xml"                          -> R.drawable.ic_manifest
            name.endsWith(".apk")                                  -> R.drawable.ic_apk
            name.endsWith(".dex")                                  -> R.drawable.ic_dex_modern
            name.endsWith(".arsc")                                 -> R.drawable.ic_arsc_modern
            name.endsWith(".zapk")                                 -> R.drawable.ic_zapk

            // ── Reverse-Engineering source files ──────────────────────────
            name.endsWith(".smali")                                -> R.drawable.ic_smali
            name.endsWith(".java")                                 -> R.drawable.ic_java
            name.endsWith(".kt") || name.endsWith(".kts")         -> R.drawable.ic_kotlin
            name.endsWith(".lua")                                  -> R.drawable.ic_lua
            name.endsWith(".py")                                   -> R.drawable.ic_python
            name.endsWith(".php")                                  -> R.drawable.ic_php
            name.endsWith(".js")                                   -> R.drawable.ic_doc_js
            name.endsWith(".html") || name.endsWith(".htm")       -> R.drawable.ic_html
            name.endsWith(".c") || name.endsWith(".h")            -> R.drawable.ic_doc_code
            name.endsWith(".cpp") || name.endsWith(".cc")
                || name.endsWith(".cxx") || name.endsWith(".hpp") -> R.drawable.ic_doc_code
            name.endsWith(".rs")                                   -> R.drawable.ic_doc_code
            name.endsWith(".sh") || name.endsWith(".bash")        -> R.drawable.ic_doc_code

            // ── Native / binary libraries ─────────────────────────────────
            name.endsWith(".so")                                   -> R.drawable.ic_doc_code

            // ── Markup / config ───────────────────────────────────────────
            name.endsWith(".xml")                                  -> R.drawable.ic_xml
            name.endsWith(".json")                                 -> R.drawable.ic_doc_json
            name.endsWith(".properties") || name.endsWith(".bin")
                || name.endsWith(".proto")                        -> R.drawable.ic_doc_config

            // ── Documents ─────────────────────────────────────────────────
            name.endsWith(".pdf")                                  -> R.drawable.ic_file_pdf
            name.endsWith(".txt") || name.endsWith(".md")         -> R.drawable.ic_text_file
            name.endsWith(".iso")                                  -> R.drawable.ic_iso

            // ── Audio (all formats found in APKs) ─────────────────────────
            name.endsWith(".mp3") || name.endsWith(".wav")
                || name.endsWith(".ogg") || name.endsWith(".m4a")
                || name.endsWith(".aac") || name.endsWith(".flac")
                || name.endsWith(".opus")                         -> R.drawable.ic_audio_file

            // ── Archives ──────────────────────────────────────────────────
            isArchive(name)                                        -> R.drawable.ic_zip

            // ── Media ─────────────────────────────────────────────────────
            isImage(name)                                          -> R.drawable.ic_file
            isVideo(name)                                          -> R.drawable.ic_play

            else                                                   -> R.drawable.ic_file
        }
    }

    @DrawableRes
    @JvmStatic
    fun getFileIconRes(file: FileModel): Int {
        if (file.isDirectory) return R.drawable.ic_folder
        return getFileIconByName(file.name)
    }

    private fun isArchive(name: String): Boolean {
        return name.endsWith(".zip") || name.endsWith(".7z") || name.endsWith(".rar") || 
               name.endsWith(".tar") || name.endsWith(".gz") || name.endsWith(".xz") || 
               name.endsWith(".bz2") || name.endsWith(".lz4") || name.contains(".tar.")
    }

    private fun isImage(name: String): Boolean {
        return name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") || name.endsWith(".webp")
    }

    private fun isVideo(name: String): Boolean {
        return name.endsWith(".mp4") || name.endsWith(".mkv") || name.endsWith(".webm")
    }

    @JvmStatic
    fun loadIcon(packageName: String, imageView: android.widget.ImageView) {
        try {
            val pm = imageView.context.packageManager
            val icon = pm.getApplicationIcon(packageName)
            imageView.setImageDrawable(icon)
        } catch (e: Exception) {
            imageView.setImageResource(io.captain.tools.R.drawable.ic_apk)
        }
    }
}

