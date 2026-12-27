package com.takekazex.hypertweak.hook.rules.systemui.lockscreen

import android.util.Pair
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.platform.ResourceLookup
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap

/**
 * Turns the under-display fingerprint off while the bouncer is up and gives its space back.
 *
 * Both halves belong together: without the avoidance the 8 key sits on the sensor.
 *
 * Listening: `KeyguardUpdateMonitorInjector.shouldListenForFingerprint` is the only policy the
 * update monitor and the bouncer title consult. Answering false makes the host cancel the session;
 * system_server then sends FOD action 102 and the host removes the icon and its touch window. The
 * host re-evaluates on every bouncer change, so the lock screen listens again afterwards.
 *
 * Layout: each credential view's `updatePositionForFod()` reserves the area below the sensor. It
 * writes every property changed here on each call, so calling it with the feature off restores the
 * native layout. PIN keys keep the size they have on this device.
 *
 * PIN rows are 5.3 dp apart on every phone, with or without a sensor. The freed space goes to the
 * gap HyperOS uses on flip devices (20.7 dp). The host never rewrites those three margins, so
 * their native values are recorded, and the appear/disappear start offsets, which the host
 * derives from the native gap, are corrected after it computes them.
 */
object BouncerFingerprintHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingEnabled

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingEnabled by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_LOCKSCREEN_BOUNCER_NO_FINGERPRINT, false)
    }

    private const val TAG = "BouncerFingerprint"
    private const val INJECTOR = "com.android.keyguard.injector.KeyguardUpdateMonitorInjector"
    private const val MONITOR = "com.android.keyguard.KeyguardUpdateMonitor"
    private const val PIN_VIEW = "com.android.keyguard.KeyguardPINView"
    private const val PATTERN_VIEW = "com.android.keyguard.KeyguardPatternView"
    private const val PASSWORD_VIEW = "com.android.keyguard.KeyguardPasswordView"

    /** One credential view and the values its layout has without an under-display sensor. */
    private class Page(
        val type: Class<*>,
        val update: Method,
        val sensorSpace: Field,
        val emergencyRow: Field,
        val emergencyMargin: String,
        /** PIN only: the last digit row carries an extra margin above the sensor. */
        val lastRow: Field? = null,
        val lastRowMargin: String? = null,
        /** Pattern only: the emergency row is stretched to the sensor's height. */
        val wrapEmergencyRow: Boolean = false,
    )

    private class PinRows(val container: Field, val keys: Field, val animationStart: Field)

    private class MonitorState(val bouncer: Field, val interactive: Field, val goingToSleep: Field)

    init {
        hostRecovery(HostRecoveryPhase.WINDOWS) { scope -> recover(scope.views) }
    }

    private var pages: List<Page> by generationState { emptyList() }
    private var pinRows: PinRows? by generationState { null }
    @Volatile private var enabled = false
    @Volatile private var retiring = false

    /** Credential views seen by this generation. The host inflates them on a worker thread. */
    private val views = generationMainResource(Collections.synchronizedMap(WeakHashMap<View, Boolean>())) { it.clear() }
    /** Native bottom margins of digit rows 1..3, present while the gap is widened. */
    private val nativeRowMargins = generationMainResource(Collections.synchronizedMap(WeakHashMap<View, IntArray>())) { it.clear() }
    private val mainHandler = generationMainHandler()

    override fun onHook() {
        if (!isMainProcess) return
        retiring = false
        enabled = settingEnabled
        runCatching { install() }
            .onFailure { DebugLog.hookSkipped(TAG, "bouncer fingerprint contract", it.message ?: it.javaClass.simpleName) }
    }

    private fun install() {
        val boolean = Boolean::class.javaPrimitiveType!!
        val sensor = HostAccess.requireDeclaredField(
            classLoader.loadClass("com.miui.utils.configs.MiuiConfigs"), "GXZW_SENSOR", accessible = true
        )
        if (!sensor.getBoolean(null)) {
            DebugLog.hookSkipped(TAG, "bouncer fingerprint", "no under-display sensor")
            return
        }
        val monitorType = classLoader.loadClass(MONITOR)
        fun flag(name: String) = HostAccess.requireDeclaredField(monitorType, name, accessible = true)
            .also { require(it.type == boolean) { "$name is ${it.type}" } }
        val state = MonitorState(flag("mPrimaryBouncerIsOrWillBeShowing"), flag("mDeviceInteractive"), flag("mGoingToSleep"))
        val injector = classLoader.loadClass(INJECTOR)
        val shouldListen = HostAccess.requireDeclaredMethod(injector, "shouldListenForFingerprint", boolean, accessible = true)
        require(shouldListen.returnType == boolean) { "shouldListenForFingerprint returns ${shouldListen.returnType}" }
        requireNotNull(HostAccess.field(injector, "keyguardUpdateMonitor")) { "no keyguardUpdateMonitor" }
        val resolved = listOf(
            page(PIN_VIEW, "miui_keyguard_pin_view_row5_margin_bottom",
                lastRow = "mRow4", lastRowMargin = "miui_keyguard_pin_view_row4_margin_bottom"),
            page(PATTERN_VIEW, "miui_keyguard_pattern_view_eca_margin_bottom", wrapEmergencyRow = true),
            page(PASSWORD_VIEW, "miui_keyguard_password_view_eca_bottom_margin"),
        )

        val pinType = resolved.first().type
        fun pinField(name: String) = HostAccess.requireDeclaredField(pinType, name, accessible = true)
        fun matrixField(name: String, element: Class<*>) = pinField(name)
            .also { require(it.type.componentType?.componentType == element) { "$name is ${it.type}" } }
        val rows = PinRows(
            pinField("mContainerConstraintLayout"),
            matrixField("mNumViews", View::class.java),
            matrixField("keysAnimStartState", Pair::class.java),
        )
        val appear = pinType.declaredMethods.single { it.name == "startAppearAnimation" && it.parameterCount == 0 }

        shouldListen.hook {
            after { param ->
                if (retiring || !enabled || param.result != true) return@after
                HookFailurePolicy.open(TAG, "fingerprint listening", Unit) {
                    val monitor = checkNotNull(HostAccess.provider(param.thisObject, "keyguardUpdateMonitor"))
                    // The bouncer flag outlives screen-off briefly; screen-off unlock must not wait for it.
                    if (state.bouncer.getBoolean(monitor) && state.interactive.getBoolean(monitor) &&
                        !state.goingToSleep.getBoolean(monitor)
                    ) {
                        param.result = false
                        DebugLog.d(TAG, "fingerprint held off on the bouncer")
                    }
                }
            }
        }
        resolved.forEach { page ->
            page.type.declaredMethods
                .filter { it.name in setOf("onFinishInflate", "onConfigurationChanged", "onAttachedToWindow") }
                .forEach { deoptimize(it) }
            page.update.hook {
                after { param ->
                    HookFailurePolicy.open(TAG, "credential view layout", Unit) {
                        val view = param.thisObject as? View ?: return@open
                        if (retiring) return@open
                        views[view] = true
                        if (enabled) release(page, view)
                    }
                }
            }
        }
        appear.hook {
            after { param ->
                HookFailurePolicy.open(TAG, "PIN appear offsets", Unit) {
                    val view = param.thisObject as? View ?: return@open
                    if (!retiring) correctAnimationStart(rows, view)
                }
            }
        }
        pinRows = rows
        pages = resolved
        DebugLog.i(TAG, "HOOK_OK bouncer fingerprint and ${resolved.size} credential views")
    }

    private fun page(
        name: String, emergencyMargin: String,
        lastRow: String? = null, lastRowMargin: String? = null, wrapEmergencyRow: Boolean = false,
    ): Page {
        val type = classLoader.loadClass(name)
        fun viewField(field: String) = requireNotNull(HostAccess.field(type, field)) { "$name.$field missing" }
            .also { require(View::class.java.isAssignableFrom(it.type)) { "$name.$field is ${it.type}" } }
        val update = HostAccess.requireDeclaredMethod(type, "updatePositionForFod", accessible = true)
        require(update.returnType == Void.TYPE && !Modifier.isStatic(update.modifiers)) { "$name.updatePositionForFod shape" }
        return Page(type, update, viewField("mBottomSpaceForFod"), viewField("mEcaView"), emergencyMargin,
            lastRow?.let(::viewField), lastRowMargin, wrapEmergencyRow)
    }

    private fun dimension(view: View, name: String): Int {
        val id = ResourceLookup.identifier(view.resources, name, "dimen", view.context.packageName)
        check(id != 0) { "Missing native dimension $name" }
        return view.resources.getDimensionPixelOffset(id)
    }

    private fun digitRows(view: View): List<View> = listOf("row1", "row2", "row3").map { name ->
        val id = ResourceLookup.identifier(view.resources, name, "id", view.context.packageName)
        checkNotNull(view.findViewById<View>(id)) { "Missing $name" }
    }

    private fun bottomMargin(row: View) = (row.layoutParams as LinearLayout.LayoutParams).bottomMargin

    private fun setBottomMargin(row: View, margin: Int) {
        row.layoutParams = (row.layoutParams as LinearLayout.LayoutParams).also { it.bottomMargin = margin }
    }

    private fun widenRows(rows: PinRows, view: View) {
        val digits = digitRows(view)
        val gap = dimension(view, "miui_keyguard_pin_view_row1_row2_row3_margin_bottom_flip")
        // The container height the host uses with a sensor; it sets the size of the keys.
        val height = dimension(view, "miui_keyguard_pin_view_rows_layout_height") +
            dimension(view, "miui_keyguard_pin_view_row4_margin_bottom") +
            dimension(view, "miui_keyguard_pin_view_row4_margin_bottom_fod")
        val container = checkNotNull(rows.container.get(view) as? View) { "no PIN container" }
        val native = nativeRowMargins.getOrPut(view) { digits.map(::bottomMargin).toIntArray() }
        digits.forEachIndexed { i, row -> setBottomMargin(row, maxOf(native[i], gap)) }
        container.layoutParams = container.layoutParams.also { it.height = height + native.sumOf { margin -> maxOf(0, gap - margin) } }
    }

    private fun restoreRows(view: View) {
        val native = nativeRowMargins.remove(view) ?: return
        digitRows(view).forEachIndexed { i, row -> setBottomMargin(row, native[i]) }
    }

    /** All keys start stacked on the emergency row; the host measures that distance with its own gap. */
    private fun correctAnimationStart(rows: PinRows, view: View) {
        if (view !in nativeRowMargins) return
        val hostGap = dimension(view, "miui_keyguard_pin_view_row1_row2_row3_margin_bottom")
        val margins = digitRows(view).map(::bottomMargin)
        @Suppress("UNCHECKED_CAST")
        val starts = rows.animationStart.get(view) as Array<Array<Pair<Int, Int>?>>
        @Suppress("UNCHECKED_CAST")
        val keys = rows.keys.get(view) as Array<Array<View?>>
        for (row in margins.indices) {
            val missing = (row until margins.size).sumOf { margins[it] - hostGap }
            starts[row].forEachIndexed { column, start ->
                if (start == null) return@forEachIndexed
                starts[row][column] = Pair(start.first, start.second + missing)
                keys[row][column]?.let { it.translationY += missing }
            }
        }
    }

    /** Runs right after the host's own pass, on the view's current layout params. */
    private fun release(page: Page, view: View) {
        fun margin(name: String) = dimension(view, name)
        // Resolve everything first, so a missing piece leaves the native layout whole.
        val space = checkNotNull(page.sensorSpace.get(view) as? View) { "no sensor space" }
        val emergency = checkNotNull(page.emergencyRow.get(view) as? View) { "no emergency row" }
        val emergencyParams = emergency.layoutParams as LinearLayout.LayoutParams
        val emergencyMargin = margin(page.emergencyMargin)
        val lastRow = page.lastRow?.let { checkNotNull(it.get(view) as? View) { "no last digit row" } }
        val lastRowMargin = page.lastRowMargin?.let(::margin)

        space.layoutParams = space.layoutParams.also { it.height = 0 }
        emergency.layoutParams = emergencyParams.also {
            it.bottomMargin = emergencyMargin
            if (page.wrapEmergencyRow) it.height = ViewGroup.LayoutParams.WRAP_CONTENT
        }
        if (lastRow != null && lastRowMargin != null) {
            setBottomMargin(lastRow, lastRowMargin)
            pinRows?.let { widenRows(it, view) }
        }
        DebugLog.d(TAG, "released sensor space in ${page.type.simpleName}")
    }

    /** The host pass rewrites the native layout; its hook then applies the feature if it is on. */
    private fun relayout() {
        val living = synchronized(views) { views.keys.toList() }
        living.forEach { view ->
            val page = pages.firstOrNull { it.type.isInstance(view) } ?: return@forEach
            HookFailurePolicy.open(TAG, "relayout credential view", Unit) {
                if (retiring || !enabled) restoreRows(view)
                page.update.invoke(view)
            }
        }
    }

    private fun recover(found: List<View>) {
        if (retiring) return
        found.filter { view -> pages.any { it.type.isInstance(view) } }.forEach { views[it] = true }
        relayout()
    }

    /** Accepted-snapshot refresh; listening follows at the host's next bouncer change. */
    fun refreshSettings() {
        val next = settingEnabled
        val changed = next != enabled
        enabled = next
        if (changed && !retiring && pages.isNotEmpty()) mainHandler.post { relayout() }
        DebugLog.i(TAG, "settings applied enabled=$next views=${views.size}")
    }

    override fun onPrepareHotReload() {
        retiring = true
        HostAccess.onMain { relayout() }
    }
}
