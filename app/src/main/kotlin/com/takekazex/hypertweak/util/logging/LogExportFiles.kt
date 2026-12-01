package com.takekazex.hypertweak.util.logging

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Log exports under `files/logs`: a stamped copy plus `latest.txt`. Only the newest
 * [KEEP_EXPORTS] stamped copies are kept, the number the diagnostic collector reads.
 */
object LogExportFiles {
    const val KEEP_EXPORTS = 3
    private const val LATEST = "latest.txt"
    /** Written by `DebugSettingsService`; it bounds its own size. */
    private const val AUDIT = "debug-settings-audit.txt"

    fun dir(context: Context): File = File(context.filesDir, "logs")

    /** Writes [text] to [name] (default `hypertweak-logs-<stamp>.txt`) and `latest.txt`; returns the stamped file. */
    fun write(context: Context, text: String, name: String? = null): File {
        val dir = dir(context).apply { check(exists() || mkdirs()) { "cannot create $this" } }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val stamped = File(dir, name?.takeIf { it.isNotBlank() && !it.contains('/') } ?: "hypertweak-logs-$stamp.txt")
        stamped.writeText(text)
        File(dir, LATEST).writeText(text)
        prune(dir, stamped)
        return stamped
    }

    private fun prune(dir: File, current: File) {
        dir.listFiles { file -> file.isFile && file.name != LATEST && file.name != AUDIT && file != current }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(KEEP_EXPORTS - 1)
            ?.forEach { if (!it.delete()) DebugLog.w("LogExport", "cannot delete old export ${it.name}") }
    }
}
