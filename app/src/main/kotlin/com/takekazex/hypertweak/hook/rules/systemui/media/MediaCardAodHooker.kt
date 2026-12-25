package com.takekazex.hypertweak.hook.rules.systemui.media

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.PowerManager
import android.view.Display
import android.view.View
import androidx.core.content.ContextCompat
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostClass
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap

/**
 * Keeps the media card expanded on the full-screen AOD and its progress moving.
 *
 * Entering the full AOD, the host calls `MiuiMediaViewControllerImpl.onFullAodStateChanged(true)`,
 * which only shortens the card and hides the seek bar and both time labels, and animates the
 * stack row to the same short height through `MiuiMediaHeaderView.setAnimateHeight`. Colors and
 * materials take another path, so passing `false` and the current height leaves them native.
 *
 * Progress is separate: a card observes its `MiuiMediaSeekBarProgressOwner` only while the device
 * is awake. This hooker holds that registration itself, for a moment every minute or continuously,
 * and takes a draw wake lock so a suspended doze display shows the new frame.
 */
internal object MediaCardAodHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = mode != SystemUiSettingsKeys.MEDIA_CARD_AOD_NATIVE

    private const val TAG = "MediaCardAod"
    private const val MEDIA = "com.android.systemui.statusbar.notification.mediacontrol."
    private const val CARD = MEDIA + "MiuiMediaViewControllerImpl"
    private const val STACK = "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout"
    private const val PANEL = "com.android.keyguard.panel.KeyguardPanelViewController"

    /** `PowerManager.DRAW_WAKE_LOCK`, the level the host uses for its own AOD song updates. */
    private const val DRAW_WAKE_LOCK = 128
    /** Long enough for one progress poll to reach the views. */
    private const val REFRESH_MS = 700L
    /** Outlasts the host's 500 ms progress poll, so continuous updates never lapse between two. */
    private const val DRAW_MS = 1000L

    private val mode by hookSetting(SystemUiSettingsKeys.MEDIA_CARD_AOD_NATIVE) {
        Preferences.getInt(SystemUiSettingsKeys.KEY_MEDIA_CARD_AOD_MODE, SystemUiSettingsKeys.MEDIA_CARD_AOD_NATIVE)
            .coerceIn(SystemUiSettingsKeys.MEDIA_CARD_AOD_NATIVE, SystemUiSettingsKeys.MEDIA_CARD_AOD_REALTIME)
    }
    private val realtime get() = mode == SystemUiSettingsKeys.MEDIA_CARD_AOD_REALTIME
    private val active get() = !generationRetired && isFeatureEnabled()

    private var host: Host? by generationState { null }
    /** The host's `NotifiFullAodController`, whose listeners include every attached media card. */
    private var fullAod: Any? by generationState { null }
    private var drawLock: PowerManager.WakeLock? by generationState { null }
    private val expanded = generationMainResource(Collections.newSetFromMap(WeakHashMap<Any, Boolean>())) { it.clear() }
    /** Progress registrations held here; the value is whether the host itself also wants one. */
    private val leases = generationMainResource(IdentityHashMap<Any, Boolean>()) { it.clear() }
    private val inputs = generationMainResource(ArrayList<AutoCloseable>()) { it.clear() }
    private val handler = generationMainHandler()
    private val endRefresh = Runnable { releaseLeases() }

    init {
        hostRecovery(HostRecoveryPhase.WINDOWS) { scope ->
            val contract = host ?: return@hostRecovery
            HostAccess.onMain {
                if (contract.inFullAod()) scope.views.filter { it.javaClass.name == STACK }
                    .mapNotNull(contract::cardOf).forEach { contract.onFullAod.invoke(it, true) }
            }
        }
    }

    override fun onHook() {
        val card = CARD.toClassOrNull()
        val panel = PANEL.toClassOrNull()
        val contract = if (card == null) null else HookFailurePolicy.open(TAG, "resolve media card contract", null) { Host(card) }
        val transition = panel?.let {
            HostSelect.method(it) {
                name("linkageViewAnim\$default"); synthetic(); static()
                params(panel, Boolean::class.javaPrimitiveType, String::class.java, Int::class.javaPrimitiveType)
            }
        }
        if (contract == null || transition == null) {
            DebugLog.hookSkipped(TAG, CARD, "full AOD media card contract unavailable")
            return
        }
        // The one-line row height setter can be inlined into the transition.
        deoptimize(transition)
        host = contract
        contract.onFullAod.hook {
            before { param ->
                val controller = param.thisObject
                fullAod = contract.fullAodOf(controller)
                if (param.args[0] == true && active) {
                    param.args[0] = false
                    if (expanded.add(controller)) DebugLog.i(TAG, "media card kept expanded mode=$mode")
                } else {
                    expanded.remove(controller)
                }
            }
            after { HookFailurePolicy.open(TAG, "follow full AOD", Unit) { sync() } }
        }
        contract.setAnimateHeight.hook {
            before { param ->
                val height = (param.thisObject as View).height
                if (active && param.args[0] != 0 && height > 0 && contract.inFullAod()) param.args[0] = height
            }
        }
        contract.register.hook {
            before { param -> param.args[0]?.let { if (it in leases) leases[it] = true } }
        }
        contract.unregister.hook {
            before { param ->
                val card = param.args[0] ?: return@before
                if (card !in leases) return@before
                if (contract.playerOf(card) == null) {
                    leases.remove(card)
                } else {
                    leases[card] = false
                    param.result = null
                }
            }
        }
        contract.onProgress.hook {
            after { param ->
                if (leases.isEmpty()) return@after
                HookFailurePolicy.open(TAG, "draw progress", Unit) {
                    if (!contract.inFullAod()) handler.post(::sync)
                    else if (realtime && leases.keys.any { contract.ownerOf(it) === contract.observedOwner.get(param.thisObject) }) {
                        drawLock?.acquire(DRAW_MS)
                    }
                }
            }
        }
        // Song, play and pause changes arrive here between two minute ticks.
        contract.bindMedia.hook {
            after { HookFailurePolicy.open(TAG, "follow media change", Unit) { if (inputs.isNotEmpty() && !realtime) refreshOnce() } }
        }
        DebugLog.d(TAG, "full AOD media card hooks ready")
    }

    fun refreshSettings() = HostAccess.onMain {
        if (host != null) {
            stop()
            sync()
        }
    }

    override fun onPrepareHotReload() {
        HostAccess.onMain {
            stop()
            host?.let { contract ->
                if (contract.inFullAod()) expanded.toList().filter { contract.playerOf(it) != null }
                    .forEach { contract.onFullAod.invoke(it, true) }
            }
        }
    }

    /** Matches the inputs and progress registrations to the current mode, AOD and display state. */
    private fun sync() {
        val contract = host ?: return
        val controller = fullAod
        if (!active || controller == null || !contract.inFullAod()) return stop()
        val context = contract.contextOf(controller)
        if (inputs.isEmpty()) listenOn(context)
        if (!realtime) return
        val shown = if (displayOn(context)) contract.shownCards(controller) else emptyList()
        if (shown.isEmpty()) releaseLeases() else shown.forEach(::lease)
    }

    @SuppressLint("WrongConstant") // DRAW_WAKE_LOCK is a hidden level.
    private fun listenOn(context: Context) {
        if (drawLock == null) {
            drawLock = context.getSystemService(PowerManager::class.java)
                .newWakeLock(DRAW_WAKE_LOCK, "HyperTweak:AodMediaProgress").apply { setReferenceCounted(false) }
        }
        inputs += if (realtime) {
            val displays = context.getSystemService(DisplayManager::class.java)
            val listener = object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) = Unit
                override fun onDisplayRemoved(displayId: Int) = Unit
                override fun onDisplayChanged(displayId: Int) {
                    if (displayId == Display.DEFAULT_DISPLAY) {
                        HookFailurePolicy.open(TAG, "follow display state", Unit) { sync() }
                    }
                }
            }
            generationRegistration({ displays.registerDisplayListener(listener, handler) }) {
                displays.unregisterDisplayListener(listener)
            }
        } else {
            generationReceiver(context, IntentFilter(Intent.ACTION_TIME_TICK), ContextCompat.RECEIVER_NOT_EXPORTED) { _, _ ->
                HookFailurePolicy.open(TAG, "refresh on minute", Unit) {
                    sync()
                    if (inputs.isNotEmpty()) refreshOnce()
                }
            }
        }
        DebugLog.d(TAG, "following full AOD realtime=$realtime")
    }

    private fun refreshOnce() {
        val contract = host ?: return
        val controller = fullAod ?: return
        if (!contract.inFullAod() || !displayOn(contract.contextOf(controller))) return
        val shown = contract.shownCards(controller)
        if (shown.isEmpty()) return
        drawLock?.acquire(DRAW_MS)
        shown.forEach(::lease)
        handler.removeCallbacks(endRefresh)
        handler.postDelayed(endRefresh, REFRESH_MS)
        DebugLog.d(TAG, "progress refreshed cards=${shown.size}")
    }

    private fun lease(card: Any) {
        val contract = host ?: return
        if (card in leases) return
        val owner = contract.ownerOf(card)
        val native = (contract.consumers.get(owner) as Collection<*>).contains(card)
        if (!native) contract.register.invoke(owner, card)
        leases[card] = native
    }

    private fun releaseLeases() {
        val contract = host ?: return
        val held = leases.toList()
        // Cleared first: the unregister hook then lets these calls through.
        leases.clear()
        held.forEach { (card, native) -> if (!native) contract.unregister.invoke(contract.ownerOf(card), card) }
    }

    private fun stop() {
        handler.removeCallbacks(endRefresh)
        inputs.forEach(AutoCloseable::close)
        inputs.clear()
        releaseLeases()
        drawLock?.let { if (it.isHeld) it.release() }
    }

    private fun displayOn(context: Context) =
        context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).state != Display.STATE_OFF

    private class Host(card: Class<*>) {
        private val loader = card.classLoader
        private val int = Int::class.javaPrimitiveType!!
        private val holder = field(card, "holder")
        private val player = field(holder.type, "player")
        private val lazyFullAod = field(card, "fullAodController")
        private val getLazy = method(lazyFullAod.type, "get")
        private val progressOwner = field(card, "seekBarProgressOwner")
        private val consumerType = type(MEDIA + "MiuiMediaSeekBarProgressOwner\$RenderStateConsumer")
        private val observer = type(MEDIA + "MiuiMediaSeekBarProgressOwner\$progressObserver\$1")
        private val listener = field(card, "mediaFullAodListener").type
        private val listenerCard = field(listener, "this\$0")
        private val fullAodType = type("com.android.systemui.statusbar.notification.fullaod.NotifiFullAodController")
        private val enabled = field(fullAodType, "mEnableFullAod")
        private val listeners = field(fullAodType, "mListeners")
        private val fullAodContext = field(fullAodType, "mContext")
        private val stackSections = field(type(STACK), "mSectionsManager")
        private val sectionsInjector = field(stackSections.type, "notificationSectionsManagerInjector")
        private val mediaController = field(sectionsInjector.type, "mediaController")
        private val mediaCard = field(mediaController.type, "mediaViewController")

        val consumers = field(progressOwner.type, "consumers")
        val observedOwner = field(observer, "this\$0")
        val onFullAod = method(card, "onFullAodStateChanged", Boolean::class.javaPrimitiveType!!)
        val setAnimateHeight = method(type(MEDIA + "MiuiMediaHeaderView"), "setAnimateHeight", int)
        val register = method(progressOwner.type, "register", consumerType)
        val unregister = method(progressOwner.type, "unregister", consumerType)
        val onProgress = method(observer, "onChanged", Any::class.java)
        val bindMedia = method(card, "bindMediaData", type("com.android.systemui.media.controls.shared.model.MediaData"))

        init {
            check(consumerType.isAssignableFrom(card) && listenerCard.type == card && mediaCard.type == card &&
                View::class.java.isAssignableFrom(player.type) && enabled.type == Boolean::class.javaPrimitiveType)
        }

        fun inFullAod() = enabled.getBoolean(null)
        fun fullAodOf(card: Any): Any? = getLazy.invoke(lazyFullAod.get(card))
        fun contextOf(fullAod: Any) = fullAodContext.get(fullAod) as Context
        fun ownerOf(card: Any): Any = progressOwner.get(card)!!
        fun playerOf(card: Any): View? = holder.get(card)?.let { player.get(it) as View }
        fun shownCards(fullAod: Any): List<Any> = (listeners.get(fullAod) as Collection<*>).filter(listener::isInstance)
            .mapNotNull(listenerCard::get).filter { playerOf(it)?.isShown == true }
        fun cardOf(stack: View): Any? = stackSections.get(stack)?.let(sectionsInjector::get)
            ?.let(mediaController::get)?.let(mediaCard::get)

        private fun type(name: String): Class<*> = HostClass.forName(name, loader)
        private fun field(type: Class<*>, name: String): Field = HostAccess.requireDeclaredField(type, name, accessible = true)
        private fun method(type: Class<*>, name: String, vararg parameters: Class<*>): Method =
            HostAccess.requireDeclaredMethod(type, name, *parameters, accessible = true)
    }
}
