package com.askar.criccast

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * Serves the downloaded update APK to the system package installer.
 * Same idea as AndroidX FileProvider, implemented directly so the app needs
 * no extra dependency. Only files inside the app's updates/ folder are
 * served; the provider is not exported and access is granted per-intent
 * via FLAG_GRANT_READ_URI_PERMISSION.
 */
class UpdateFileProvider : ContentProvider() {

    companion object {
        const val AUTHORITY = "com.askar.criccast.updateprovider"
        const val APK_MIME = "application/vnd.android.package-archive"

        fun uriFor(file: File): Uri = Uri.Builder()
            .scheme("content")
            .authority(AUTHORITY)
            .appendPath(file.name)
            .build()
    }

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = context ?: throw FileNotFoundException("No context")
        val name = uri.lastPathSegment ?: throw FileNotFoundException("No file name")
        // Update APK (updates/) ya highlight clip (Movies/CRICCAST/).
        val dirs = listOf(
            UpdateChecker.updateDir(ctx),
            File(ctx.getExternalFilesDir(
                android.os.Environment.DIRECTORY_MOVIES), "CRICCAST")
        )
        val file = dirs.map { File(it, name) }.firstOrNull { f ->
            f.isFile && dirs.any {
                f.canonicalFile.parentFile == it.canonicalFile
            }
        } ?: throw FileNotFoundException("File nahi mili")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String =
        if (uri.lastPathSegment?.endsWith(".mp4", true) == true) "video/mp4"
        else APK_MIME

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri, values: ContentValues?, selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}
