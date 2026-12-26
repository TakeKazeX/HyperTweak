package com.takekazex.hypertweak.hook.nativebridge

import com.takekazex.hypertweak.settings.contract.LauncherTitles

import com.takekazex.hypertweak.hook.base.ModuleBroadcastReceiver

import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.runtime.settings.SettingsTransport
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import com.takekazex.hypertweak.util.logging.DebugLog

/** SystemUI owns remote Preferences; HYOS receives a complete, identity-sharing snapshot. */
internal class NativeRuleStatePublisher {
    private val handler = Handler(Looper.getMainLooper())
    private val token = Any()
    private var context: Context? = null
    private var gridApplied = -1
    private var gridNonce = 0L
    private var revision = 0L
    private var receiverRegistered = false
    private val ledger = NativeSnapshotLedger()
    private val widgetClock = WidgetClockVisibility(handler)
    private var recentsHaptics = RecentsCardHaptics()
    private var iconTheme: LauncherIconThemeController? = null
    private var iconSize: DesktopIconSizeController? = null
    private var badgeColors: LauncherBadgeColors? = null
    private var waiting: String? = null
    private var forwarded: NativeRuleStateSnapshot? = null
    @Volatile private var closed = false
    // The second slot once carried the retired back-gesture channel (removed in 1.9.1). It stays
    // empty so the two-slot shape is unchanged; a restored value there is ignored.
    fun saveSnapshot(): Array<Any> = arrayOf(ledger.save() ?: emptyArray<Any>(), emptyArray<Any>())
    fun restoreSnapshot(state: Any?) {
        val values = state as? Array<*>
        if (values != null && values.size >= 2 && values[0] is Array<*>) {
            ledger.restore(values[0])
        } else ledger.restore(state)
    }
    private val receiver = object : ModuleBroadcastReceiver() {
        override fun receive(context: Context, intent: Intent) {
            if (closed) return

            if (intent.action == "com.takekazex.hypertweak.action.DESKTOP_GRID_QUERY") {
                if (!SettingsTransport.trusted(context, sentFromPackage, sentFromUid, SettingsTransport.MODULE)) return
                val nonce = intent.getLongExtra("nonce", 0)
                if (nonce <= 0) return
                gridNonce = nonce
                publish()
                return
            }
            if (intent.action == "com.takekazex.hypertweak.action.DESKTOP_GRID_NATIVE_STATE") {
                if (!SettingsTransport.trusted(context, sentFromPackage, sentFromUid, "com.miui.home")) return
                if (gridNonce <= 0 || intent.getLongExtra("nonce", 0) != gridNonce) return
                val stage = intent.getLongExtra("stage", -1)
                val applied = intent.getLongExtra("observed", 0).toInt()
                if ((stage == 6L || stage == 0L) && applied != gridApplied) {
                    gridApplied = applied
                    iconSize?.refresh()
                    ledger.latest()?.let { iconSize?.submit(it.iconPercent) }
                }
                runCatching { SettingsTransport.send(context, Intent("com.takekazex.hypertweak.action.DESKTOP_GRID_STATE")
                    .setPackage(SettingsTransport.MODULE).putExtras(intent)) }.onFailure { DebugLog.w("NativeRules", "desktop grid state relay failed", it) }
                return
            }
            if (intent.action == "com.takekazex.hypertweak.action.NATIVE_RULE_PREPARED") {
                if (SettingsTransport.trusted(context, sentFromPackage, sentFromUid, "com.miui.home")) {
                    publish()
                    iconTheme?.refreshExisting()
                }
                return
            }
            if (intent.action == WidgetClockVisibility.ACTION) {
                if (SettingsTransport.trusted(context, sentFromPackage, sentFromUid, "com.miui.home") &&
                    ledger.latest()?.clockWidget == true) widgetClock.receive(context, intent)
                return
            }
            if (intent.action == RecentsCardHaptics.ACTION) {
                if (SettingsTransport.trusted(context, sentFromPackage, sentFromUid, "com.miui.home") &&
                    ledger.latest()?.recentsHaptic == true) recentsHaptics.play(context,
                        intent.getLongExtra(RecentsCardHaptics.EVENT_TIME, 0L))
                return
            }
            if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_USER_UNLOCKED || intent.action == Intent.ACTION_CONFIGURATION_CHANGED) {
                publish()
            }
        }
    }

    fun attach(context: Context) {
        val application = context.applicationContext ?: context
        handler.post {
            if (closed) return@post
            if (this.context === application && receiverRegistered) return@post
            detachContext()
            recentsHaptics = RecentsCardHaptics()
            this.context = application
            iconSize = DesktopIconSizeController(application)
            badgeColors = runCatching { LauncherBadgeColors(application) }
                .onFailure { DebugLog.w("LauncherBadges", "badge colour sampler unavailable", it) }.getOrNull()
            iconTheme = runCatching { LauncherIconThemeController(application) }
                .onFailure { DebugLog.w("LauncherIcons", "icon theme controller unavailable", it) }.getOrNull()
            runCatching {
                application.registerReceiver(receiver, IntentFilter().apply {
                    addAction(Intent.ACTION_BOOT_COMPLETED)
                    addAction(Intent.ACTION_USER_UNLOCKED)
                    addAction(Intent.ACTION_CONFIGURATION_CHANGED)
                    addAction("com.takekazex.hypertweak.action.DESKTOP_GRID_QUERY")
                    addAction("com.takekazex.hypertweak.action.DESKTOP_GRID_NATIVE_STATE")
                    addAction(WidgetClockVisibility.ACTION)
                    addAction(RecentsCardHaptics.ACTION)
                    addAction("com.takekazex.hypertweak.action.NATIVE_RULE_PREPARED")
                }, Context.RECEIVER_EXPORTED)
                receiverRegistered = true
            }.onFailure { DebugLog.w("NativeRules", "boot settings publisher registration failed", it) }
            DebugLog.i("NativeRules", "SystemUI native settings publisher attached observer=$receiverRegistered")
            publish()
        }
    }

    fun publish() {
        handler.post {
            if (closed) return@post
            val target = context ?: run {
                // Expected on every cold start: attach() delivers the SystemUI context and publishes.
                reportWaiting("application context", expected = true); return@post
            }
            Preferences.nativeRuleSnapshot()?.let(ledger::offer)
            val snapshot = ledger.latest() ?: run { reportWaiting("authoritative settings snapshot"); return@post }
            waiting = null
            if (!snapshot.clockWidget) widgetClock.clear()
            if (snapshot.recentsHaptic) recentsHaptics.prepare(target) else recentsHaptics.reset()
            revision = SystemClock.elapsedRealtimeNanos().coerceAtLeast(revision + 1L)
            val current = revision
            handler.removeCallbacksAndMessages(token)
            // Finite replays cover native binding/AOT preparation racing cold SystemUI
            // startup. No heartbeat, input poll, or unconditional repeating timer.
            for (delay in NativeRuleStateSnapshot.REPLAY_DELAYS_MS) {
                handler.postAtTime({
                    if (closed || context !== target || revision != current) return@postAtTime
                    send(target, snapshot, current)
                }, token, SystemClock.uptimeMillis() + delay)
            }
        }
    }

    private fun send(context: Context, snapshot: NativeRuleStateSnapshot, revision: Long) {
        iconSize?.submit(snapshot.iconPercent)
        iconTheme?.submit(snapshot)
        runCatching {
            val intent = Intent("com.android.systemui.fsgesture").setPackage("com.miui.home")
                // Schema 3 stays readable by a launcher native payload that predates this
                // switch; the new boolean is an optional, namespaced extension. A launcher
                // refreshed after this build reads it and enables card haptics, while an
                // older payload still accepts the rest of the snapshot instead of rejecting
                // the entire settings carrier.
                .putExtra("hypertweak_rule_schema", 3)
                .putExtra("hypertweak_rule_revision", revision)
                .putExtra("hypertweak_rule_hide_clear", snapshot.hidden)
                .putExtra("hypertweak_rule_folder_columns", snapshot.columns)
                .putExtra("hypertweak_rule_contextual_search", snapshot.contextualSearch)
                .putExtra("hypertweak_rule_assistant_widgets", snapshot.assistantWidgets)
                .putExtra("hypertweak_rule_recents_haptic", snapshot.recentsHaptic)
                .putExtra("hypertweak_rule_folder_stack", snapshot.folderStack)
                .putExtra("hypertweak_rule_widget_stack", snapshot.widgetStack)
                .putExtra("hypertweak_rule_xiaoai_options", snapshot.xiaoaiOptions)
                .putExtra("hypertweak_rule_desktop_grid", snapshot.desktopGrid)
                .putExtra("hypertweak_rule_icon_theme_mode", snapshot.iconThemeMode)
                .putExtra("hypertweak_rule_native_pad_dock", snapshot.nativePadDock)
                .putExtra("hypertweak_rule_dock_glass", snapshot.dockGlass)
                .putExtra("hypertweak_rule_small_window_menu", snapshot.smallWindowMenu)
                .putExtra("hypertweak_rule_share_app_menu", snapshot.shareAppMenu)
                .putExtra("hypertweak_rule_shortcut_management", snapshot.shortcutManagement)
                .putExtra("hypertweak_rule_title_alias", snapshot.hasTitles)
                .putExtra("hypertweak_rule_workspace_loop", snapshot.workspaceLoop)
                .putExtra("hypertweak_rule_recents_header", snapshot.recentsHeaderMode)
                .putExtra("hypertweak_rule_badge_color", snapshot.badgeColor)
                .putExtra("hypertweak_rule_clock_widget", snapshot.clockWidget)
                .putExtra("hypertweak_rule_folder_launch_close", snapshot.folderLaunchClose)
                .putExtra("hypertweak_rule_layout_margins", snapshot.layoutMargins)
                .putExtra("hypertweak_rule_bottom_corners", snapshot.bottomCorners)
                .putExtra("hypertweak_grid_nonce", gridNonce)
                .putExtra("hypertweak_rule_icon_percent", snapshot.iconPercent)
                .putExtra("sender_uid", Process.myUid())
            if (snapshot.hasTitles) {
                intent.putExtra("hypertweak_title_units", snapshot.titles.length)
                LauncherTitles.words(snapshot.titles).forEachIndexed { index, word ->
                    intent.putExtra("hypertweak_title_$index", word)
                }
            }
            SettingsTransport.send(context, intent)
            // After the settings carrier: the table is useless to a launcher that has the rule off.
            badgeColors?.submit(snapshot, iconTheme?.tint)
            if (forwarded != snapshot) {
                forwarded = snapshot
                DebugLog.i("NativeRules", "native settings forwarded commit=${snapshot.revision} epoch=${snapshot.epoch} columns=${snapshot.columns} hidden=${snapshot.hidden} widgets=${snapshot.assistantWidgets}")
            }
            DebugLog.d("NativeRules", "published native settings revision=$revision columns=${snapshot.columns} hidden=${snapshot.hidden} widgets=${snapshot.assistantWidgets} commit=${snapshot.revision}")
        }.onFailure { DebugLog.w("NativeRules", "native settings broadcast failed", it) }
    }

    private fun reportWaiting(reason: String, expected: Boolean = false) {
        if (waiting == reason) return
        waiting = reason
        val message = "native settings publication waiting for $reason"
        if (expected) DebugLog.d("NativeRules", message) else DebugLog.w("NativeRules", message)
    }

    private fun detachContext() {
        iconTheme?.close()
        iconTheme = null
        widgetClock.clear()
        recentsHaptics.close()
        iconSize?.close(); iconSize = null
        badgeColors?.close(); badgeColors = null
        val old = context
        context = null
        handler.removeCallbacksAndMessages(token)
        if (old != null && receiverRegistered) runCatching { old.unregisterReceiver(receiver) }
            .onFailure { DebugLog.w("NativeRules", "native settings observer cleanup failed", it) }
        receiverRegistered = false
    }

    fun close() {
        // Retire queued attachment/publication too, before an old API-102 class
        // generation can register another receiver after hot reload preparation.
        closed = true
        handler.removeCallbacksAndMessages(null)
        handler.post { detachContext() }
    }
}
