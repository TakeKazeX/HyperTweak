package com.takekazex.hypertweak.hook.rules.systemui.glass

import android.view.View
import com.takekazex.hypertweak.hook.base.HostAccess
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Restores the stock blur ramp of the sinking shade backdrops while the tuner lowers their radius.
 *
 * `ShadeBlendBlurControllerImpl$BlurProvider.setBlurRatio` writes `lerp(0, maxRadius, ratio)` and
 * shrinks the backdrop with `setMiBackgroundBlurScaleRatio` (the "sink") on the providers created
 * with `enableScale = true` (shade window, control center). Below [CROSS_FADE_RADIUS] the blur
 * mixes in the unscaled app behind it, so early in a drag the app and its sunk, blurred copy show
 * together. The stock radius passes that within the first tenth of the drag; a tuner-scaled
 * `maxRadius` stretches the same ramp over most of the drag, and a tuned max under
 * [CROSS_FADE_RADIUS] never covers it. While active, those providers follow the stock ramp
 * (`maxRadius / radiusScale × ratio`) and stop at the larger of the tuned `maxRadius` and
 * [CROSS_FADE_RADIUS].
 *
 * Members are bound by exact declaring class and type; any mismatch rejects the contract.
 */
internal class ShadeBlurRadiusRamp private constructor(
    private val view: Field,
    private val blurRatio: Field,
    private val maxRadius: Field,
    private val enableScale: Field,
    private val setRadius: Method,
) {
    /** Re-writes [provider]'s radius on the stock ramp; returns false when the provider is not a sinking one. */
    fun apply(provider: Any, radiusScale: Float): Boolean {
        if (!enableScale.getBoolean(provider)) return false
        val target = view.get(provider) as? View ?: return false
        val tunedMax = maxRadius.getInt(provider)
        val ratio = blurRatio.getFloat(provider)
        setRadius.invoke(target, rampRadius(ratio, tunedMax, radiusScale))
        return true
    }

    companion object {
        /**
         * SurfaceFlinger's blur filter cross-fades the unblurred backdrop in below this radius
         * (AOSP `BlurFilter::kMaxCrossFadeRadius`). That original is not scaled, so any radius
         * under it shows the app beside its sunk copy.
         */
        const val CROSS_FADE_RADIUS = 10

        /**
         * Stock ramp `stockMax × ratio`, capped at the tuned max but never below
         * [CROSS_FADE_RADIUS] (when the stock max reaches it), and never below the host's value.
         */
        fun rampRadius(ratio: Float, tunedMax: Int, radiusScale: Float): Int {
            val host = (tunedMax * ratio).toInt().coerceAtLeast(0)
            if (radiusScale <= 0f || radiusScale >= 1f || ratio <= 0f) return host
            val stockMax = tunedMax / radiusScale
            val cap = maxOf(tunedMax, minOf(CROSS_FADE_RADIUS, stockMax.toInt()))
            return (stockMax * ratio).toInt().coerceAtMost(cap).coerceAtLeast(host)
        }

        fun resolve(providerClass: Class<*>): ShadeBlurRadiusRamp {
            fun field(name: String, type: Class<*>): Field {
                val field = HostAccess.declaredField(providerClass, name, accessible = true)
                    ?: throw NoSuchFieldException("${providerClass.name}#$name")
                require(field.type == type && !Modifier.isStatic(field.modifiers)) {
                    "${providerClass.name}#$name has type ${field.type.name}"
                }
                return field
            }
            val int = Int::class.javaPrimitiveType!!
            return ShadeBlurRadiusRamp(
                view = field("view", View::class.java),
                blurRatio = field("blurRatio", Float::class.javaPrimitiveType!!),
                maxRadius = field("maxRadius", int),
                enableScale = field("enableScale", Boolean::class.javaPrimitiveType!!),
                setRadius = HostAccess.requireDeclaredMethod(View::class.java, "setMiBackgroundBlurRadius", int, accessible = true),
            )
        }
    }
}
