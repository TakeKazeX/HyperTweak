package com.takekazex.hypertweak.hook.rules.systemui.lockscreen

import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.WeakHashMap
import androidx.core.view.isGone
import com.takekazex.hypertweak.util.platform.ResourceLookup

/** Hide dates in keyguard clocks throughout lockscreen/full-AOD transitions, excluding previews. */
object LockscreenDateHooker : StaticHooker() {
    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingHideLockscreenDate by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_HIDE_LOCKSCREEN_DATE, false)
    }

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled(): Boolean = settingHideLockscreenDate

    init {
        hostRecovery(HostRecoveryPhase.WINDOWS) {
            recoverExistingViews(it.views)
        }
    }

    private val bindings = generationMainResource(WeakHashMap<View, Binding>()) { it.clear() }
    private var enabled by generationState { false }

    private var bindExisting: ((ViewGroup) -> Unit)? by generationState { null }
    private var bind: ((ViewGroup) -> Unit)? by generationState { null }
    /** Every living clock root; weak because the host owns the views. */
    private val roots = generationMainResource(java.util.WeakHashMap<ViewGroup, Boolean>()) { it.clear() }

    override fun saveHotReloadState(): Any = HostAccess.onMain { bindings.keys.toList() }
    override fun restoreHotReloadState(state: Any?) {
        HostAccess.onMain { recoverExistingViews((state as? List<*>)?.filterIsInstance<View>().orEmpty()) }
    }
    internal fun recoverExistingViews(views: List<View>) {
        // Also runs for an upgrade whose previous generation hid the dates but saved no enabled
        // flag here: the clock container is bound first, so [bindExisting] sees the restored value.
        views.filterIsInstance<ViewGroup>()
            .filter { it.javaClass.name == "com.android.keyguard.clock.KeyguardClockContainer" }
            .forEach { bindExisting?.invoke(it) }
    }

    override fun onPrepareHotReload() {
        HostAccess.onMain {
            bindings.values.toList().forEach { it.dispose() }
            bindings.clear()
            roots.clear()
            bindExisting = null
            bind = null
        }
    }

    /**
     * Accepted-snapshot refresh: enabling binds the clock hosts that already exist (the hook no
     * longer waits for their next attachment or for a SystemUI restart); disabling restores every
     * suppressed date and stops observing until the switch is on again.
     */
    fun refreshSettings() {
        val next = settingHideLockscreenDate
        val changed = next != enabled
        enabled = next
        HostAccess.onMain {
            if (enabled) {
                roots.keys.toList().filter { it.isAttachedToWindow }.forEach { root -> HookFailurePolicy.open("LockscreenDate", "rebind date", Unit) { bind?.invoke(root) } }
            } else if (changed) {
                // Restore while the switch is already false: the bindings' pre-draw pass reads
                // [enabled] and returns, so releasing the recorded dates stays the last word.
                bindings.values.toList().forEach { it.restoreNow() }
            }
        }
        DebugLog.i("LockscreenDate", "settings applied enabled=" + enabled + " hosts=" + roots.size)
    }

    override fun onHook() {
        if (!isMainProcess) return
        enabled = settingHideLockscreenDate
        // The contract is resolved and the host hook installed regardless of the switch: an
        // accepted change reaches the living clock through [refreshSettings], and a generation
        // that starts disabled still needs [bind] and the root registry for the first enable.
        // The hiding policy itself stays behind [enabled] inside every pass.
        runCatching {
            val container = classLoader.loadClass("com.android.keyguard.clock.KeyguardClockContainer")
            val controller = classLoader.loadClass("com.miui.clock.MiuiClockController")
            val clock = classLoader.loadClass("com.miui.clock.MiuiClockController\$IClockView")
            val role = classLoader.loadClass("com.miui.clock.module.ClockViewType")
            val controllers = listOf("mMiuiClockController", "mMiuiSecondaryClockController")
                .map { HostAccess.requireDeclaredField(container, it, accessible = true) }
            require(controllers.all { it.type == controller })
            val activeClock = HostAccess.requireDeclaredField(controller, "mClockView", accessible = true)
            require(activeClock.type == clock)
            val getView = HostAccess.requirePublicMethod(clock, "getIClockView", role, accessible = false)
            require(View::class.java.isAssignableFrom(getView.returnType))
            val dateRoles = listOf("DATE", "WEEK", "FULL_DATE", "FULL_WEEK", "FULL_DATE_WEEK", "NOTIFICATION_DATE")
                .mapNotNull { name -> runCatching { HostAccess.requirePublicField(role, name, accessible = false).get(null) }.getOrNull() }
            require(dateRoles.isNotEmpty())
            // New clock styles expose their configurable first line as TEXT_AREA, even when
            // that line renders a date. Its native content type distinguishes it from weather,
            // health, lunar-only, and user text without inspecting localized display strings.
            val contentType = runCatching {
                val textArea = classLoader.loadClass("com.miui.clock.classic.ClassicTextAreaView")
                require(TextView::class.java.isAssignableFrom(textArea))
                HostAccess.requireDeclaredField(textArea, "mCurrentLineType", accessible = true).apply {
                    require(type == Int::class.javaPrimitiveType)
                }
            }.getOrNull()
            val textAreaRole = runCatching { HostAccess.requirePublicField(role, "TEXT_AREA", accessible = false).get(null) }.getOrNull()
            bind = bind@{ root ->
                if (!enabled || bindings.containsKey(root) || !root.isAttachedToWindow) return@bind
                val binding = Binding(root, controllers, activeClock, getView, dateRoles, contentType, textAreaRole)
                bindings[root] = binding
                binding.attach()
                binding.onPreDraw()
            }
            // Registries run even while the switch is off: the host's own attachment callback is
            // the only place that rewrites `enabled` from the committed value, so a generation
            // that starts disabled still classifies the living clock on its next attach.
            bindExisting = bind@{ root ->
                if (root.isAttachedToWindow) roots[root] = true
                enabled = settingHideLockscreenDate
                bind?.invoke(root)
            }
            val attach = HostAccess.requireDeclaredMethod(container, "onAttachedToWindow", accessible = false)
            attach.hook {
                after { param ->
                    val root = param.thisObject as? ViewGroup ?: return@after
                    runCatching { bindExisting?.invoke(root) }
                        .onFailure { DebugLog.hookFailed("LockscreenDate", "bind active clock", it) }
                }
            }
            DebugLog.hookRegistered("LockscreenDate", "KeyguardClockContainer#onAttachedToWindow")
            if (contentType != null && textAreaRole != null) {
                installDepthVisibilityHook(activeClock)
            }
        }.onFailure { DebugLog.hookFailed("LockscreenDate", "resolve clock date contract", it) }
    }

    /**
     * `updateDepthContentVisibility()` is the only writer of an all-in-one clock's TEXT_AREA
     * visibility. Its callers (`setAllInOneClockRectParams` on every notification/AOD rect update,
     * `setClockStyleInfo`) can run inside another pre-draw pass after ours, so the date is
     * reasserted at the writer itself. The minute clock lives in the panel's secondary
     * FrameLayout, outside `KeyguardClockContainer`; bindings are matched by their controllers.
     */
    private fun installDepthVisibilityHook(activeClock: Field) {
        listOf("AllInOneHourClock", "AllInOneMinuteClock").forEach { name ->
            HookFailurePolicy.open("LockscreenDate", "resolve $name depth visibility", Unit) {
                val clock = classLoader.loadClass("com.miui.clock.allInOne.$name")
                require(activeClock.type.isAssignableFrom(clock) && ViewGroup::class.java.isAssignableFrom(clock))
                val writer = HostAccess.requireDeclaredMethod(clock, "updateDepthContentVisibility", accessible = false)
                require(writer.returnType == Void.TYPE)
                writer.hook("LockscreenDate#${name}Depth") {
                    after { param ->
                        if (!enabled || param.throwable != null) return@after
                        val view = param.thisObject as? ViewGroup ?: return@after
                        bindings.values.toList().forEach { it.onDepthVisibilityWritten(view) }
                    }
                }
            }
        }
    }

    private class Binding(
        rootView: ViewGroup,
        private val controllers: List<Field>,
        private val activeClock: Field,
        private val getView: Method,
        private val dateRoles: List<Any>,
        private val contentType: Field?,
        private val textAreaRole: Any?
    ) : ViewTreeObserver.OnPreDrawListener, ViewTreeObserver.OnGlobalLayoutListener,
        View.OnAttachStateChangeListener {
        val root = WeakReference(rootView)
        private val originals = WeakHashMap<View, Int>()
        private var boundClocks = emptyList<WeakReference<ViewGroup>>()
        private var boundDates = emptyList<WeakReference<View>>()
        private var boundTextAreas = emptyList<WeakReference<TextView>>()
        private var dirty = true
        private var failed = false

        fun attach() {
            root.get()?.let {
                it.addOnAttachStateChangeListener(this)
                it.viewTreeObserver.addOnPreDrawListener(this)
                it.viewTreeObserver.addOnGlobalLayoutListener(this)
            }
        }

        override fun onPreDraw(): Boolean {
            val host = root.get() ?: return true
            if (failed || !enabled) return true
            runCatching {
                val clocks = controllers.mapNotNull { field ->
                    field.get(host)?.let { activeClock.get(it) as? ViewGroup }
                }
                if (dirty || clocks.size != boundClocks.size ||
                    clocks.indices.any { clocks[it] !== boundClocks[it].get() }
                ) {
                    boundDates = resolveDates(clocks).map { WeakReference(it) }
                    boundTextAreas = resolveTextAreas(clocks).map { WeakReference(it) }
                    if (clocks.indices.any { it >= boundClocks.size || clocks[it] !== boundClocks[it].get() }) {
                        DebugLog.i(
                            "LockscreenDate",
                            "clock binding: classes=${clocks.map { it.javaClass.name }} " +
                                "dateViews=${boundDates.size} typedTextAreas=${boundTextAreas.size}"
                        )
                    }
                    boundClocks = clocks.map { WeakReference(it) }
                    dirty = false
                }
                val dates = boundDates.mapNotNull { it.get() }.toMutableSet()
                // Check every draw: a retained TEXT_AREA can switch from date to weather
                // without rebuilding its clock. Restore it as soon as it changes meaning.
                boundTextAreas.mapNotNull { it.get() }.forEach { area ->
                    if (dateLineType(area) != null) dates += area
                }
                originals.keys.toList().filter { it !in dates }.forEach { view ->
                    originals.remove(view)?.let { visibility ->
                        if (view.isGone) view.visibility = visibility
                    }
                }
                dates.forEach(::hide)
            }.onFailure {
                failed = true
                restore()
                DebugLog.hookFailed("LockscreenDate", "apply active clock dates", it)
            }
            return true
        }

        private fun resolveDates(clocks: List<ViewGroup>): Set<View> {
            val dates = linkedSetOf<View>()
            clocks.forEach { clock ->
                dateRoles.forEach { role ->
                    val date = getView.invoke(clock, role) as? View
                    // Legacy IClockView implementations return the whole clock for every role.
                    // Only accept a TextView inside this active clock, never a mixed subtree.
                    if (date is TextView && isInside(date, clock)) dates += date
                }
                // Legacy clocks do not expose semantic date roles. IDs are resolved in the
                // active clock's own resources, preserving the separate lunar/owner labels.
                listOf("current_date", "current_week", "current_week_rote", "local_date", "resident_date")
                    .forEach { name ->
                        val id = ResourceLookup.identifier(clock.resources, name, "id", "com.android.systemui")
                        if (id != 0) (clock.findViewById<View>(id) as? TextView)?.let { dates += it }
                    }
            }
            return dates
        }

        override fun onGlobalLayout() { dirty = true }

        fun onDepthVisibilityWritten(clock: ViewGroup) {
            val host = root.get() ?: return
            if (failed || controllers.none { it.get(host)?.let(activeClock::get) === clock }) return
            val area = resolveTextArea(clock) ?: return
            // The hour and minute depth writers explicitly set the text area's visibility in
            // every branch. This replaces the previous baseline even if the host chose GONE.
            originals.remove(area)
            val type = dateLineType(area) ?: return
            if (!area.isGone) {
                hide(area)
                DebugLog.d("LockscreenDate") { "hid ${clock.javaClass.simpleName} TEXT_AREA type=$type after depth write" }
            }
        }

        private fun hide(view: View) {
            if (!view.isGone) {
                originals[view] = view.visibility
                view.visibility = View.GONE
            }
        }

        private fun dateLineType(area: TextView): Int? =
            contentType?.getInt(area)?.takeIf { it == 11 || it == 100 || it == 103 }

        private fun resolveTextAreas(clocks: List<ViewGroup>): List<TextView> = clocks.mapNotNull(::resolveTextArea)

        private fun resolveTextArea(clock: ViewGroup): TextView? {
            val field = contentType ?: return null
            val role = textAreaRole ?: return null
            val area = getView.invoke(clock, role) as? TextView
            return area?.takeIf { field.declaringClass.isInstance(it) && isInside(it, clock) }
        }

        private fun isInside(view: View, clock: View): Boolean {
            var parent = view.parent
            while (parent is View) {
                if (parent === clock) return true
                parent = parent.parent
            }
            return false
        }

        private fun restore() {
            originals.entries.toList().forEach { (view, visibility) ->
                runCatching {
                    if (view.isGone) view.visibility = visibility
                }.onFailure { DebugLog.hookFailed("LockscreenDate", "restore date visibility", it) }
            }
            originals.clear()
        }

        /** Disable path: restore once immediately so no further frame paints hidden dates. */
        fun restoreNow() {
            dirty = true
            restore()
            onPreDraw()
        }

        fun dispose() {
            root.get()?.let {
                if (it.viewTreeObserver.isAlive) it.viewTreeObserver.removeOnPreDrawListener(this)
                if (it.viewTreeObserver.isAlive) it.viewTreeObserver.removeOnGlobalLayoutListener(this)
                it.removeOnAttachStateChangeListener(this)
            }
            restore()
        }

        override fun onViewAttachedToWindow(view: View) = Unit

        override fun onViewDetachedFromWindow(view: View) {
            dispose()
            bindings.remove(view)
        }
    }
}
