package io.captain.tools.model

import android.net.Uri
import android.os.Environment
import android.os.Parcel
import android.os.Parcelable
import androidx.documentfile.provider.DocumentFile
import java.io.File

/**
 * ????? ???? ????? ?? ??????? ???? ???? ?? ???? ??????? ?????? (java.io.File)
 * ????? ??? ?????? ??? ??????? (Storage Access Framework - SAF).
 */
class FileModel : Parcelable {
    @JvmField var name: String = ""
    @JvmField var path: String = ""
    @JvmField var isDirectory: Boolean = false
    @JvmField var size: Long = -1 // -1 ???? ?? ??? ??????? ???
    @JvmField var realFile: File? = null
    @JvmField var docUri: Uri? = null
    @JvmField var isMetadataLoaded: Boolean = false
    @JvmField var isHighlighted: Boolean = false
    @JvmField var sortPriority: Int = 0 // ????? ?????? ???? ????
    @JvmField var dateModified: Long = 0
    @JvmField var duration: Long = 0
    
    // New fields from NFile research
    @JvmField var itemCount: Int = 0 // For folders: count of files inside
    @JvmField var isArchive: Boolean = false // Whether it's a ZIP, Tar, etc.

    // Cloud related fields
    @JvmField var isCloudFile: Boolean = false
    @JvmField var cloudAccountId: String? = null
    @JvmField var cloudFileId: String? = null // Unique ID from cloud provider (e.g. Google Drive ID)
    @JvmField var isCached: Boolean = false // New: Whether this is from cache/offline

    constructor(file: File?) {
        this.name = file?.name ?: ""
        this.path = file?.absolutePath ?: ""
        this.realFile = file
        file?.let {
            this.isDirectory = it.isDirectory
            this.dateModified = it.lastModified()
            if (!this.isDirectory) {
                this.size = it.length()
                this.isMetadataLoaded = true
            }
        }
    }

    constructor(file: File?, name: String, isDirectory: Boolean, size: Long) {
        this.realFile = file
        this.name = name
        this.path = file?.absolutePath ?: ""
        this.isDirectory = isDirectory
        this.size = size
        this.isMetadataLoaded = true
    }

    constructor(df: DocumentFile) {
        this.name = df.name ?: ""
        this.path = df.uri.toString()
        this.isDirectory = df.isDirectory
        this.size = df.length()
        this.docUri = df.uri
        this.isMetadataLoaded = true

        // ????? ???? ???? pseudo-File ?????? Android/data ? obb
        val uriStr = Uri.decode(df.uri.toString())
        when {
            uriStr.contains("primary:Android/data") -> {
                val sub = uriStr.substringAfter("primary:Android/data").removePrefix("/")
                this.realFile = File(Environment.getExternalStorageDirectory(), "Android/data/$sub")
            }
            uriStr.contains("primary:Android/obb") -> {
                val sub = uriStr.substringAfter("primary:Android/obb").removePrefix("/")
                this.realFile = File(Environment.getExternalStorageDirectory(), "Android/obb/$sub")
            }
        }
    }

    constructor(bundle: android.os.Bundle) {
        this.name = bundle.getString("name", "")
        this.path = bundle.getString("path", "")
        this.isDirectory = bundle.getBoolean("isDirectory", false)
        this.size = bundle.getLong("size", -1)
        this.realFile = File(this.path)
        this.isMetadataLoaded = true
    }

    protected constructor(parcel: Parcel) {
        name = parcel.readString() ?: ""
        path = parcel.readString() ?: ""
        isDirectory = parcel.readByte() != 0.toByte()
        size = parcel.readLong()
        realFile = parcel.readString()?.let { File(it) }
        docUri = parcel.readParcelable(Uri::class.java.classLoader)
        isMetadataLoaded = parcel.readByte() != 0.toByte()
        isHighlighted = parcel.readByte() != 0.toByte()
        sortPriority = parcel.readInt()
        dateModified = parcel.readLong()
        duration = parcel.readLong()
        isCloudFile = parcel.readByte() != 0.toByte()
        cloudAccountId = parcel.readString()
        cloudFileId = parcel.readString()
        isCached = parcel.readByte() != 0.toByte()
    }

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeString(name)
        parcel.writeString(path)
        parcel.writeByte(if (isDirectory) 1 else 0)
        parcel.writeLong(size)
        parcel.writeString(realFile?.absolutePath)
        parcel.writeParcelable(docUri, flags)
        parcel.writeByte(if (isMetadataLoaded) 1 else 0)
        parcel.writeByte(if (isHighlighted) 1 else 0)
        parcel.writeInt(sortPriority)
        parcel.writeLong(dateModified)
        parcel.writeLong(duration)
        parcel.writeByte(if (isCloudFile) 1 else 0)
        parcel.writeString(cloudAccountId)
        parcel.writeString(cloudFileId)
        parcel.writeByte(if (isCached) 1 else 0)
    }

    override fun describeContents(): Int = 0

    companion object CREATOR : Parcelable.Creator<FileModel> {
        override fun createFromParcel(parcel: Parcel): FileModel = FileModel(parcel)
        override fun newArray(size: Int): Array<FileModel?> = arrayOfNulls(size)
    }

    fun loadMetadata() {
        if (isMetadataLoaded || (realFile == null && docUri == null)) return
        realFile?.let { this.size = it.length() }
        this.isMetadataLoaded = true
    }
}

