package com.takekazex.hypertweak.hook.rules.systemui.glass

import com.takekazex.hypertweak.hook.base.orSkip
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.ResourceValueRouter
import com.takekazex.hypertweak.presentation.glass.scaleBlendArrayColors
import com.takekazex.hypertweak.presentation.glass.scaleColorAlpha
import com.takekazex.hypertweak.presentation.glass.scaleColorLightness
import com.takekazex.hypertweak.presentation.glass.scaleGlassParams
import com.takekazex.hypertweak.presentation.glass.scaleRadius

import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

import android.view.View
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.ignoreFailure
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.ref.WeakReference
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.util.WeakHashMap

/**
 * OS4 material-style glass tuner (Settings → Display → Visual style, 材质风格).
 *
 * The two system modes — 清透磨砂 (`material_style=0`, `MaterialType.BLUR`) and 柔光玻璃
 * (`material_style=1`, `MaterialType.GLASS`) — differ only by which SystemUI resources they
 * read. Every consumer (`BlurUtilsExt`, `ShadeBlendBlurController`, `KeyguardMoveHelper`,
 * `BlurUtilsImpl`, `ModalWindowManager`, ...) pulls its parameters straight from `Resources`,
 * so intercepting the handful of resources behind both modes overrides every surface at once:
 *
 * - `window_background_blend_colors[_bionics]` / `shade_blend_colors[_bionics]`: blend color
 *   arrays, `[color, blendMode, ...]` pairs, applied with `setMiBackgroundBlendColors`.
 * - `mi_blur_max_radius[_bionics]`, `shade_blur_max_radius`, `combined_blur_max_radius`,
 *   `modal_glass_blur_max_radius`, `notification_glass_small/big_blur_max_radius`: the max
 *   blur radii; the actual radius is `ratio × maxRadius` (`MiBlurCompat.blurRatio2Radius`).
 * - `notification_control_center_blur_dim_color`: the dim scrim alpha behind blurred panels.
 * - The glass-shader arrays fed to `View.setMiGlass(float[])`: every glass renderer funnels
 *   through that hidden View method — the SystemUI APK via `MiGlassCompat.setMiGlassCompat`
 *   (notification cards, media, modal dialogs, lockscreen editor) and the
 *   miui.systemui.plugin via its own `MiBackgroundStyle` (control center, volume and
 *   brightness panels keep their `BionicsToken` glass constants in code, not resources), so
 *   intercepting the View method covers every surface in one place.
 * - Card-level blend shade colors (`*_blend_shade_color_*`) and the plugin's own blend arrays
 *   (`miui_expanded_bg_blend_colors_cc` etc.), both applied on top of the glass.
 *
 * "More transparent" is expressed as multipliers: blend/dim alpha (lower = see more of the
 * wallpaper behind the surface), max blur radius (lower = less frost), and glass-shader
 * opacity (lower = cards less tinted and less highlighted). Accepted settings refresh the
 * shade's resource owners and replay the original shader parameters on existing views.
 */
object GlassMaterialHooker : StaticHooker() {
    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingGlassTunerEnabled by hookSetting(false) { Preferences.getBoolean(SystemUiSettingsKeys.KEY_GLASS_TUNER_ENABLED, false) }
    private val settingGlassTunerBlendAlpha by hookSetting(1f) {
        Preferences.getFloat(SystemUiSettingsKeys.KEY_GLASS_TUNER_BLEND_ALPHA, 1f)
    }
    private val settingGlassTunerBlendLightness by hookSetting(1f) {
        Preferences.getFloat(SystemUiSettingsKeys.KEY_GLASS_TUNER_BLEND_LIGHTNESS, 1f)
    }
    private val settingGlassTunerRadiusScale by hookSetting(1f) {
        Preferences.getFloat(SystemUiSettingsKeys.KEY_GLASS_TUNER_RADIUS_SCALE, 1f)
    }
    private val settingGlassTunerGlassOpacity by hookSetting(1f) {
        Preferences.getFloat(SystemUiSettingsKeys.KEY_GLASS_TUNER_GLASS_OPACITY, 1f)
    }
    private val settingGlassTunerGlassTone by hookSetting(1f) { Preferences.getFloat(SystemUiSettingsKeys.KEY_GLASS_TUNER_GLASS_TONE, 1f) }

    private const val TAG = "GlassMaterial"
    private const val SHADE_BLUR = "com.miui.systemui.shade.blur.ShadeBlendBlurControllerImpl"
    private const val BLUR_UTILS = "com.miui.systemui.statusbar.policy.BlurUtilsExt"
    private const val BLUR_PROVIDER = "$SHADE_BLUR\$BlurProvider"

    init {
        hostRecovery(HostRecoveryPhase.CONTENT) { scope ->
            val component = scope.component ?: return@hostRecovery
            runCatching {
                val shade = HostAccess.provider(component, "provideShadeBlendBlurControllerProvider")
                if (shade?.javaClass?.name == SHADE_BLUR) shadeBlur = WeakReference(shade)
                val utils = HostAccess.provider(component, "blurUtilsExtProvider")
                if (utils?.javaClass?.name == BLUR_UTILS) blurUtils = WeakReference(utils)
                if (enabled) refreshHostResources()
            }.onFailure { DebugLog.w(TAG, "Material host recovery failed", it) }
        }
    }

    /** Blend color arrays ([color, blendMode, ...] pairs) behind the two material modes. */
    private val BLEND_ARRAYS = setOf(
        "window_background_blend_colors",
        "window_background_blend_colors_bionics",
        "shade_blend_colors",
        "shade_blend_colors_bionics"
    )

    /** Max blur radius dimens consumed by the status bar / shade / control center / keyguard. */
    private val RADIUS_DIMENS = setOf(
        "mi_blur_max_radius",
        "mi_blur_max_radius_bionics",
        "shade_blur_max_radius",
        "combined_blur_max_radius",
        "modal_glass_blur_max_radius",
        "notification_glass_small_blur_max_radius",
        "notification_glass_big_blur_max_radius",
        "notification_glass_small_blur_max_radius_heads_up_extra"
    )

    /** Dim scrim color behind the blurred surfaces; its alpha scales like the blend colors. */
    private const val DIM_COLOR = "notification_control_center_blur_dim_color"

    /**
     * Solid fallback background used when blur is unavailable or in solid mode; a flat grey
     * (`#ff6e6e6e`) that also reads as "the grey backdrop". Lightness and alpha follow the
     * blend sliders so it can be lightened or faded like the tint layers.
     */
    private const val SOLID_BG_COLOR = "notification_control_center_solid_background_color"

    /**
     * Card-level blend shade colors applied with `setMiBackgroundBlendColors` on top of the
     * notification / media card glass (Super Island notifications, media, ordinary rows). The grey
     * first layer is fully opaque (`#ff999999` / `#ff818181`), which is a big part of why the
     * glass cards look dark; their alpha scales with the glass-opacity slider.
     */
    private val CARD_SHADE_COLORS = setOf(
        "focus_notification_element_blend_shade_color_1",
        "focus_notification_element_blend_shade_color_2",
        "focus_notification_element_blend_shade_color_3",
        "media_notification_element_blend_shade_color_1",
        "media_notification_element_blend_shade_color_2",
        "media_notification_element_blend_shade_color_3",
        "notification_element_blend_shade_color_1",
        "notification_element_blend_shade_color_2",
        "notification_element_blend_headsUp_color_1",
        "notification_element_blend_headsUp_color_2"
    )

    /**
     * Control-center blend arrays from the miui.systemui.plugin resources (the plugin keeps
     * its own res table, so the SystemUI names above do not cover it). Classic-mode control
     * center surfaces read these through the plugin context's Resources.
     */
    private val PLUGIN_BLEND_ARRAYS = setOf(
        "miui_expanded_bg_blend_colors",
        "miui_expanded_bg_blend_colors_cc",
        "cc_tile_default_blend_colors"
    )

    // Re-read by an accepted settings change (refreshSettings); the hooks stay installed for the
    // process generation and read these copies on every resource/View funnel.
    private var installed by generationState { false }
    private var enabled by generationState { false }
    private var blendAlpha by generationState { 1f }
    private var blendLightness by generationState { 1f }
    private var radiusScale by generationState { 1f }
    private var glassOpacity by generationState { 1f }
    private var glassTone by generationState { 1f }

    private var setGlass: XposedInterface.Invoker<*, Method>? by generationState { null }
    // Resource rules exist only while the tuner is on; an unused tuner leaves the framework
    // Resources readers unhooked.
    private var resourceRules: List<AutoCloseable>? by generationState { null }
    private var shadeBlur: WeakReference<Any>? by generationState { null }
    private var blurUtils: WeakReference<Any>? by generationState { null }
    private val originalShaders = generationResource(WeakHashMap<View, FloatArray>()) {
        synchronized(it) { it.clear() }
    }

    override fun saveHotReloadState(): Any = synchronized(originalShaders) { HashMap(originalShaders) }

    override fun restoreHotReloadState(state: Any?) {
        val entries = state as? Map<*, *> ?: return
        synchronized(originalShaders) {
            entries.forEach { (view, params) ->
                if (view is View && params is FloatArray) originalShaders.putIfAbsent(view, params)
            }
        }
        HostAccess.onMain { replayShaders() }
    }

    override fun onPrepareHotReload() = HostAccess.onMain {
        if (enabled) {
            enabled = false
            refreshHostResources()
            replayShaders()
        }
    }

    fun refreshSettings() = HostAccess.onMain {
        if (!installed) return@onMain
        val wasEnabled = enabled
        val resourcesChanged = wasEnabled != settingGlassTunerEnabled ||
            blendAlpha != settingGlassTunerBlendAlpha || blendLightness != settingGlassTunerBlendLightness ||
            radiusScale != settingGlassTunerRadiusScale || glassOpacity != settingGlassTunerGlassOpacity
        val shadersChanged = wasEnabled != settingGlassTunerEnabled ||
            glassOpacity != settingGlassTunerGlassOpacity || glassTone != settingGlassTunerGlassTone
        readSettings()
        syncResourceRules()
        if (wasEnabled || enabled) {
            if (resourcesChanged) refreshHostResources()
            if (shadersChanged) replayShaders()
        }
        DebugLog.i(TAG, "settings applied enabled=$enabled blendAlpha=$blendAlpha " +
            "radiusScale=$radiusScale glassOpacity=$glassOpacity glassTone=$glassTone")
    }

    private fun readSettings() {
        enabled = settingGlassTunerEnabled
        blendAlpha = settingGlassTunerBlendAlpha
        blendLightness = settingGlassTunerBlendLightness
        radiusScale = settingGlassTunerRadiusScale
        glassOpacity = settingGlassTunerGlassOpacity
        glassTone = settingGlassTunerGlassTone
    }

    override fun onHook() {
        installed = true
        readSettings()
        syncResourceRules()
        // Collect baselines even while disabled so the first enable updates already-created views.
        SHADE_BLUR.toClassOrNull().orSkip("GlassMaterialHooker", SHADE_BLUR)?.hookAllConstructors {
            after { param -> shadeBlur = WeakReference(param.thisObject) }
        }
        BLUR_UTILS.toClassOrNull().orSkip("GlassMaterialHooker", BLUR_UTILS)?.hookAllConstructors {
            after { param -> blurUtils = WeakReference(param.thisObject) }
        }
        hookViewSetMiGlass()
        hookShadeBlurRamp()
    }

    private fun refreshHostResources() {
        runCatching {
            blurUtils?.get()?.let { HostAccess.invoke(it, "updateResources\$14") }
        }.onFailure { DebugLog.w(TAG, "Blur resource refresh failed", it) }
        val shade = shadeBlur?.get() ?: return
        runCatching {
            HostAccess.invoke(shade, "updateBlendColors")
            HostAccess.invoke(shade, "updateDimColor")
        }.onFailure { DebugLog.w(TAG, "Shade blend refresh failed", it) }
        runCatching {
            // The host's own callback reads the current heads-up state and reapplies the radii.
            val listener = HostAccess.read(shade, "configListener") ?: return@runCatching
            val boolean = Boolean::class.javaPrimitiveType!!
            HostAccess.method(listener, "onDensityOrFontScaleChanged", boolean, boolean)
                ?.invoke(listener, false, false)
        }.onFailure { DebugLog.w(TAG, "Shade radius refresh failed", it) }
    }

    /**
     * Keeps the sinking shade backdrops on the stock radius ramp (see [ShadeBlurRadiusRamp]) after
     * each host radius write: `setBlurRatio` per drag frame and `updateMaxRadius` on resource
     * refresh. Disable and hot reload go through [refreshHostResources], whose `updateMaxRadius`
     * writes the host radius back. The provider's two ratio callers are deoptimized so the small
     * setter is not inlined past the hook.
     */
    private fun hookShadeBlurRamp() {
        val target = "$BLUR_PROVIDER#setBlurRatio/updateMaxRadius"
        runCatching {
            val provider = BLUR_PROVIDER.toClassOrNull() ?: return DebugLog.hookSkipped(TAG, target, "provider missing")
            val ramp = ShadeBlurRadiusRamp.resolve(provider)
            val float = Float::class.javaPrimitiveType!!
            val int = Int::class.javaPrimitiveType!!
            val methods = listOf(
                HostAccess.requireDeclaredMethod(provider, "setBlurRatio", float, accessible = true),
                HostAccess.requireDeclaredMethod(provider, "updateMaxRadius", int, int, int, accessible = true),
            )
            methods.forEach { method ->
                method.hook {
                    after { param ->
                        if (!enabled || radiusScale >= 1f) return@after
                        runCatching { ramp.apply(param.thisObject, radiusScale) }
                            .onFailure { DebugLog.w(TAG, "Shade blur ramp failed", it) }
                    }
                }
            }
            val controller = SHADE_BLUR.toClassOrNull()
            listOfNotNull(
                controller?.let { HostAccess.declaredMethod(it, "updateCombined", accessible = true) },
                controller?.let { HostAccess.declaredMethod(it, "updateMaxBlurRadius", Boolean::class.javaPrimitiveType!!, accessible = true) },
                "$SHADE_BLUR\$start\$2\$1".toClassOrNull()?.let {
                    HostAccess.declaredMethod(it, "emit", Any::class.java, kotlin.coroutines.Continuation::class.java, accessible = true)
                },
            ).forEach { caller -> runCatching { deoptimize(caller) }.onFailure { DebugLog.w(TAG, "Deoptimize failed: $caller", it) } }
            DebugLog.hookRegistered(TAG, target)
        }.onFailure { DebugLog.hookFailed(TAG, target, it) }
    }

    private fun replayShaders() {
        val original = setGlass ?: return
        val entries = synchronized(originalShaders) { HashMap(originalShaders) }
        entries.forEach { (view, params) ->
            runCatching {
                val current = if (enabled) scaleGlassParams(params, glassOpacity, glassTone) else params
                original.invoke(view, current)
            }
                .onFailure { DebugLog.w(TAG, "Glass shader refresh failed", it) }
        }
    }

    private fun syncResourceRules() {
        val current = resourceRules
        if (enabled == (current != null)) return
        if (!enabled) {
            current?.forEach { ignoreFailure(it::close) }
            resourceRules = null
            return
        }
        val router = ResourceValueRouter
        resourceRules = listOf(
            router.subscribe(this, ResourceValueRouter.Channel.INT_ARRAY, BLEND_ARRAYS + PLUGIN_BLEND_ARRAYS) { _, _, result ->
                if (enabled) (result as? IntArray)?.let { scaleBlendArrayColors(it, blendAlpha, blendLightness) } else null
            },
            router.subscribe(this, ResourceValueRouter.Channel.DIMENSION_PIXEL_SIZE, RADIUS_DIMENS) { _, _, result ->
                if (enabled) scaleRadius(result as? Int ?: 0, radiusScale) else null
            },
            router.subscribe(this, ResourceValueRouter.Channel.COLOR, setOf(DIM_COLOR, SOLID_BG_COLOR)) { _, _, result ->
                if (enabled) scaleColorLightness(scaleColorAlpha(result as? Int ?: 0, blendAlpha), blendLightness) else null
            },
            router.subscribe(this, ResourceValueRouter.Channel.COLOR, CARD_SHADE_COLORS) { _, _, result ->
                if (enabled) scaleColorAlpha(result as? Int ?: 0, glassOpacity) else null
            },
        )
    }

    /**
     * Intercepts `View.setMiGlass(float[])` — the single native funnel every glass renderer
     * reaches, in the SystemUI APK (`MiGlassCompat.setMiGlassCompat` reflection) and in the
     * miui.systemui.plugin (control center / volume / brightness panels keep their glass tokens
     * as hardcoded constants, so only the View call can be intercepted). Hooking the View method
     * instead of each wrapper avoids double-scaling. All-zero arrays (the clear path) are left
     * untouched.
     */
    private fun hookViewSetMiGlass() {
        val method = runCatching {
            HostAccess.requireDeclaredMethod(View::class.java, "setMiGlass", FloatArray::class.java, accessible = true)
        }.getOrNull() ?: return DebugLog.hookSkipped(TAG, "View#setMiGlass", "method not found")

        runCatching {
            deoptimize(method)
            method.hook {
                intercept { chain ->
                    val view = chain.thisObject as? View ?: return@intercept chain.proceed()
                    val params = chain.getArgs().getOrNull(0) as? FloatArray
                    val scaled = if (enabled && params != null)
                        scaleGlassParams(params, glassOpacity, glassTone) else params
                    val result = if (scaled === params) chain.proceed() else chain.proceed(arrayOf(scaled))
                    synchronized(originalShaders) {
                        if (params == null || params.all { it == 0f }) {
                            originalShaders.remove(view)
                        } else if (originalShaders[view]?.contentEquals(params) != true) {
                            originalShaders[view] = params.copyOf()
                        }
                    }
                    result
                }
            }
            setGlass = module.getInvoker(method).setType(XposedInterface.Invoker.Type.ORIGIN)
            DebugLog.hookRegistered(TAG, "View#setMiGlass")
        }.onFailure {
            DebugLog.hookFailed(TAG, "View#setMiGlass", it)
        }
    }
}
