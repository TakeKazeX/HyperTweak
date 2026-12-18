package com.takekazex.hypertweak.hook.rules.systemui.controlcenter

import android.content.Context
import android.graphics.drawable.AnimatedVectorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.DynamicHooker
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.platform.ResourceLookup
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * Pure sizing policy for compact AOSP `AnimatedVectorDrawable` tiles in HyperOS Control Center.
 *
 * HyperOS `QSTileItemIconView.getProperIconSize` and `QSCardItemIconView.getProperDrawable` size
 * every `AnimatedVectorDrawable` to full `tileSize` (68dp / 71.5dp), assuming MIUI's 204dp
 * padded assets. AOSP's `qs_extra_dim_icon_on/off` wraps a tight 24dp vector (`vd_dim`), so full
 * tile sizing inflates it to ~63dp. Scaling only compact AVDs (`intrinsicWidth < tileSize * 0.5`)
 * down to the host bitmap/inner icon size leaves any future padded OTA AVD untouched.
 */
internal object ExtraDimIconSizing {
    const val EXTRA_DIM_SPEC = "reduce_brightness"
    const val INNER_RATIO = 30f / 34f
    const val MAX_COMPACT_INTRINSIC_RATIO = 0.5f

    fun targetSizePx(
        spec: String?,
        isAnimatedVector: Boolean,
        intrinsicWidthPx: Int,
        tileSizePx: Float,
        customVectorSizePx: Float,
        customBitmapSizePx: Float = 0f,
    ): Int? {
        if (spec != EXTRA_DIM_SPEC || !isAnimatedVector) return null
        if (tileSizePx <= 0f || intrinsicWidthPx <= 0) return null
        if (intrinsicWidthPx >= tileSizePx * MAX_COMPACT_INTRINSIC_RATIO) return null
        val targetPx = when {
            customBitmapSizePx > 0f -> customBitmapSizePx
            customVectorSizePx > 0f -> customVectorSizePx * INNER_RATIO
            else -> return null
        }
        return targetPx.roundToInt().coerceAtLeast(1)
    }
}

/**
 * Resizes the Extra Dim (`reduce_brightness`) animated tile icon in Control Center (`miui.systemui.plugin`).
 *
 * Attached ONLY from `SystemUIPluginHooker` with the plugin `ClassLoader`. Supports live toggle,
 * hot reload, and upgrade recovery over living `QSTileItemIconView` and `QSCardItemIconView`
 * instances without altering tile state or dropping toggle animations.
 */
class ControlCenterExtraDimIconHooker : DynamicHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingEnabled

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingEnabled by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_CC_EXTRA_DIM_ICON_FIX, false)
    }

    private companion object {
        const val TAG = "ControlCenterExtraDimIcon"
        const val PLUGIN_PACKAGE = "miui.systemui.plugin"
        const val TILE_ICON_VIEW_CLASS = "miui.systemui.controlcenter.qs.tileview.QSTileItemIconView"
        const val CARD_ICON_VIEW_CLASS = "miui.systemui.controlcenter.qs.tileview.QSCardItemIconView"
        const val CARD_ITEM_VIEW_CLASS = "miui.systemui.controlcenter.qs.tileview.QSCardItemView"
        const val QS_STATE_CLASS = "com.android.systemui.plugins.qs.QSTile\$State"
    }

    private class TileContract(
        val tileClass: Class<*>,
        val stateField: Field,
        val specField: Field,
        val tileSizeField: Field,
        val customVectorSizeField: Field,
        val customBitmapSizeField: Field,
        val iconField: Field,
        val pluginContextField: Field,
        val getProperIconSize: Method,
        val updateIcon: Method,
        val updateIconInternal: Method,
        val liteIconUpdate: Method,
    )

    private class CardContract(
        val cardIconClass: Class<*>,
        val tileSizeField: Field,
        val customTileSizeField: Field,
        val iconField: Field,
        val pluginContextField: Field,
        val getProperDrawable: Method,
        val setIcon: Method,
        val cardItemClass: Class<*>?,
        val cardItemStateField: Field?,
        val cardItemIconField: Field?,
    )

    private class Contract(
        val tile: TileContract,
        val card: CardContract,
    )

    private var contract: Contract? by generationState { null }

    /** Tracked `QSTileItemIconView`s that have rendered `reduce_brightness`; values are unused. */
    private val tileViews = generationMainResource(WeakHashMap<View, Boolean>()) { it.clear() }

    /** Tracked `QSCardItemIconView`s mapped to their last `QSTile$State` for `reduce_brightness`. */
    private val cardStates = generationMainResource(WeakHashMap<View, Any>()) { it.clear() }

    private val mainHandler = generationMainHandler()
    private val activeCardSpec = ThreadLocal<String?>()

    @Volatile
    private var retiring = false

    init {
        hostRecovery(HostRecoveryPhase.PRESENTATION) { scope ->
            HostAccess.onMain {
                discoverLivingViews(scope.views)
                refreshTrackedViews()
            }
        }
    }

    override fun onHook() {
        retiring = false
        contract = null
        val resolved = resolveContract() ?: return
        contract = resolved

        val tile = resolved.tile
        // getProperIconSize is 26 code units and inlined by ART into updateIconInternal / liteIconUpdate.
        deoptimize(tile.updateIconInternal)
        deoptimize(tile.liteIconUpdate)
        tile.getProperIconSize.hook {
            after { param ->
                HookFailurePolicy.open(TAG, "tile getProperIconSize", Unit) {
                    val self = param.thisObject as? View ?: return@open
                    val spec = readSpec(tile.stateField.get(self), tile.specField)
                    if (spec == ExtraDimIconSizing.EXTRA_DIM_SPEC) {
                        tileViews[self] = true
                    }
                    if (!isEnabled()) return@open
                    val drawable = param.args.firstOrNull() as? Drawable ?: return@open
                    val tileSizePx = tile.tileSizeField.getFloat(self)
                    val target = ExtraDimIconSizing.targetSizePx(
                        spec = spec,
                        isAnimatedVector = drawable is AnimatedVectorDrawable,
                        intrinsicWidthPx = drawable.intrinsicWidth,
                        tileSizePx = tileSizePx,
                        customVectorSizePx = tile.customVectorSizeField.getFloat(self),
                        customBitmapSizePx = tile.customBitmapSizeField.getFloat(self),
                    ) ?: return@open
                    param.result = target
                    DebugLog.d(
                        TAG,
                        "tile resize spec=$spec intrinsic=${drawable.intrinsicWidth} tileSize=$tileSizePx target=$target",
                    )
                }
            }
        }

        val card = resolved.card
        // getProperDrawable is 30 code units and inlined by ART into setIcon.
        deoptimize(card.setIcon)
        card.setIcon.hook {
            intercept { chain ->
                val self = chain.thisObject as? View
                val state = chain.args.firstOrNull()
                val spec = readSpec(state, tile.specField)
                if (self != null) {
                    HookFailurePolicy.open(TAG, "card setIcon track", Unit) {
                        if (spec == ExtraDimIconSizing.EXTRA_DIM_SPEC && state != null) {
                            cardStates[self] = state
                        } else {
                            cardStates.remove(self)
                        }
                    }
                }
                val previous = activeCardSpec.get()
                activeCardSpec.set(spec)
                try {
                    chain.proceed()
                } finally {
                    activeCardSpec.set(previous)
                }
            }
        }
        card.getProperDrawable.hook {
            after { param ->
                HookFailurePolicy.open(TAG, "card getProperDrawable", Unit) {
                    if (!isEnabled()) return@open
                    val self = param.thisObject as? View ?: return@open
                    val drawable = param.args.firstOrNull() as? Drawable ?: return@open
                    val layer = param.result as? LayerDrawable ?: return@open
                    val tileSizePx = card.tileSizeField.getFloat(self)
                    val spec = activeCardSpec.get()
                    val target = ExtraDimIconSizing.targetSizePx(
                        spec = spec,
                        isAnimatedVector = drawable is AnimatedVectorDrawable,
                        intrinsicWidthPx = drawable.intrinsicWidth,
                        tileSizePx = tileSizePx,
                        customVectorSizePx = card.customTileSizeField.getFloat(self),
                    ) ?: return@open
                    layer.setLayerSize(0, target, target)
                    DebugLog.d(
                        TAG,
                        "card resize spec=$spec intrinsic=${drawable.intrinsicWidth} tileSize=$tileSizePx target=$target",
                    )
                }
            }
        }

        DebugLog.d(
            TAG,
            "hooked ${tile.tileClass.simpleName}#${tile.getProperIconSize.name} and ${card.cardIconClass.simpleName}#${card.getProperDrawable.name}",
        )
    }

    private fun resolveContract(): Contract? {
        val stateClass = QS_STATE_CLASS.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, QS_STATE_CLASS, "class not found")
            return null
        }
        val specField = HostSelect.field(stateClass) {
            instance(); name("spec"); type(String::class.java)
            where("public") { Modifier.isPublic(it.modifiers) }
        } ?: run {
            DebugLog.hookSkipped(TAG, "$QS_STATE_CLASS#spec", "field not found")
            return null
        }

        val tile = resolveTileContract(stateClass) ?: return null
        val card = resolveCardContract(stateClass) ?: return null
        return Contract(
            tile = TileContract(
                tileClass = tile.tileClass,
                stateField = tile.stateField,
                specField = specField,
                tileSizeField = tile.tileSizeField,
                customVectorSizeField = tile.customVectorSizeField,
                customBitmapSizeField = tile.customBitmapSizeField,
                iconField = tile.iconField,
                pluginContextField = tile.pluginContextField,
                getProperIconSize = tile.getProperIconSize,
                updateIcon = tile.updateIcon,
                updateIconInternal = tile.updateIconInternal,
                liteIconUpdate = tile.liteIconUpdate,
            ),
            card = card,
        )
    }

    private fun resolveTileContract(stateClass: Class<*>): TileContract? {
        val clz = TILE_ICON_VIEW_CLASS.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, TILE_ICON_VIEW_CLASS, "class not found")
            return null
        }
        val floatType = Float::class.javaPrimitiveType!!
        val boolType = Boolean::class.javaPrimitiveType!!

        val stateField = HostSelect.field(clz) { instance(); type(stateClass) }
        val tileSizeField = HostSelect.field(clz) { instance(); name("tileSize"); type(floatType) }
        val customVectorSizeField = HostSelect.field(clz) { instance(); name("customVectorTileSize"); type(floatType) }
        val customBitmapSizeField = HostSelect.field(clz) { instance(); name("customBitmapTileSize"); type(floatType) }
        val iconField = HostSelect.field(clz) { instance(); name("icon"); typeIs(View::class.java) }
        val pluginContextField = HostSelect.field(clz) { instance(); name("pluginContext"); typeIs(Context::class.java) }

        val getProperIconSize = HostSelect.method(clz) {
            instance(); returns(Int::class.javaPrimitiveType!!); params(Drawable::class.java)
        }
        val updateIcon = HostSelect.method(clz) {
            instance(); returns(Void.TYPE)
            params(stateClass, boolType, boolType, boolType, boolType)
            where("public") { Modifier.isPublic(it.modifiers) }
        }
        val updateIconInternal = HostSelect.method(clz) {
            instance(); returns(Void.TYPE)
            params(stateClass, boolType, boolType, boolType, boolType)
            where("private") { Modifier.isPrivate(it.modifiers) }
        }
        val liteIconUpdate = HostSelect.method(clz) {
            instance(); name("liteIconUpdate"); returns(Void.TYPE)
            params(stateClass, Drawable::class.java)
            where("private") { Modifier.isPrivate(it.modifiers) }
        }

        if (stateField == null || tileSizeField == null || customVectorSizeField == null ||
            customBitmapSizeField == null || iconField == null || pluginContextField == null ||
            getProperIconSize == null || updateIcon == null ||
            updateIconInternal == null || liteIconUpdate == null
        ) {
            DebugLog.hookSkipped(
                TAG,
                "${clz.name} contract",
                "state=${stateField != null} tileSize=${tileSizeField != null} customVec=${customVectorSizeField != null} " +
                    "customBmp=${customBitmapSizeField != null} icon=${iconField != null} ctx=${pluginContextField != null} " +
                    "proper=${getProperIconSize != null} update=${updateIcon != null} " +
                    "updateInternal=${updateIconInternal != null} lite=${liteIconUpdate != null}",
            )
            return null
        }

        // specField is filled by resolveContract().
        return TileContract(
            tileClass = clz,
            stateField = stateField,
            specField = stateField,
            tileSizeField = tileSizeField,
            customVectorSizeField = customVectorSizeField,
            customBitmapSizeField = customBitmapSizeField,
            iconField = iconField,
            pluginContextField = pluginContextField,
            getProperIconSize = getProperIconSize,
            updateIcon = updateIcon,
            updateIconInternal = updateIconInternal,
            liteIconUpdate = liteIconUpdate,
        )
    }

    private fun resolveCardContract(stateClass: Class<*>): CardContract? {
        val clz = CARD_ICON_VIEW_CLASS.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, CARD_ICON_VIEW_CLASS, "class not found")
            return null
        }
        val floatType = Float::class.javaPrimitiveType!!
        val boolType = Boolean::class.javaPrimitiveType!!

        val tileSizeField = HostSelect.field(clz) { instance(); name("tileSize"); type(floatType) }
        val customTileSizeField = HostSelect.field(clz) { instance(); name("customTileSize"); type(floatType) }
        val iconField = HostSelect.field(clz) { instance(); name("icon"); typeIs(View::class.java) }
        val pluginContextField = HostSelect.field(clz) { instance(); name("pluginContext"); typeIs(Context::class.java) }

        val getProperDrawable = HostSelect.method(clz) {
            instance(); returns(LayerDrawable::class.java); params(Drawable::class.java)
        }
        val setIcon = HostSelect.method(clz) {
            instance(); returns(Void.TYPE); params(stateClass, boolType)
            where("public") { Modifier.isPublic(it.modifiers) }
        }

        if (tileSizeField == null || customTileSizeField == null || iconField == null ||
            pluginContextField == null || getProperDrawable == null || setIcon == null
        ) {
            DebugLog.hookSkipped(
                TAG,
                "${clz.name} contract",
                "tileSize=${tileSizeField != null} customTile=${customTileSizeField != null} " +
                    "icon=${iconField != null} ctx=${pluginContextField != null} " +
                    "proper=${getProperDrawable != null} setIcon=${setIcon != null}",
            )
            return null
        }

        val cardItemClass = CARD_ITEM_VIEW_CLASS.toClassOrNull()
        val cardItemStateField = cardItemClass?.let { HostSelect.field(it) { instance(); type(stateClass) } }
        val cardItemIconField = cardItemClass?.let { HostSelect.field(it) { instance(); type(clz) } }

        return CardContract(
            cardIconClass = clz,
            tileSizeField = tileSizeField,
            customTileSizeField = customTileSizeField,
            iconField = iconField,
            pluginContextField = pluginContextField,
            getProperDrawable = getProperDrawable,
            setIcon = setIcon,
            cardItemClass = cardItemClass,
            cardItemStateField = cardItemStateField,
            cardItemIconField = cardItemIconField,
        )
    }

    private fun readSpec(state: Any?, specField: Field): String? =
        if (state != null && specField.declaringClass.isInstance(state)) specField.get(state) as? String else null

    /** Discovers living Extra Dim tile/card icon views from a window view snapshot. */
    private fun discoverLivingViews(views: List<View>) {
        val resolved = contract ?: return
        val tile = resolved.tile
        val card = resolved.card
        views.forEach { view ->
            if (view.javaClass.classLoader !== classLoader) return@forEach
            if (tile.tileClass.isInstance(view)) {
                HookFailurePolicy.open(TAG, "discover tile view", Unit) {
                    val spec = readSpec(tile.stateField.get(view), tile.specField)
                    if (spec == ExtraDimIconSizing.EXTRA_DIM_SPEC) {
                        tileViews[view] = true
                    }
                }
            } else if (card.cardItemClass != null && card.cardItemStateField != null &&
                card.cardItemIconField != null && card.cardItemClass.isInstance(view)
            ) {
                HookFailurePolicy.open(TAG, "discover card view", Unit) {
                    val state = card.cardItemStateField.get(view) ?: return@open
                    if (readSpec(state, tile.specField) != ExtraDimIconSizing.EXTRA_DIM_SPEC) return@open
                    val iconView = card.cardItemIconField.get(view) as? View ?: return@open
                    cardStates[iconView] = state
                }
            }
        }
    }

    /** Re-renders tracked living tile/card icon views so enable/disable and hot reload apply immediately. */
    private fun refreshTrackedViews(allowWhileRetiring: Boolean = false) {
        if (retiring && !allowWhileRetiring) return
        val resolved = contract ?: return
        val tile = resolved.tile
        val card = resolved.card

        tileViews.keys.toList().forEach { view ->
            runCatching {
                val state = tile.stateField.get(view) ?: return@runCatching
                if (readSpec(state, tile.specField) != ExtraDimIconSizing.EXTRA_DIM_SPEC) return@runCatching
                val innerIcon = tile.iconField.get(view) as? View
                val pluginCtx = tile.pluginContextField.get(view) as? Context
                val addedTagId = if (pluginCtx != null) {
                    ResourceLookup.identifier(pluginCtx.resources, "qs_icon_state_tile_added", "id", PLUGIN_PACKAGE)
                } else {
                    0
                }
                val tileAdded = if (innerIcon != null && addedTagId != 0) {
                    innerIcon.getTag(addedTagId) as? Boolean ?: true
                } else {
                    true
                }
                tile.updateIcon.invoke(view, state, false, tileAdded, true, false)
            }.onFailure { DebugLog.w(TAG, "tile icon refresh failed", it) }
        }

        cardStates.entries.toList().forEach { (cardIconView, lastState) ->
            runCatching {
                val innerIcon = card.iconField.get(cardIconView) as? View
                val pluginCtx = card.pluginContextField.get(cardIconView) as? Context
                val iconTagId = if (pluginCtx != null) {
                    ResourceLookup.identifier(pluginCtx.resources, "qs_icon_tag", "id", PLUGIN_PACKAGE)
                } else {
                    0
                }
                if (innerIcon != null && iconTagId != 0) {
                    innerIcon.setTag(iconTagId, null)
                }
                card.setIcon.invoke(cardIconView, lastState, false)
            }.onFailure { DebugLog.w(TAG, "card icon refresh failed", it) }
        }
    }

    private fun collectWindowViews(): List<View> {
        val views = mutableListOf<View>()
        fun collect(view: View) {
            views += view
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) collect(view.getChildAt(index))
            }
        }
        HookFailurePolicy.open(TAG, "window inspector", emptyList<View>()) {
            WindowInspector.getGlobalWindowViews()
        }.forEach(::collect)
        return views
    }

    /** Accepted-snapshot refresh on the main thread. */
    fun refreshSettings() {
        if (retiring || contract == null) return
        val enabled = isEnabled()
        mainHandler.post {
            if (retiring) return@post
            discoverLivingViews(collectWindowViews())
            refreshTrackedViews()
            DebugLog.i(TAG, "settings applied enabled=$enabled tiles=${tileViews.size} cards=${cardStates.size}")
        }
    }

    override fun saveHotReloadState(): Any = HostAccess.onMain {
        listOf(
            tileViews.keys.toList(),
            cardStates.entries.map { listOf(it.key, it.value) },
        )
    }

    override fun restoreHotReloadState(state: Any?) {
        val resolved = contract ?: return
        val saved = state as? List<*>
        val savedTiles = (saved?.getOrNull(0) as? List<*>).orEmpty()
        val savedCards = (saved?.getOrNull(1) as? List<*>).orEmpty()
        HostAccess.onMain {
            savedTiles.filterIsInstance<View>()
                .filter { resolved.tile.tileClass.isInstance(it) }
                .forEach { tileViews[it] = true }
            savedCards.mapNotNull { it as? List<*> }.forEach { pair ->
                val view = pair.getOrNull(0)
                val tileState = pair.getOrNull(1)
                if (view is View && resolved.card.cardIconClass.isInstance(view) &&
                    tileState != null && resolved.tile.specField.declaringClass.isInstance(tileState)
                ) {
                    cardStates[view] = tileState
                }
            }
        }
        refreshSettings()
    }

    private fun isEnabled(): Boolean = !retiring && settingEnabled

    override fun onPrepareHotReload() {
        retiring = true
        if (contract == null) return
        HookFailurePolicy.open(TAG, "retire restore", Unit) {
            HostAccess.onMain {
                discoverLivingViews(collectWindowViews())
                refreshTrackedViews(allowWhileRetiring = true)
            }
        }
    }
}
