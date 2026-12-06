package com.takekazex.hypertweak.hook.rules.systemui.icon

import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.settings.contract.ControlCenterPrivacyPolicy

import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.util.ignoreFailure

import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.util.WeakHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import com.takekazex.hypertweak.util.platform.ResourceLookup

/** Control-center-only date policy and compact carrier/battery constraints. */
internal object ControlCenterHeaderHooker : IconRenderer() {
    override val hostCallbackOrder = 30
    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingCcHideDate by hookSetting(false) { Preferences.iconConfig().boolean(SystemUiSettingsKeys.KEY_CC_HIDE_DATE) }
    private val settingCcCarrierTwoLine by hookSetting(false) { Preferences.iconConfig().boolean(SystemUiSettingsKeys.KEY_CC_CARRIER_TWO_LINE) }
    private val settingCcCarrierLeft by hookSetting(false) { Preferences.iconConfig().boolean(SystemUiSettingsKeys.KEY_CC_CARRIER_LEFT) }
    private val settingCcPrivacyEnabled by hookSetting(false) { Preferences.iconConfig().boolean(SystemUiSettingsKeys.KEY_CC_PRIVACY_ENABLED) }
    private val settingCcPrivacyCenter by hookSetting(true) { Preferences.iconConfig().boolean(SystemUiSettingsKeys.KEY_CC_PRIVACY_CENTER) }
    private val settingCcPrivacyOffset by hookSetting(ControlCenterPrivacyPolicy.DEFAULT_OFFSET) {
        Preferences.iconConfig().int(SystemUiSettingsKeys.KEY_CC_PRIVACY_OFFSET)
    }

    init {
        hostRecovery(HostRecoveryPhase.ICONS, icons = true) {
            recoverExistingViews(it.views)
        }
    }

    private const val TAG = "IconTuner"
    private const val CONTROLLER_CLASS =
        "com.android.systemui.controlcenter.shade.ControlCenterHeaderController"
    private const val CLOCK_CLASS = "com.android.systemui.statusbar.views.MiuiClock"
    private const val DATE_CLASS = "com.android.systemui.controlcenter.phone.widget.ControlCenterDateView"
    private const val PARENT_ID = 0
    private const val UNSET = -1
    private val main = Handler(Looper.getMainLooper())
    private val dates = generationMainResource(WeakHashMap<View, DateState>()) { it.clear() }
    private val layouts = generationMainResource(WeakHashMap<View, LayoutState>()) { it.clear() }
    private class ResourceIds(resources: Resources) {
        val configuration = Configuration(resources.configuration)
        val values = HashMap<String, Int>()
    }
    private val resourceIds = generationMainResource(WeakHashMap<Resources, ResourceIds>()) { it.clear() }
    private val compactHeaders = generationMainResource(WeakHashMap<ViewGroup, WeakSiblings<View>>()) { it.clear() }
    private val compactPrivacy = generationMainResource(WeakHashMap<ViewGroup, WeakReference<View>>()) { it.clear() }
    private val compactCarrierVisibility = generationMainResource(WeakHashMap<ViewGroup, Int>()) { it.clear() }

    private var carrierLeft by generationState { false }
    private var hideDate by generationState { false }
    private var privacyEnabled by generationState { false }
    private var privacyCentered by generationState { true }
    private var privacyOffset by generationState { ControlCenterPrivacyPolicy.DEFAULT_OFFSET }

    /** Configured visibility is retained across rotation. */
    fun twoLineConfigured(): Boolean =
        settingCcHideDate &&
            settingCcCarrierTwoLine

    fun secondRowStatusIconsEnabled(context: Context): Boolean =
        twoLineConfigured() && supportsCompactLayout(context)

    private class DateState(var policy: Int, val visibility: Int)
    private class LayoutState(view: View) {
        val params = LinkedHashMap<String, Int>()
        val gravity = (view as? LinearLayout)?.gravity
    }

    override fun onPrepareHotReload() {
        val restore = {
            dates.forEach { (date, state) ->
                ignoreFailure {
                    field(date.javaClass, "mPolicyVisibility")?.setInt(date, state.policy)
                    date.visibility = state.visibility
                }
            }
            dates.clear()
            layouts.keys.toList().forEach(::restoreLayout)
            compactCarrierVisibility.toList().forEach { (carrier, visibility) ->
                ignoreFailure { carrier.visibility = visibility }
            }
            compactCarrierVisibility.clear()
            compactHeaders.clear()
            compactPrivacy.clear()
            resourceIds.clear()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) restore() else {
            val latch = CountDownLatch(1)
            main.post { try { restore() } finally { latch.countDown() } }
            check(latch.await(5, TimeUnit.SECONDS)) { "carrier header cleanup timed out" }
        }
    }

    // Both header options off is a legitimate no-hook state; the policy fields above still refresh.
    override val expectsHooks: Boolean get() = carrierLeft || hideDate

    override fun onHook() {
        carrierLeft = settingCcCarrierLeft
        hideDate = settingCcHideDate
        // Read the same placement policy before carrier recovery runs. This does not depend on
        // whether the replacement privacy hook has already attached or recovered its old views.
        privacyEnabled = settingCcPrivacyEnabled
        privacyCentered = settingCcPrivacyCenter
        privacyOffset = settingCcPrivacyOffset.coerceIn(-16, 24)
        if (!carrierLeft && !hideDate) return
        val controller = CONTROLLER_CLASS.toClassOrNull() ?: run { DebugLog.hookSkipped("ControlCenterHeaderHooker", "$CONTROLLER_CLASS", "not found on host"); return }
        // Lifecycle hooks also cover compiled callers that inline the small visibility helpers.
        listOf("updateConstraint", "updateDateVisibility", "updateCarrierAndPrivacyVisible",
            "onInit", "onConfigChanged", "onScreenLayoutSizeChanged", "updateDimens").forEach { name ->
            controller.declaredMethods.filter { it.name == name }.forEach { method ->
                deoptimize(method)
                method.observe { after { param -> guarded {
                    val owner = param.thisObject
                    if (name == "updateConstraint") {
                        (read(owner, "carrierLayout") as? View)?.let(layouts::remove)
                        (read(owner, "controlCenterStatusBar") as? View)?.let(layouts::remove)
                        (read(owner, "fakeStatusBar") as? View)?.let(layouts::remove)
                    }
                    (read(owner, "dateView") as? View)?.let(::hideDateView)
                    (read(owner, "carrierLayout") as? ViewGroup)?.let { carrier ->
                        if (name == "updateConstraint") {
                            compactPrivacy[carrier]?.get()?.let(layouts::remove)
                        }
                        if (name == "updateCarrierAndPrivacyVisible") {
                            reapplyCompactCarrierVisibility(carrier)
                        }
                        updateCarrierLayout(carrier)
                    }
                    if (name == "onConfigChanged" || name == "onScreenLayoutSizeChanged" ||
                        name == "updateDimens") {
                        IconHostPorts.republish()
                    }
                } } }
            }
        }
        val combined = "com.android.systemui.controlcenter.shade.CombinedHeaderController".toClassOrNull()
        combined?.let { HostSelect.method(it) { name("updateControlCenterHeaderLayout"); noParams() } }?.let { method ->
            deoptimize(method)
            method.observe { after { param -> guarded {
                (read(param.thisObject, "controlCenterCarrierLayout") as? ViewGroup)
                    ?.let { updateCarrierLayout(it) }
            } } }
        }
        if (hideDate) hookClockPolicy()
        DebugLog.hookRegistered(TAG, "control-center header left=$carrierLeft hideDate=$hideDate")
    }

    internal fun recoverExistingViews(views: List<View>) {
        if (!carrierLeft && !hideDate) return
        views.forEach { view ->
            guarded {
                if (isDate(view)) hideDateView(view)
                if (view.javaClass.name == "com.android.systemui.controlcenter.shade.MiuiCarrierTextLayout") {
                    (view as? ViewGroup)?.let { updateCarrierLayout(it) }
                }
            }
        }
    }

    private fun hookClockPolicy() {
        val clock = CLOCK_CLASS.toClassOrNull() ?: run { DebugLog.hookSkipped("ControlCenterHeaderHooker", "$CLOCK_CLASS", "not found on host"); return }
        listOf("onAttachedToWindow", "updateClockVisibility").forEach { name ->
            HostSelect.method(clock) { name(name); noParams() }?.let { method ->
                deoptimize(method)
                method.observe { after { param -> guarded {
                    (param.thisObject as? View)?.let(::hideDateView)
                } } }
            }
        }
        HostSelect.method(clock) { name("setPolicyVisibility"); paramCount(1) }?.let { method ->
            deoptimize(method)
            method.observe {
                before { param -> guarded {
                    val date = param.thisObject as? View ?: return@guarded
                    if (!isDate(date)) return@guarded
                    val requested = param.args.getOrNull(0) as? Int ?: return@guarded
                    rememberDate(date)?.policy = requested
                    param.args[0] = View.GONE
                } }
                after { param -> guarded { (param.thisObject as? View)?.let(::hideDateView) } }
            }
        }
    }

    private fun isDate(view: View): Boolean = hideDate && view.javaClass.name == DATE_CLASS &&
        view.id != 0 && view.id == id(view, "normal_control_center_date_view")

    private fun rememberDate(view: View): DateState? {
        if (!isDate(view)) return null
        return dates.getOrPut(view) {
            DateState(field(view.javaClass, "mPolicyVisibility")?.getInt(view) ?: View.VISIBLE,
                view.visibility)
        }
    }

    private fun hideDateView(date: View) {
        rememberDate(date) ?: return
        field(date.javaClass, "mPolicyVisibility")?.setInt(date, View.GONE)
        if (date.visibility != View.GONE) date.visibility = View.GONE
    }

    /** The normal phone header uses the same two-row constraints in both orientations. */
    fun supportsCompactLayout(view: View): Boolean = supportsCompactLayout(view.context)

    fun supportsCompactLayout(context: Context): Boolean {
        val config = context.resources.configuration
        return TwoRowIconLayout.supportsPhoneHeader(config.screenWidthDp, config.screenHeightDp)
    }

    /** Re-shows the two-line carrier block after SystemUI hides it for a privacy prompt. */
    fun ensureCompactCarrierVisible(carrier: ViewGroup) {
        if (!IconHostPorts.carrier.owns(carrier) || !supportsCompactLayout(carrier)) return
        compactCarrierVisibility.putIfAbsent(carrier, carrier.visibility)
        if (carrier.visibility != View.VISIBLE) {
            carrier.visibility = View.VISIBLE
            carrier.requestLayout()
        }
    }

    /** Keep the last host-requested visibility for reversible cleanup across privacy changes. */
    private fun reapplyCompactCarrierVisibility(carrier: ViewGroup) {
        if (!IconHostPorts.carrier.owns(carrier) || !supportsCompactLayout(carrier)) {
            compactCarrierVisibility.remove(carrier)
            return
        }
        compactCarrierVisibility[carrier] = carrier.visibility
        if (carrier.visibility != View.VISIBLE) {
            carrier.visibility = View.VISIBLE
            carrier.requestLayout()
        }
    }

    /** Called after carrier measurement too, so the right cluster tracks the actual first row. */
    fun updateCarrierLayout(carrier: ViewGroup, geometryOnly: Boolean = false) = guarded {
        val parent = carrier.parent as? ViewGroup ?: return@guarded
        if (IconHostPorts.carrier.owns(carrier) && supportsCompactLayout(carrier)) {
            if (geometryOnly) {
                compactHeaders[carrier]?.first?.get()?.takeIf { it.parent === parent }?.let { status ->
                    changeTopMargin(status, IconHostPorts.carrier.firstCenter(carrier) - status.measuredHeight / 2)
                    return@guarded
                }
            }
            val statusId = id(carrier, "normal_control_center_status_bar")
            val status = parent.findViewById<View>(statusId) ?: return@guarded
            val fake = parent.findViewById<View>(id(carrier, "normal_fake_control_center_status_bar"))
            // Only an inline native privacy chip reserves first-row width. Independently placed
            // chips may be re-anchored during hot reload without moving the status row boundary.
            val privacyId = id(carrier, "normal_privacy_container")
            val privacy = parent.findViewById<View>(privacyId)
            val landscape = carrier.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val besidePrivacy = landscape && ControlCenterPrivacyPolicy.placement(
                privacyEnabled, landscape, privacyCentered, privacyOffset
            ) == ControlCenterPrivacyPolicy.Placement.NATIVE &&
                privacyId != 0 && privacy != null
            if (besidePrivacy) {
                compactPrivacy[carrier] = WeakReference(privacy)
                // The native wide ConstraintSet leaves this chip's horizontal position unset.
                // A GONE chip must still anchor at the right edge, not at its old/solver position.
                change(privacy, mapOf(
                    "startToStart" to UNSET, "startToEnd" to UNSET,
                    "endToStart" to UNSET, "endToEnd" to PARENT_ID
                ))
            } else {
                compactPrivacy.remove(carrier)?.get()?.let(::restoreLayout)
            }
            compactHeaders[carrier] = WeakSiblings(status, fake)
            // Keep the status/battery root at the first row: the battery belongs to the header's
            // first-row anchor. SlotMaskApplier splits only the statusIcons children against
            // the carrier block's two measured row centers, so ordinary icons can return to row 2
            // without dragging the battery or its MiuiStatusBatteryContainer with them.
            change(carrier, mapOf(
                "width" to 0, "height" to ViewGroup.LayoutParams.WRAP_CONTENT,
                "matchConstraintMaxWidth" to 0,
                "startToStart" to PARENT_ID, "startToEnd" to UNSET,
                "endToStart" to statusId, "endToEnd" to UNSET,
                "topToTop" to UNSET, "topToBottom" to UNSET,
                "bottomToTop" to UNSET, "bottomToBottom" to PARENT_ID,
                "bottomMargin" to 0
            ))
            change(status, mapOf(
                "width" to ViewGroup.LayoutParams.WRAP_CONTENT,
                "matchConstraintMaxWidth" to 0,
                "startToStart" to UNSET, "startToEnd" to UNSET,
                "endToStart" to if (besidePrivacy) privacyId else UNSET,
                "endToEnd" to if (besidePrivacy) UNSET else PARENT_ID,
                "topToTop" to carrier.id, "topToBottom" to UNSET,
                "bottomToTop" to UNSET, "bottomToBottom" to UNSET,
                "topMargin" to (IconHostPorts.carrier.firstCenter(carrier) -
                    status.measuredHeight / 2),
                "bottomMargin" to 0
            ))
            // The host applies the SAME Y translation to real and fake rows. Keeping the fake
            // anchored to the hidden date would leave the closing Duo below its HOME endpoint.
            fake?.let {
                change(it, mapOf(
                    "startToStart" to PARENT_ID, "startToEnd" to UNSET,
                    "endToStart" to if (besidePrivacy) privacyId else UNSET,
                    "endToEnd" to if (besidePrivacy) UNSET else PARENT_ID,
                    "topToTop" to statusId, "topToBottom" to UNSET,
                    "bottomToTop" to UNSET, "bottomToBottom" to statusId,
                    "topMargin" to 0, "bottomMargin" to 0
                ))
            }
            (carrier as? LinearLayout)?.let {
                if (it.gravity != (Gravity.START or Gravity.CENTER_VERTICAL))
                    it.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            }
        } else {
            releaseCarrier(carrier)
            if (carrierLeft) applyCarrierSide(carrier)
        }
    }

    /** Called after the host detach traversal, and before this block relinquishes ownership. */
    internal fun releaseCarrier(carrier: ViewGroup) {
        compactPrivacy.remove(carrier)?.get()?.let(::restoreLayout)
        compactHeaders.remove(carrier)?.let { header ->
            restoreLayout(carrier)
            header.first.get()?.let(::restoreLayout)
            header.second.get()?.let(::restoreLayout)
        }
        compactCarrierVisibility.remove(carrier)?.let { carrier.visibility = it }
    }

    private fun changeTopMargin(view: View, value: Int) {
        val params = view.layoutParams ?: return
        val f = field(params.javaClass, "topMargin") ?: return
        if (f.getInt(params) == value) return
        val state = layouts.getOrPut(view) { LayoutState(view) }
        state.params.putIfAbsent("topMargin", f.getInt(params))
        f.setInt(params, value)
        view.layoutParams = params
    }

    private fun applyCarrierSide(carrier: ViewGroup) {
        val params = carrier.layoutParams ?: return
        if (field(params.javaClass, "endToEnd")?.getInt(params) != PARENT_ID) return
        change(carrier, mapOf("endToEnd" to UNSET, "endToStart" to UNSET,
            "startToEnd" to UNSET, "startToStart" to PARENT_ID))
        (carrier as? LinearLayout)?.gravity = Gravity.START or Gravity.CENTER_VERTICAL
    }

    private fun change(view: View, values: Map<String, Int>) {
        val params = view.layoutParams ?: return
        val resolved = values.keys.associateWith { field(params.javaClass, it) }
        if (resolved.values.any { it == null }) return
        val state = layouts.getOrPut(view) { LayoutState(view) }
        var changed = false
        values.forEach { (name, value) ->
            val f = resolved.getValue(name)!!
            state.params.putIfAbsent(name, f.getInt(params))
            if (f.getInt(params) != value) { f.setInt(params, value); changed = true }
        }
        if (changed) view.layoutParams = params
    }

    private fun restoreLayout(view: View) {
        val state = layouts.remove(view) ?: return
        runCatching {
            val params = view.layoutParams ?: return@runCatching
            state.params.forEach { (name, value) -> field(params.javaClass, name)?.setInt(params, value) }
            view.layoutParams = params
            if (view is LinearLayout) state.gravity?.let { view.gravity = it }
        }.onFailure { DebugLog.w(TAG, "carrier header restore failed", it) }
    }

    private fun id(view: View, name: String): Int {
        val resources = view.resources
        val cached = resourceIds[resources]?.takeIf { it.configuration == resources.configuration }
            ?: ResourceIds(resources).also { resourceIds[resources] = it }
        return cached.values.getOrPut(name) { ResourceLookup.identifier(resources, name, "id", "com.android.systemui") }
    }

    private fun read(owner: Any, name: String): Any? = field(owner.javaClass, name)?.get(owner)

    private fun field(type: Class<*>, name: String): Field? = HostAccess.field(type, name)

    private inline fun guarded(action: () -> Unit) {
        runCatching(action).onFailure { DebugLog.w(TAG, "control-center header update failed", it) }
    }
}
