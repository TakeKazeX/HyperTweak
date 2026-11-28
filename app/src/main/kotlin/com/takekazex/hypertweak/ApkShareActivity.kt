package com.takekazex.hypertweak

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.share.LauncherApkShare
import com.takekazex.hypertweak.util.share.apkShareFileName
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Share page for the launcher's "Share app" shortcut, reached through system_server's route.
 * A plain app shares its installed base APK in place. A split app is packed into one `.apks`
 * archive in the background first; the translucent page stays until the chooser opens.
 */
class ApkShareActivity : Activity() {
    private companion object {
        const val TAG = "ApkShare"
        val packer = Executors.newSingleThreadExecutor { Thread(it, "HyperTweak-ApkShare").apply { isDaemon = true } }
        val bundleLifetimeMs = TimeUnit.HOURS.toMillis(6)
    }

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var cancelled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A recreated page has already handed its request to the chooser or to the packer.
        if (savedInstanceState != null) { finish(); return }
        val target = intent?.getStringExtra(LauncherApkShare.EXTRA_PACKAGE_NAME)
        val app = target?.takeIf(LauncherApkShare::isPackageName)?.let {
            runCatching { packageManager.getApplicationInfo(it, 0) }.getOrNull()
        }
        if (app == null || app.sourceDir.isNullOrEmpty()) {
            DebugLog.w(TAG, "launcher share rejected: unknown package $target")
            fail()
            return
        }
        val label = app.loadLabel(packageManager).toString()
        val version = runCatching { packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull()
        val splits = app.splitSourceDirs.orEmpty()
        if (splits.isEmpty()) {
            share(app.packageName, label, ApkShareProvider.apkUri(app.packageName, apkShareFileName(label, app.packageName, version)),
                LauncherApkShare.APK_MIME)
            return
        }
        Toast.makeText(this, getString(R.string.launcher_share_app_packing, splits.size + 1), Toast.LENGTH_SHORT).show()
        val name = apkShareFileName(label, app.packageName, version, extension = "apks")
        packer.execute {
            val packed = runCatching { pack(app, name) }
                .onFailure { DebugLog.w(TAG, "packing ${app.packageName} failed", it) }.getOrNull()
            main.post {
                if (cancelled || isFinishing || isDestroyed) return@post
                if (packed == null) fail()
                else share(app.packageName, label, ApkShareProvider.bundleUri(packed.name), ApkShareProvider.BUNDLE_MIME)
            }
        }
    }

    private fun pack(app: ApplicationInfo, name: String): File {
        val dir = ApkShareProvider.bundleDir(this).apply { mkdirs() }
        val now = System.currentTimeMillis()
        // A receiver may still be reading a recent bundle; only stale ones are removed.
        dir.listFiles()?.forEach { if (it.name != name && now - it.lastModified() > bundleLifetimeMs) it.delete() }
        val output = File(dir, name)
        val staging = File(dir, ".$name.partial")
        val sources = listOf(File(app.sourceDir) to "base.apk") +
            app.splitSourceDirs.orEmpty().map { File(it).let { split -> split to split.name } }
        ZipOutputStream(staging.outputStream().buffered()).use { zip ->
            // APKs are already compressed; store-level deflate keeps one pass over each file.
            zip.setLevel(Deflater.NO_COMPRESSION)
            for ((file, entry) in sources) {
                if (cancelled) throw InterruptedException("cancelled")
                zip.putNextEntry(ZipEntry(entry))
                file.inputStream().use { it.copyTo(zip, 1 shl 16) }
                zip.closeEntry()
            }
        }
        if (!staging.renameTo(output)) { staging.delete(); error("cannot publish $name") }
        return output
    }

    private fun share(packageName: String, label: String, uri: Uri, type: String) {
        val send = Intent(Intent.ACTION_SEND)
            .setType(type)
            .putExtra(Intent.EXTRA_STREAM, uri)
            // Keeps Xiaomi's share sheet header showing the app being shared.
            .putExtra(LauncherApkShare.EXTRA_PACKAGE_NAME, packageName)
            .putExtra(LauncherApkShare.EXTRA_MISHARE_PACKAGE_NAME, packageName)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(label, uri)
        runCatching { startActivity(Intent.createChooser(send, label)) }
            .onFailure { DebugLog.w(TAG, "launcher share chooser failed for $packageName", it); fail(); return }
        DebugLog.i(TAG, "launcher share opened for $packageName")
        finish()
    }

    private fun fail() {
        Toast.makeText(this, R.string.launcher_share_app_failed, Toast.LENGTH_SHORT).show()
        finish()
    }

    override fun onDestroy() {
        cancelled = true
        super.onDestroy()
    }
}
