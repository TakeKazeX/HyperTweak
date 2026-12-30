package com.takekazex.hypertweak.hook.rules.systemui.icon

import android.content.Context
import android.graphics.Typeface
import android.net.TrafficStats
import android.os.Handler
import android.os.Message
import android.os.PowerManager
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookParam
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.presentation.icon.NetworkSpeedArrowDrawable
import com.takekazex.hypertweak.presentation.icon.NetworkSpeedText
import com.takekazex.hypertweak.settings.contract.NetworkSpeedArrow
import com.takekazex.hypertweak.settings.contract.NetworkSpeedContent
import com.takekazex.hypertweak.settings.contract.NetworkSpeedOptions
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Status-bar connection speed: layout, direction, text format, hiding while slow and the sampling
 * interval.
 *
 * `NetworkSpeedController` samples total bytes on its background handler and formats them on its
 * main handler. The module samples both directions beside the host and replaces only the
 * formatting, so visibility, pausing under a hidden status bar and view updates stay the host's.
 */
object NetworkSpeedHooker : StaticHooker() {
    private const val TAG = "NetworkSpeed"
    private const val CONTROLLER_CLASS = "com.android.systemui.statusbar.policy.NetworkSpeedController"
    private const val VIEW_CLASS = "com.android.systemui.statusbar.views.NetworkSpeedView"
    /** A shorter window, e.g. right after a settings change, would show a burst as the speed. */
    private const val MIN_SAMPLE_MS = 500L

    private val setting by hookSetting(NetworkSpeedOptions()) { Preferences.iconConfig().misc.networkSpeed }

    private class Host(
        val updateText: Method, val refresh: Method, val context: Field, val background: Field, val main: Field,
        val state: Field, val stateVisible: Field, val iconController: Field, val lastTime: Field
    )

    private class ViewHost(
        val type: Class<*>, val updateResources: Method, val number: Field, val unit: Field, val emptyWidth: Field
    )

    private class Rates(val upload: Long, val download: Long)

    @Volatile private var options = NetworkSpeedOptions()
    private var host by generationState<Host?> { null }
    private var viewHost by generationState<ViewHost?> { null }

    @Volatile private var rates: Rates? = null
    @Volatile private var slowHidden = false
    @Volatile private var uploadIdle = false
    @Volatile private var downloadIdle = false

    // Background handler only. [hostSample] is the host's own timestamp of our last sample: a
    // different value means the host restarted its measurement, so ours has no baseline either.
    private var hostSample = 0L
    private var sampledAt = 0L
    private var sentBytes = 0L
    private var receivedBytes = 0L

    /** Restyled views (main thread) with the unit text's own typeface. */
    private val styled = generationMainResource(WeakHashMap<View, Typeface?>()) { it.clear() }

    /** The previous generation or setting changed the host, so inactive options still replay it once. */
    private var replayHost = false

    init {
        hostRecovery(HostRecoveryPhase.ICONS, icons = true) { scope ->
            if (!options.active && !replayHost) return@hostRecovery
            replayHost = false
            val views = viewHost
            if (views != null && options.restyles) {
                // Through the hook: style() scales the host's own size, which this call puts back first.
                scope.views.filter(views.type::isInstance).forEach { views.updateResources.invoke(it) }
            }
            scope.component?.let { HostAccess.provider(it, "networkSpeedControllerProvider") }?.let(::replay)
        }
    }

    override fun saveHotReloadState(): Any = options.active || replayHost

    override fun restoreHotReloadState(state: Any?) {
        replayHost = state == true
    }

    override fun onPrepareHotReload() {
        val views = viewHost
        options = NetworkSpeedOptions()
        slowHidden = false
        rates = null
        if (views != null) HostAccess.onMain { styled.toMap().forEach { (view, typeface) -> restore(views, view, typeface) } }
    }

    override fun onHook() {
        val requested = setting
        val controller = CONTROLLER_CLASS.toClassOrNull()
        val resolved = controller?.let(::resolveHost) ?: run {
            DebugLog.hookSkipped(TAG, CONTROLLER_CLASS, "speed controller contract not found")
            return
        }
        // Kept while inactive: turning the last option off still replays the native display.
        host = resolved
        if (!requested.active) {
            DebugLog.hookSkippedDebug(TAG, "NetworkSpeed", "disabled")
            return
        }
        val handlers = setOf(resolved.background.type, resolved.main.type).map { type ->
            val owner = HostSelect.field(type) { type(controller) }
            val handle = HostSelect.method(type) { name("handleMessage"); params(Message::class.java) }
            if (owner == null || handle == null) {
                DebugLog.hookSkipped(TAG, "${type.name}#handleMessage", "method not found")
                return
            }
            owner to handle
        }
        val views = if (requested.restyles || requested.hideSlow) resolveViews() ?: run {
            DebugLog.hookSkipped(TAG, VIEW_CLASS, "speed view contract not found")
            return
        } else null
        viewHost = views
        if (requested.hideSlow && views != null) {
            val visible = HostSelect.field(views.type) { name("mVisibleByController"); type(Boolean::class.javaPrimitiveType) }
            val update = HostSelect.method(views.type) { name("updateVisibility"); noParams() }
            if (visible == null || update == null) {
                DebugLog.hookSkipped(TAG, "$VIEW_CLASS#updateVisibility", "method not found")
                return
            }
            // Views created or republished by the host while slow stay hidden; see publish().
            update.hook { before { if (slowHidden) visible.setBoolean(it.thisObject, false) } }
        }
        if (requested.restyles && views != null) {
            views.updateResources.hook { after { param -> if (options.restyles) (param.thisObject as? View)?.let { style(views, it) } } }
        }
        options = requested
        handlers.forEach { (owner, handle) ->
            handle.hook {
                before { param -> beforeMessage(resolved, owner, param) }
                after { param -> afterMessage(resolved, owner, param) }
            }
        }
        DebugLog.hookRegistered(TAG, "NetworkSpeedController $requested")
    }

    private fun resolveHost(type: Class<*>): Host? {
        val state = HostSelect.field(type) { name("mNetworkSpeedState") } ?: return null
        fun handler(name: String) = HostSelect.field(type) { name(name); typeIs(Handler::class.java) }
        return Host(
            updateText = HostSelect.method(type) { name("updateText"); params(Array<String>::class.java) } ?: return null,
            refresh = HostSelect.method(type) {
                where("name.contains(mupdateVisibility)") { "mupdateVisibility" in it.name }
                params(type, String::class.java); static()
            } ?: return null,
            context = HostSelect.field(type) { type(Context::class.java) } ?: return null,
            background = handler("mBgHandler") ?: return null,
            main = handler("mHandler") ?: return null,
            state = state,
            stateVisible = HostSelect.field(state.type) { name("visible"); type(Boolean::class.javaPrimitiveType) } ?: return null,
            iconController = HostSelect.field(type) { name("mStatusBarIconController") } ?: return null,
            lastTime = HostSelect.field(type) { name("mLastTime"); type(Long::class.javaPrimitiveType) } ?: return null
        )
    }

    private fun resolveViews(): ViewHost? {
        val type = VIEW_CLASS.toClassOrNull() ?: return null
        fun text(name: String) = HostSelect.field(type) { name(name); type(TextView::class.java) }
        return ViewHost(
            type = type,
            // R8 appends a number to this private helper's name.
            updateResources = HostSelect.method(type) {
                where("name^=updateResources") { it.name.startsWith("updateResources") }; noParams()
            } ?: return null,
            number = text("mNetworkSpeedNumberText") ?: return null,
            unit = text("mNetworkSpeedUnitText") ?: return null,
            emptyWidth = HostSelect.field(type) { name("mEmptyWidth"); type(Int::class.javaPrimitiveType) } ?: return null
        )
    }

    private fun beforeMessage(host: Host, owner: Field, param: HookParam) {
        val controller = owner.get(param.thisObject) ?: return
        if (!options.ownsText) return
        if (param.thisObject === host.background.get(controller)) {
            sample(host.lastTime.getLong(controller))
        } else if ((param.arg(0) as Message).obj is Long) {
            // The speed is the only Long the main handler receives.
            show(host, controller)
            param.result = null
        }
    }

    private fun afterMessage(host: Host, owner: Field, param: HookParam) {
        val controller = owner.get(param.thisObject) ?: return
        val handler = param.thisObject as Handler
        if (handler !== host.background.get(controller)) return
        hostSample = host.lastTime.getLong(controller)
        val interval = options.intervalSeconds * 1000L
        val what = (param.arg(0) as Message).what
        // No pending message means the host paused sampling; a dark screen keeps the host's pace.
        if (interval == 0L || !handler.hasMessages(what)) return
        val power = (host.context.get(controller) as Context).getSystemService(PowerManager::class.java)
        if (!power.isInteractive) return
        handler.removeMessages(what)
        handler.sendEmptyMessageDelayed(what, interval)
    }

    /** Same counters as the host, which only keeps their sum. */
    private fun sample(hostLastTime: Long) {
        val now = System.currentTimeMillis()
        val sent = TrafficStats.getTotalTxBytes() - TrafficStats.getTxBytes("lo")
        val received = TrafficStats.getTotalRxBytes() - TrafficStats.getRxBytes("lo")
        val elapsed = now - sampledAt
        if (hostLastTime == 0L || hostLastTime != hostSample || elapsed <= 0) {
            rates = null
        } else {
            if (elapsed < MIN_SAMPLE_MS) return
            // Counters drop when an interface goes away.
            rates = Rates(
                (sent - sentBytes).coerceAtLeast(0) * 1000 / elapsed,
                (received - receivedBytes).coerceAtLeast(0) * 1000 / elapsed
            )
        }
        sampledAt = now
        sentBytes = sent
        receivedBytes = received
    }

    private fun show(host: Host, controller: Any) {
        val current = options
        val measured = rates
        val upload = measured?.upload ?: 0L
        val download = measured?.download ?: 0L
        // Without a baseline the speed is unknown, not slow.
        val hidden = if (measured == null) slowHidden else current.isSlow(upload, download)
        val changed = hidden != slowHidden
        slowHidden = hidden
        if (!hidden) {
            val texts = if (current.dualRow) {
                val up = NetworkSpeedText.of(upload, current)
                val down = NetworkSpeedText.of(download, current)
                uploadIdle = up.idle
                downloadIdle = down.idle
                arrayOf(up.number + up.unit, down.number + down.unit)
            } else {
                val text = NetworkSpeedText.of(current.shown(upload, download), current)
                uploadIdle = text.idle
                downloadIdle = text.idle
                if (current.restyles) arrayOf(text.number + text.unit, "") else arrayOf(text.number, text.unit)
            }
            host.updateText.invoke(controller, texts)
        }
        if (changed) {
            DebugLog.d(TAG, "slow hidden=$hidden")
            publish(host, controller)
        }
    }

    /**
     * Sends the host's state to every speed view, synchronously. The views ignore an unchanged
     * visibility, so hiding passes `visible = false` for this one call; the host's own value is put
     * back because it also decides whether sampling resumes.
     */
    private fun publish(host: Host, controller: Any) {
        val icons = host.iconController.get(controller) ?: return
        val set = HostAccess.method(icons, "setNetworkSpeedIcon", host.state.type)
        if (set == null) {
            DebugLog.w(TAG, "setNetworkSpeedIcon not found on ${icons.javaClass.name}")
            return
        }
        val state = host.state.get(controller) ?: return
        val visible = host.stateVisible.getBoolean(state)
        host.stateVisible.setBoolean(state, visible && !slowHidden)
        try { set.invoke(icons, state) } finally { host.stateVisible.setBoolean(state, visible) }
    }

    /** Re-applies visibility and samples now, so a change does not wait for the next interval. */
    private fun replay(controller: Any) {
        val host = host ?: return
        publish(host, controller)
        host.refresh.invoke(null, controller, "HyperTweak")
    }

    /** Only runs right after the host's `updateResources`, which resets the sizes and offsets scaled here. */
    private fun style(host: ViewHost, view: View) {
        val number = host.number.get(view) as? TextView ?: return
        val unit = host.unit.get(view) as? TextView ?: return
        if (view !in styled) styled[view] = unit.typeface
        // The host offsets its two lines unevenly because the unit line is smaller.
        val scale = options.textScale
        val offset = if (options.dualRow) {
            (abs(number.translationY) + abs(unit.translationY)) / 2f * scale * options.rowSpacingPercent / 100f
        } else 0f
        val textSize = number.textSize * scale
        number.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize)
        unit.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize)
        val typeface = number.typeface
        setFont(number, typeface)
        setFont(unit, typeface)
        number.translationY = -offset
        unit.translationY = offset
        styleRow(number, up = options.dualRow || options.content == NetworkSpeedContent.UPLOAD)
        styleRow(unit, up = false)
        // A single row is all in the number text; the host's placeholder unit would overlap it.
        unit.visibility = if (options.dualRow) View.VISIBLE else View.GONE
        // The container reserves this width until the first text is laid out.
        val sample = NetworkSpeedText.of(0L, options)
        val text = number.paint.measureText(sample.number + sample.unit + " ")
        host.emptyWidth.setInt(view, ceil(text).toInt() + number.compoundPaddingEnd + view.paddingStart + view.paddingEnd)
    }

    /**
     * The host's `updateResources` resets the typeface but not the axes, and setting equal axes again
     * is ignored, so they are cleared before the new typeface.
     */
    private fun setFont(row: TextView, typeface: Typeface?) {
        row.fontVariationSettings = null
        val weight = options.weight
        if (weight == NetworkSpeedOptions.DEFAULT_WEIGHT) {
            row.typeface = typeface
        } else {
            row.typeface = Typeface.create(typeface, weight, false)
            row.fontVariationSettings = "'wght' $weight"
        }
    }

    private fun styleRow(row: TextView, up: Boolean) {
        setGravity(row, Gravity.CENTER_VERTICAL or Gravity.END)
        row.fontFeatureSettings = "tnum"
        val arrow = options.arrow.takeIf { options.hasArrow && it != NetworkSpeedArrow.NONE }?.let {
            NetworkSpeedArrowDrawable(it, up, row.textSize, options.weight, color = row::getCurrentTextColor,
                idle = { if (up) uploadIdle else downloadIdle })
        }
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, arrow, null)
    }

    private fun restore(host: ViewHost, view: View, unitTypeface: Typeface?) {
        val number = host.number.get(view) as? TextView ?: return
        val unit = host.unit.get(view) as? TextView ?: return
        listOf(number, unit).forEach { row ->
            setGravity(row, Gravity.CENTER)
            row.fontFeatureSettings = null
            row.fontVariationSettings = null
            row.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, null, null)
        }
        unit.typeface = unitTypeface
        unit.visibility = View.VISIBLE
        // Typefaces, text size, offsets and the reserved width; style() must not run again from its hook.
        host.updateResources.invoke(view)
    }

    private fun setGravity(row: TextView, gravity: Int) {
        val params = row.layoutParams as? FrameLayout.LayoutParams ?: return
        params.gravity = gravity
        row.layoutParams = params
    }
}
