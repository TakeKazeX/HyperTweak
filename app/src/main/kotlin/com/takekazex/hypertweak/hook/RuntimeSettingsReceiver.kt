package com.takekazex.hypertweak.hook

import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsProtocol
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsStore
import com.takekazex.hypertweak.hook.runtime.settings.SettingsTransport
import com.takekazex.hypertweak.hook.base.ModuleBroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import com.takekazex.hypertweak.util.logging.DebugLog

/** Process-owned settings transport, independent of native-rule publication and feature hooks. */
internal class RuntimeSettingsReceiver(
    private val process: String,
    /** Groups, keys and, when the module asked for a receipt, what to call with the failed groups. */
    private val changed: (Set<String>, Set<String>, ((Set<String>) -> Unit)?) -> Unit,
    private val upstreamPackageChanged: ((Context) -> Unit)? = null,
    /** True when this process already holds the committed baseline; no request is then needed. */
    private val baselineCurrent: () -> Boolean = { false },
) {
    private val main = Handler(Looper.getMainLooper())
    private var context: Context? = null
    @Volatile private var retired = false
    private var packageReceiverRegistered = false
    // Main thread only. Retries exist for a lost first request; once the module has answered,
    // they would only wake (or be denied against) a cached module process again.
    private var answered = false
    private val packageReceiver = object : ModuleBroadcastReceiver() {
        override fun receive(context: Context, intent: Intent) {
            if (retired || intent.data?.schemeSpecificPart !=
                com.takekazex.hypertweak.util.platform.UpstreamBackGesture.PACKAGE) return
            // Replacement sends REMOVED before ADDED; never briefly reclaim during an upgrade.
            if (intent.action == Intent.ACTION_PACKAGE_REMOVED &&
                intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            refreshUpstream(context)
        }
    }
    private val receiver = object : ModuleBroadcastReceiver() {
        override fun receive(context: Context, intent: Intent) {
            if (retired) return
            if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_USER_UNLOCKED) {
                refreshUpstream(context)
                if (!isBaselineCurrent()) request(context)
                return
            }
            if (intent.action != RuntimeSettingsProtocol.CHANGED ||
                !SettingsTransport.trusted(context, sentFromPackage, sentFromUid, SettingsTransport.MODULE)) return
            val snapshot = RuntimeSettingsProtocol.decode(intent) ?: return
            answered = true
            // The selected IMEs may have changed after this keyboard process started; register
            // the new targets before the IME participant is asked to refresh.
            RuntimeSettingsStore.registerImeTargets(snapshot)
            val groups = RuntimeSettingsStore.changedGroups(snapshot)
            // The participant needs the keys too: a shared domain can own several hooks and must
            // route each committed change to the hooker that applies it.
            val keys = RuntimeSettingsStore.changedKeys(snapshot)
            val receipt: ((Set<String>) -> Unit)? = if (RuntimeSettingsProtocol.wantsReceipt(intent)) {
                { failed -> if (!retired) sendReceipt(context, snapshot.revision, failed) }
            } else null
            if (!RuntimeSettingsStore.accept(snapshot)) {
                // The daemon listener's resync can deliver the same revision first.
                if (groups.isEmpty()) changed(emptySet(), emptySet(), receipt)
                return
            }
            DebugLog.i("RuntimeSettings", "snapshot received revision=${snapshot.revision} " +
                "groups=$groups keys=${keys.size} values=${snapshot.values.size}")
            changed(groups, keys, receipt)
        }
    }
    fun attach(host: Context) {
        val application = host.applicationContext ?: host
        main.post {
            if (retired) return@post
            if (context === application) {
                attachPackageReceiver(application)
                return@post
            }
            detach()
            runCatching {
                application.registerReceiver(receiver, IntentFilter().apply {
                    addAction(RuntimeSettingsProtocol.CHANGED)
                    addAction(Intent.ACTION_BOOT_COMPLETED)
                    addAction(Intent.ACTION_USER_UNLOCKED)
                }, Context.RECEIVER_EXPORTED)
                context = application
                attachPackageReceiver(application)
                // A cold host start already seeded the committed baseline from the daemon copy;
                // requesting it again only woke or spawned the module process per host start.
                answered = isBaselineCurrent()
                if (answered) {
                    DebugLog.d("RuntimeSettings", "baseline current; snapshot request skipped")
                } else {
                    request(application)
                    listOf(250L, 1000L).forEach { delay ->
                        main.postDelayed({ if (!retired && !answered) request(application) }, delay)
                    }
                }
            }.onFailure { DebugLog.w("RuntimeSettings", "receiver registration failed", it) }
        }
    }
    private fun isBaselineCurrent(): Boolean = runCatching(baselineCurrent).onFailure {
        DebugLog.w("RuntimeSettings", "baseline check failed; requesting snapshot", it)
    }.getOrDefault(false)
    private fun refreshUpstream(host: Context) {
        if (retired) return
        runCatching { upstreamPackageChanged?.invoke(host) }
            .onFailure { DebugLog.w("BackGesture", "upstream package refresh failed", it) }
    }
    private fun attachPackageReceiver(application: Context) {
        if (retired || upstreamPackageChanged == null || packageReceiverRegistered) return
        runCatching {
            application.registerReceiver(packageReceiver, IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }, Context.RECEIVER_EXPORTED)
            packageReceiverRegistered = true
            // Repairs upgrades from generations which never observed package changes.
            refreshUpstream(application)
        }.onFailure { DebugLog.w("BackGesture", "package receiver registration failed", it) }
    }
    private val resyncTask = Runnable {
        context?.let { attachPackageReceiver(it); request(it) }
    }
    fun resync() {
        main.post {
            if (!retired) {
                main.removeCallbacks(resyncTask)
                main.postDelayed(resyncTask, 150L)
            }
        }
    }
    private fun request(context: Context) {
        runCatching { SettingsTransport.send(context,
            Intent(RuntimeSettingsProtocol.REQUEST).setPackage(SettingsTransport.MODULE)) }
            .onFailure { DebugLog.w("RuntimeSettings", "snapshot resync request failed", it) }
    }
    private fun sendReceipt(context: Context, revision: Long, failed: Set<String>) {
        runCatching { SettingsTransport.send(context, RuntimeSettingsProtocol.encodeReceipt(revision, process, failed)) }
            .onFailure { DebugLog.w("RuntimeSettings", "settings receipt failed", it) }
    }
    private fun detach() {
        if (packageReceiverRegistered) {
            context?.let { old -> runCatching { old.unregisterReceiver(packageReceiver) }
                .onFailure { DebugLog.w("BackGesture", "package receiver cleanup failed", it) } }
            packageReceiverRegistered = false
        }
        context?.let { old -> runCatching { old.unregisterReceiver(receiver) }
            .onFailure { DebugLog.w("RuntimeSettings", "receiver cleanup failed", it) } }
        context = null
    }
    fun close() {
        retired = true
        main.removeCallbacksAndMessages(null)
        main.post { detach() }
    }
}
