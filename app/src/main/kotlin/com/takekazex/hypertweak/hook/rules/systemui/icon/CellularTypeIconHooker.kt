package com.takekazex.hypertweak.hook.rules.systemui.icon

import com.takekazex.hypertweak.hook.base.HostSelect
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.util.SparseArray
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.CellularTypeNames
import com.takekazex.hypertweak.settings.contract.IconSettingsKeys
import com.takekazex.hypertweak.settings.contract.StackedSpacing
import com.takekazex.hypertweak.settings.contract.IconSettingsPreferencePolicy
import com.takekazex.hypertweak.settings.contract.MobileTypeLabelStyle
import com.takekazex.hypertweak.settings.contract.SmallMobileTypeLabel
import com.takekazex.hypertweak.util.ignoreFailure
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.platform.ResourceLookup
import java.lang.reflect.Field
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap
import kotlin.math.ceil

/**
 * Cellular type display, ported from Hyper Helper's `CellularTypeIcon` (OS4_ADAPTATION_PLAN.md
 * T4a). The operator config hook preserves the original 15-entry mapping contract; the binder
 * hook covers native cellular layout, while the native drawable and single-label paths handle their
 * own 5GA suffix formatting.
 */
internal object CellularTypeIconHooker : IconRenderer() {
    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingIconCellularTypeSingle by hookSetting(false) { Preferences.iconConfig().separateCellularType }
    // The stacked bars replace the signal half of the native row, so there is nothing to order
    // the label against inside it; IconSlotPolicy places the stacked slot before or after `mobile`.
    private val settingTypeOrder by hookSetting(0) {
        val config = Preferences.iconConfig()
        if (config.hasStackedSignal) 0
        else config.cellular.cellularTypeOrder
    }
    private val settingIconCellularTypeCustom by hookSetting(false) {
        Preferences.iconConfig().boolean(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_CUSTOM)
    }
    private val settingIconCellularTypeCustomVal by hookSetting("") {
        Preferences.iconConfig().string(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_CUSTOM_VAL)
    }
    private val settingIconCellularTypeSmall5ga by hookSetting(false) {
        Preferences.iconConfig().boolean(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_SMALL_5GA)
    }

    private val settingTypeMarginStart by hookSetting(StackedSpacing.DEFAULT_TYPE_MARGIN_DP) {
        Preferences.iconConfig().cellular.typeMarginStart
    }
    private val settingTypeMarginEnd by hookSetting(StackedSpacing.DEFAULT_TYPE_MARGIN_DP) {
        Preferences.iconConfig().cellular.typeMarginEnd
    }

    private val typography = NativeMobileTypeTypography(this)
    private val margins = NativeTypeMargins(this)
    init { generationCleanup { HostAccess.onMain { typography.retire(); margins.retire() } } }
    init {
        hostRecovery(HostRecoveryPhase.SOURCES, icons = true) {
            it.component?.let(::recoverOperatorConfig)
            typography.recover(it.views)
            margins.recover(it.views)
        }
        hostRecovery(HostRecoveryPhase.ICONS, icons = true) {
            if (orderMode != 0) it.views.filterIsInstance<ViewGroup>()
                .filter { view -> view.javaClass.name == MOBILE_VIEW_CLASS }
                .forEach(::applyTypeOrder)
            remeasureBoundTypes(it.views)
        }
    }

    private const val TAG = "IconTuner"
    private const val POLICY_CLASS = "com.android.systemui.MiuiOperatorCustomizedPolicy"
    private const val CONFIG_CLASS = "com.miui.interfaces.IOperatorCustomizedPolicy\$OperatorConfig"
    private const val DRAWABLE_CLASS = "com.miui.systemui.statusbar.views.MobileTypeDrawable"
    private const val BINDER_CLASS = "com.android.systemui.statusbar.pipeline.mobile.ui.binder.MiuiMobileIconBinder"

    private const val MOBILE_VIEW_CLASS = "com.android.systemui.statusbar.pipeline.mobile.ui.view.ModernStatusBarMobileView"
    private val typeOrder = generationMainResource(NativeSeparateTypeOrder()) { it.retire() }

    private var forceSingle by generationState { false }
    private var orderMode by generationState { 0 }
    private var customNames: List<String?>? by generationState { null }
    private var useCustom by generationState { false }
    private var small5GaEnabled by generationState { false }
    private var mobileTypeSingleViewId by generationState { 0 }

    private val modifiedDrawables = generationMainResource(Collections.synchronizedMap(WeakHashMap<Any, Boolean>())) { it.clear() }

    private val nativeDrawStates = ThreadLocal.withInitial {
        IdentityHashMap<Any, NativeDrawState>()
    }
    private val nativeSmallSuffixPaint = ThreadLocal.withInitial {
        Paint(Paint.ANTI_ALIAS_FLAG)
    }

    private data class NativeDrawState(
        val originalLabel: String,
        val parts: SmallMobileTypeLabel
    )

    private data class NativeDrawableFields(
        val label: Field,
        val mainPaint: Field,
        val width: Field,
        val height: Field,
        val extraWidth: Field,
        val doublePlus: Field
    )

    override fun onPrepareHotReload() {

        HostAccess.onMain {
            typography.retire()
            margins.retire()
            val drawables = synchronized(modifiedDrawables) {
                modifiedDrawables.keys.toList().also { modifiedDrawables.clear() }
            }
            drawables.forEach { drawable -> findMethod(drawable.javaClass, "measure", 0)?.invoke(drawable) }
            nativeDrawStates.remove()
            nativeSmallSuffixPaint.remove()
        }
    }

    override fun onHook() {
        forceSingle = settingIconCellularTypeSingle
        orderMode = settingTypeOrder
        useCustom = settingIconCellularTypeCustom
        customNames = CellularTypeNames.parse(settingIconCellularTypeCustomVal)
        small5GaEnabled = settingIconCellularTypeSmall5ga

        typography.install()
        margins.install(StackedSpacing.typeMargin(settingTypeMarginStart), StackedSpacing.typeMargin(settingTypeMarginEnd))
        val configEnabled = forceSingle || useCustom
        if (!configEnabled && orderMode == 0 && !small5GaEnabled) {
            DebugLog.hookSkippedDebug(TAG, "CellularTypeIcon", "disabled")
            return
        }
        if (configEnabled) hookOperatorConfig()
        if (orderMode != 0) hookTypeOrder()
        if (small5GaEnabled) {
            hookSmall5GaTextView()
            hookSmall5GaDrawable()
        }
        DebugLog.hookRegistered(
            TAG,
            "CellularType: single=$forceSingle order=$orderMode small5GA=$small5GaEnabled"
        )
    }

    /** Styles the separate single-SIM label, scoped to the host's mobile_type_single view id. */
    private fun hookSmall5GaTextView() {
        val setText = runCatching {
            HostAccess.requirePublicMethod(TextView::class.java,
                "setText",
                CharSequence::class.java,
                TextView.BufferType::class.java, accessible = false)
        }.getOrElse {
            DebugLog.hookSkipped(TAG, "TextView#setText(CharSequence,BufferType)", "method not found")
            return
        }
        setText.observe {
            before { param ->
                runCatching {
                    if (!small5GaEnabled) return@runCatching
                    val view = param.thisObject as? TextView ?: return@runCatching
                    val viewId = resolveSingleTypeViewId(view)
                    if (viewId == 0 || view.id != viewId) return@runCatching
                    val label = param.args.getOrNull(0) as? CharSequence ?: return@runCatching
                    val parts = MobileTypeLabelStyle.small5GaParts(label.toString())
                        ?: return@runCatching
                    val styled = SpannableString(parts.baseText + parts.suffixText)
                    styled.setSpan(
                        RelativeSizeSpan(MobileTypeLabelStyle.SMALL_5GA_SUFFIX_SCALE),
                        parts.baseText.length,
                        parts.baseText.length + parts.suffixText.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    param.args[0] = styled
                }.onFailure { DebugLog.w(TAG, "single 5GA label styling failed", it) }
            }
        }
    }

    /**
     * Re-runs the bound type label and drawable through the current hooks. The 5GA styling is
     * applied when the host sets the label or measures the drawable, so after this hooker is
     * reinstalled on its own the living icons would otherwise keep the previous styling until the
     * next network type change.
     */
    private fun remeasureBoundTypes(views: List<View>) {
        views.forEach { view ->
            runCatching {
                when {
                    view is TextView && view.id != 0 && view.id == resolveSingleTypeViewId(view) -> {
                        view.text?.toString()?.let(view::setText)
                    }
                    view is ImageView && view.drawable?.javaClass?.name == DRAWABLE_CLASS -> {
                        val drawable = view.drawable
                        findMethod(drawable.javaClass, "measure", 0)?.invoke(drawable)
                        view.requestLayout()
                        view.invalidate()
                    }
                }
            }.onFailure { DebugLog.w(TAG, "bound type remeasure failed", it) }
        }
    }

    private fun resolveSingleTypeViewId(view: TextView): Int {
        mobileTypeSingleViewId.takeIf { it != 0 }?.let { return it }
        val id = runCatching {
            ResourceLookup.identifier(view.resources, "mobile_type_single", "id", "com.android.systemui")
        }.getOrDefault(0)
        if (id != 0) mobileTypeSingleViewId = id
        return id
    }

    /** Splits the native drawable label during draw and adjusts its intrinsic width after measure. */
    private fun hookSmall5GaDrawable() {
        val drawableClass = DRAWABLE_CLASS.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, DRAWABLE_CLASS, "class not found")
            return
        }
        fun requiredField(name: String): Field? = hierarchyField(drawableClass, name).also {
            if (it == null) DebugLog.hookSkipped(TAG, "$DRAWABLE_CLASS#$name", "field not found")
        }
        val fields = NativeDrawableFields(
            label = requiredField("mMobileType") ?: return,
            mainPaint = requiredField("mMobileTypeTextPaint") ?: return,
            width = requiredField("mWidth") ?: return,
            height = requiredField("mHeight") ?: return,
            extraWidth = requiredField("mExtraWidth") ?: return,
            doublePlus = requiredField("mShowMobileTypeDoublePlus") ?: return
        )
        val measure = HostSelect.method(drawableClass) { name("measure"); paramCount(0) }
        val draw = HostSelect.method(drawableClass) { name("draw"); paramCount(1) }
        if (measure == null || draw == null) {
            DebugLog.hookSkipped(TAG, DRAWABLE_CLASS, "measure/draw methods not found")
            return
        }
        measure.observe {
            after { param ->
                runCatching {
                    if (small5GaEnabled) applySmall5GaMetrics(param.thisObject, fields)
                }.onFailure { DebugLog.w(TAG, "native 5GA measurement update failed", it) }
            }
        }
        draw.observe {
            before { param ->
                runCatching {
                    if (!small5GaEnabled) return@runCatching
                    val target = param.thisObject
                    val raw = fields.label.get(target) as? String ?: return@runCatching
                    val parts = MobileTypeLabelStyle.small5GaParts(raw) ?: return@runCatching
                    if (fields.doublePlus.getBoolean(target)) return@runCatching
                    fields.label.set(target, parts.baseText)
                    nativeDrawStateMap()[target] = NativeDrawState(raw, parts)
                }.onFailure { DebugLog.w(TAG, "native 5GA draw preparation failed", it) }
            }
            after { param ->
                val target = param.thisObject
                val state = nativeDrawStateMap().remove(target) ?: return@after
                runCatching {
                    fields.label.set(target, state.originalLabel)
                    val canvas = param.args.getOrNull(0) as? Canvas ?: return@runCatching
                    val mainPaint = fields.mainPaint.get(target) as? Paint ?: return@runCatching
                    val suffix = prepareNativeSmallSuffixPaint(mainPaint)
                    canvas.drawText(
                        state.parts.suffixText,
                        fields.width.getInt(target).toFloat(),
                        fields.height.getInt(target).toFloat(),
                        suffix
                    )
                }.onFailure { DebugLog.w(TAG, "native 5GA suffix draw failed", it) }
            }
        }
    }

    private fun applySmall5GaMetrics(target: Any, fields: NativeDrawableFields) {
        synchronized(modifiedDrawables) {
            if (!small5GaEnabled) return
            val raw = fields.label.get(target) as? String ?: return
            val parts = MobileTypeLabelStyle.small5GaParts(raw) ?: return
            if (fields.doublePlus.getBoolean(target)) return
            modifiedDrawables[target] = true
            val mainPaint = fields.mainPaint.get(target) as? Paint ?: return
            val suffix = prepareNativeSmallSuffixPaint(mainPaint)
            val bounds = Rect()
            mainPaint.getTextBounds(parts.baseText, 0, parts.baseText.length, bounds)
            fields.width.setInt(target, ceil(mainPaint.measureText(parts.baseText).toDouble()).toInt())
            fields.height.setInt(target, bounds.height() + bounds.bottom)
            fields.extraWidth.setInt(
                target,
                ceil(suffix.measureText(parts.suffixText).toDouble()).toInt()
            )
            (target as? Drawable)?.invalidateSelf()
        }
    }

    private fun prepareNativeSmallSuffixPaint(mainPaint: Paint): Paint =
        currentNativeSmallSuffixPaint().apply {
            // A is part of the type label, not the native ++ decoration. Copy the current
            // label paint on every measure/draw so its typeface (including variation axes),
            // weight, scale, skew and colour stay in step with 5G after host font updates.
            // Keep the host paints untouched, including the separate native ++ styling.
            set(mainPaint)
            textSize = mainPaint.textSize * MobileTypeLabelStyle.SMALL_5GA_SUFFIX_SCALE
        }

    private fun nativeDrawStateMap(): IdentityHashMap<Any, NativeDrawState> =
        nativeDrawStates.get() ?: IdentityHashMap<Any, NativeDrawState>().also(nativeDrawStates::set)

    private fun currentNativeSmallSuffixPaint(): Paint =
        nativeSmallSuffixPaint.get() ?: Paint(Paint.ANTI_ALIAS_FLAG).also(nativeSmallSuffixPaint::set)

    private fun hookOperatorConfig() {
        val policyClass = POLICY_CLASS.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, POLICY_CLASS, "class not found")
            return
        }
        val configClass = CONFIG_CLASS.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, CONFIG_CLASS, "class not found")
            return
        }
        val singleField = hierarchyField(configClass, "showMobileDataTypeSingle")
            ?.takeIf { it.type == Boolean::class.javaPrimitiveType }
        val nameField = hierarchyField(configClass, "mobileTypeName")
        if (forceSingle && singleField == null) {
            DebugLog.hookSkipped(TAG, CONFIG_CLASS, "separate type field not found")
        }
        if (singleField == null && nameField == null) return
        val method = HostAccess.method(policyClass, "getMiuiOperatorConfig", Int::class.javaPrimitiveType!!)
            ?.takeIf { it.returnType == configClass } ?: run {
            DebugLog.hookSkipped(TAG, "$POLICY_CLASS#getMiuiOperatorConfig", "method not found")
            return
        }
        deoptimize(method)
        method.observe {
            after { param ->
                val config = param.result ?: return@after
                if (!configClass.isInstance(config)) return@after
                if (forceSingle && singleField != null) {
                    runCatching { singleField.setBoolean(config, true) }
                        .onFailure { DebugLog.w(TAG, "showMobileDataTypeSingle write failed", it) }
                }
                val overrides = customNames
                if (useCustom && nameField != null && overrides != null) {
                    // Overrides land on the host's own table, so unset types keep their stock
                    // (or operator) text. An unexpected table shape leaves the host untouched.
                    runCatching {
                        val host = nameField.get(config) as? List<*> ?: return@runCatching
                        val names = CellularTypeNames.apply(host, overrides) ?: run {
                            DebugLog.d(TAG, "mobileTypeName shape rejected: size=${host.size}")
                            return@runCatching
                        }
                        nameField.set(config, names)
                    }.onFailure { DebugLog.w(TAG, "mobileTypeName write failed", it) }
                }
            }
        }
        DebugLog.hookRegistered(TAG, "native network type operator config")
    }

    internal fun recoverOperatorConfig(component: Any) {
        val policy = HostAccess.provider(component, "miuiOperatorCustomizedPolicyProvider") ?: return
        val method = HostAccess.method(policy, "getMiuiOperatorConfig", Int::class.javaPrimitiveType!!) ?: return
        val flows = HostAccess.read(policy, "configFlows") as? Map<*, *> ?: return
        @Suppress("UNCHECKED_CAST")
        val configs = HostAccess.read(policy, "mOperatorConfigs") as? SparseArray<Any>
        flows.entries.toList().forEach { (slot, flow) ->
            val id = (slot as? Number)?.toInt() ?: return@forEach
            val config = method.invoke(policy, id) ?: return@forEach
            configs?.put(id, config)
            if (flow != null) IconTunerFlows.setFlowValue(flow, config)
        }
    }

    private fun hookTypeOrder() {
        val binderClass = BINDER_CLASS.toClassOrNull() ?: run { DebugLog.hookSkipped("CellularTypeIconHooker", "$BINDER_CLASS", "not found on host"); return }
        val bind = binderClass.declaredMethods.singleOrNull { method ->
            method.name == "bind" && method.parameterTypes.map { it.name } == listOf(
                ViewGroup::class.java.name,
                "com.android.systemui.statusbar.pipeline.mobile.ui.viewmodel.LocationBasedMobileViewModel",
                "com.android.systemui.statusbar.pipeline.mobile.ui.viewmodel.MiuiMobileIconViewModel",
                "com.android.systemui.statusbar.pipeline.mobile.ui.MobileViewLogger"
            )
        } ?: run {
            DebugLog.hookSkipped(TAG, "$BINDER_CLASS#bind", "mobile layout binding signature not found")
            return
        }
        bind.observe {
            after { param ->
                (param.args.firstOrNull() as? ViewGroup)?.let(::applyTypeOrder)
            }
        }
    }

    internal fun onTypeOrderContainerLayout(container: ViewGroup, ensureUnclipped: (ViewGroup) -> Unit) {
        if (orderMode == 0) return
        runCatching { typeOrder.onContainerLayout(container, orderMode, ensureUnclipped) }
            .onFailure { DebugLog.w(TAG, "separate type container binding failed", it) }
    }

    private fun applyTypeOrder(root: ViewGroup) {
        if (root.javaClass.name != MOBILE_VIEW_CLASS) return
        runCatching {
            val signal = findView(root, "mobile_signal_container") ?: return
            val text = findView(root, "mobile_type_single") as? TextView ?: return
            typeOrder.bind(root, signal, text, orderMode)
        }.onFailure { DebugLog.w(TAG, "separate type order update failed", it) }
    }

    private fun findView(root: ViewGroup, name: String): View? {
        val id = ResourceLookup.identifier(root.resources, name, "id", "com.android.systemui")
        return id.takeIf { it != 0 }?.let(root::findViewById)
    }

    private fun findMethod(type: Class<*>, name: String, count: Int) =
        type.declaredMethods.firstOrNull { it.name == name && it.parameterTypes.size == count }

    private fun hierarchyField(clazz: Class<*>, name: String): Field? {
        var current: Class<*>? = clazz
        while (current != null) {
            ignoreFailure {
                return HostAccess.requireDeclaredField(current, name, accessible = true)
            }
            current = current.superclass
        }
        return null
    }
}
