package com.takekazex.hypertweak

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.takekazex.hypertweak.util.share.LauncherApkShare
import java.io.File
import java.io.FileNotFoundException

/**
 * Read-only APK source for the launcher share page. Not exported: a receiver reads only the one
 * URI the chooser granted it.
 *
 * - `apk/<package>/<name>` streams the installed base APK in place, so large apps need no copy.
 * - `bundle/<name>` streams a `.apks` archive the share page packed for a split app.
 */
class ApkShareProvider : ContentProvider() {
    companion object {
        const val AUTHORITY = "com.takekazex.hypertweak.apkshare"
        private const val BUNDLE_DIR = "apk_share"
        const val BUNDLE_MIME = "application/octet-stream"

        fun bundleDir(context: Context) = File(context.cacheDir, BUNDLE_DIR)

        fun apkUri(packageName: String, name: String): Uri = Uri.Builder().scheme("content").authority(AUTHORITY)
            .appendPath("apk").appendPath(packageName).appendPath(name).build()

        fun bundleUri(name: String): Uri = Uri.Builder().scheme("content").authority(AUTHORITY)
            .appendPath("bundle").appendPath(name).build()
    }

    override fun onCreate() = true

    private fun resolve(uri: Uri): File {
        val context = context ?: throw FileNotFoundException(uri.toString())
        val segments = uri.pathSegments
        return when {
            segments.size == 3 && segments[0] == "apk" && LauncherApkShare.isPackageName(segments[1]) -> {
                val info = runCatching { context.packageManager.getApplicationInfo(segments[1], 0) }.getOrNull()
                info?.sourceDir?.let(::File)
            }
            segments.size == 2 && segments[0] == "bundle" -> {
                val dir = bundleDir(context)
                File(dir, segments[1]).takeIf { it.parentFile == dir && it.name == segments[1] }
            }
            else -> null
        }?.takeIf { it.isFile } ?: throw FileNotFoundException(uri.toString())
    }

    override fun getType(uri: Uri): String? = when (uri.pathSegments.firstOrNull()) {
        "apk" -> LauncherApkShare.APK_MIME
        "bundle" -> BUNDLE_MIME
        else -> null
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val file = resolve(uri)
        val columns = projection?.filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }
            ?.toTypedArray() ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns, 1).apply {
            addRow(columns.map { if (it == OpenableColumns.DISPLAY_NAME) uri.lastPathSegment else file.length() })
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("read-only")
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) =
        throw UnsupportedOperationException()
}
