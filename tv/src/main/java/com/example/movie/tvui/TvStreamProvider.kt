package com.example.movie.tvui

import android.content.ContentProvider
import android.content.ContentValues
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileNotFoundException

class TvStreamProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String = mime(uri.path.orEmpty())

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val app = context ?: throw FileNotFoundException(uri.toString())
        val file = TvStreamStore.open(app, uri)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
        val app = context ?: throw FileNotFoundException(uri.toString())
        val file = TvStreamStore.open(app, uri)
        val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return AssetFileDescriptor(fd, 0, file.length())
    }
}

private fun mime(path: String): String {
    val name = path.substringBefore('?').lowercase()
    return when {
        name.endsWith(".m3u8") || name.endsWith(".m3u") -> "application/vnd.apple.mpegurl"
        name.endsWith(".mpd") -> "application/dash+xml"
        name.endsWith(".ts") -> "video/mp2t"
        name.endsWith(".mp4") || name.endsWith(".m4s") || name.endsWith(".cmfv") || name.endsWith(".cmfa") -> "video/mp4"
        name.endsWith(".aac") -> "audio/aac"
        name.endsWith(".vtt") -> "text/vtt"
        else -> "application/octet-stream"
    }
}
