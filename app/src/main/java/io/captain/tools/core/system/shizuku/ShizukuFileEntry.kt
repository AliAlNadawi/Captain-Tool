package io.captain.tools.core.system.shizuku

import android.os.Parcel
import android.os.Parcelable

data class ShizukuFileEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val canRead: Boolean,
    val canWrite: Boolean
) : Parcelable {
    constructor(parcel: Parcel) : this(
        parcel.readString() ?: "",
        parcel.readString() ?: "",
        parcel.readByte() != 0.toByte(),
        parcel.readLong(),
        parcel.readLong(),
        parcel.readByte() != 0.toByte(),
        parcel.readByte() != 0.toByte()
    )

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeString(name)
        parcel.writeString(path)
        parcel.writeByte(if (isDirectory) 1 else 0)
        parcel.writeLong(size)
        parcel.writeLong(lastModified)
        parcel.writeByte(if (canRead) 1 else 0)
        parcel.writeByte(if (canWrite) 1 else 0)
    }

    override fun describeContents(): Int = 0

    companion object CREATOR : Parcelable.Creator<ShizukuFileEntry> {
        override fun createFromParcel(parcel: Parcel): ShizukuFileEntry = ShizukuFileEntry(parcel)
        override fun newArray(size: Int): Array<ShizukuFileEntry?> = arrayOfNulls(size)
    }
}
