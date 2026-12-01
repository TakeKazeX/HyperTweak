package com.takekazex.hypertweak.hook.nativebridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Process
import com.takekazex.hypertweak.hook.base.RetiringWorker
import com.takekazex.hypertweak.hook.runtime.settings.SettingsTransport
import com.takekazex.hypertweak.presentation.icon.AppIconColor
import com.takekazex.hypertweak.util.logging.DebugLog
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Samples each launcher app's icon colour in SystemUI and hands the launcher's native badge
 * rule a `fnv1a32(package) << 32 | argb` table on the settings carrier. The launcher process
 * has no Java hooks, so sampling cannot happen there. Badges already on screen pick up a new
 * table only when the host rebuilds them; the host offers no external badge-wide rebuild.
 */
internal class LauncherBadgeColors(private val context: Context) {
    private val worker = RetiringWorker("HyperTweakBadgeColors")
    private val queued = AtomicBoolean(false)
    @Volatile private var request: Request? = null
    @Volatile private var closed = false
    // Worker-confined: package -> launcher component, lastUpdateTime and sampled colour.
    private val cache = HashMap<String, Sampled>()
    private var sent: LongArray? = null

    private data class Request(val enabled: Boolean, val tint: Int?)
    private data class Sampled(val component: String, val updated: Long, val color: Int?)

    private val packages = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val name = intent.data?.schemeSpecificPart ?: return
            worker.execute { cache.remove(name) }
            request?.let(::schedule)
        }
    }
    private var packagesRegistered = false

    init {
        runCatching {
            context.registerReceiver(packages, IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            }, Context.RECEIVER_NOT_EXPORTED)
            packagesRegistered = true
        }.onFailure { DebugLog.w(TAG, "package observer unavailable", it) }
    }

    /** Called on every settings publication, so a restarted launcher receives the table again. */
    fun submit(snapshot: NativeRuleStateSnapshot, tint: Int?) {
        if (closed) return
        schedule(Request(snapshot.badgeColor, tint?.takeIf { snapshot.iconThemeMode >= 2 }))
    }

    private fun schedule(next: Request) {
        request = next
        if (!next.enabled || !queued.compareAndSet(false, true)) return
        if (!worker.execute { queued.set(false); request?.let(::publish) }) queued.set(false)
    }

    private fun publish(request: Request) {
        if (!request.enabled) return
        val table = runCatching { table(request.tint) }
            .onFailure { DebugLog.w(TAG, "badge colour sampling failed", it) }.getOrNull() ?: return
        runCatching {
            val intent = Intent("com.android.systemui.fsgesture").setPackage("com.miui.home")
                .putExtra("hypertweak_badge_schema", 1)
                .putExtra("hypertweak_badge_count", table.size)
                .putExtra("sender_uid", Process.myUid())
            table.forEachIndexed { index, entry -> intent.putExtra("hypertweak_badge_$index", entry) }
            SettingsTransport.send(context, intent)
        }.onFailure { DebugLog.w(TAG, "badge colour table broadcast failed", it); return }
        val changed = !table.contentEquals(sent)
        sent = table
        if (changed) DebugLog.i(TAG, "badge colour table sent entries=${table.size} tint=${request.tint != null}")
    }

    private fun table(tint: Int?): LongArray {
        val manager = context.packageManager
        // The launcher draws the launcher activity's icon. An app that switches icons through
        // activity aliases (Telegram forks, for example) declares a different one per alias.
        val launchable = manager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            PackageManager.ResolveInfoFlags.of(0)).mapNotNull { it.activityInfo }
            .distinctBy { it.packageName }
        val live = launchable.mapTo(HashSet()) { it.packageName }
        cache.keys.retainAll(live)
        val byHash = HashMap<Int, Long>()
        val collided = HashSet<Int>()
        for (activity in launchable) {
            val info = activity.applicationInfo
            val color = if (tint != null) tint else {
                val component = activity.name
                val updated = runCatching { manager.getPackageInfo(info.packageName, 0).lastUpdateTime }.getOrDefault(0L)
                val cached = cache[info.packageName]
                if (cached != null && cached.updated == updated && cached.component == component) cached.color else {
                    val icon = runCatching { activity.loadIcon(manager) }.getOrNull()
                    AppIconColor.application(manager, info, icon, TAG, activity.iconResource)
                        .also { cache[info.packageName] = Sampled(component, updated, it) }
                }
            } ?: continue
            val hash = fnv1a32(info.packageName)
            val entry = (hash.toLong() shl 32) or (AppIconColor.underWhiteText(color).toLong() and 0xffffffffL)
            // An ambiguous hash would colour the wrong app's badge: drop every party to it.
            if (byHash.put(hash, entry) != null) collided += hash
        }
        collided.forEach(byHash::remove)
        return byHash.values.sortedBy { it ushr 32 }.take(MAX_ENTRIES).toLongArray()
    }

    fun close() {
        closed = true
        request = null
        if (packagesRegistered) runCatching { context.unregisterReceiver(packages) }
            .onFailure { DebugLog.w(TAG, "package observer cleanup failed", it) }
        worker.close()
    }

    internal companion object {
        private const val TAG = "LauncherBadges"
        const val MAX_ENTRIES = 1024

        /** Matches the native payload's hash over the package name's bytes. */
        fun fnv1a32(text: String): Int {
            var hash = 0x811c9dc5.toInt()
            for (byte in text.toByteArray(Charsets.UTF_8)) {
                hash = hash xor (byte.toInt() and 0xff)
                hash *= 0x01000193
            }
            return hash
        }
    }
}
