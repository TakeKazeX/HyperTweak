package com.takekazex.hypertweak.hook.rules.systemui.slider

import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.presentation.slider.SliderPercentageColors
import com.takekazex.hypertweak.settings.contract.SliderPercentagePolicy
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.platform.ResourceLookup
import kotlin.math.abs

/** [accentColor] is the plugin colour the host's slider controller tints this kind's icon with. */
internal enum class LabelKind(val brightness: Boolean, val accentColor: String) {
    BRIGHTNESS(true, "toggle_slider_brightness_icon_color"),
    VOLUME(false, "toggle_slider_volume_icon_color"),
    EXPANDED_BRIGHTNESS(true, "toggle_slider_brightness_icon_color")
}

/**
 * Colour, blur and typography of every percentage label. Each surface writes a label only
 * through [controlCenter] or [popup], and typography always runs last, so no other path can
 * leave a label with the host font after the module styled it.
 */
internal class PercentLabelStyle(private val labels: PercentLabels) {
    private val pluginColors = HashMap<String, Int?>()
    private val typefaces = HashMap<Pair<Typeface, Int>, Typeface>()

    fun clear() {
        pluginColors.clear()
        typefaces.clear()
    }

    /**
     * Runs on every drag frame. [force] clears the blend the host has just re-applied to its top
     * text; otherwise it is cleared once per label. Unified labels take the plugin colour the host
     * tints the slider icon with, and its neutral colour while [neutralIcon]. That colour is the
     * opaque top layer of the icon's blend token, so a plain text colour matches the blended icon.
     * Otherwise, and on a build without those colours, [covered] picks the host's top-text colour
     * on the slider's white fill or a light text on the track above it.
     */
    fun controlCenter(
        label: TextView,
        kind: LabelKind,
        policy: SliderPercentagePolicy,
        force: Boolean,
        covered: Boolean,
        neutralIcon: Boolean
    ) {
        val state = labels[label]?.textBaseline
        if (force || state?.blend != LabelBaseline.BLEND_CLEARED) label.clearMiBlur()
        state?.blend = LabelBaseline.BLEND_CLEARED
        label.isActivated = state?.activated ?: false
        label.isSelected = state?.selected ?: false
        val color = when {
            neutralIcon -> pluginColor(label.context, NEUTRAL_ICON_COLOR)
            policy.unifiedColor -> pluginColor(label.context, kind.accentColor)
            else -> null
        } ?: if (covered) state?.colors?.defaultColor ?: SliderPercentageColors.CC_ON_FILL else SliderPercentageColors.CC_ON_TRACK
        if (label.currentTextColor != color || label.textColors.isStateful) label.setTextColor(color)
        typography(label, policy, Typeface.DEFAULT)
    }

    /** Resolved once per generation, including a miss, so drag frames never touch resources. */
    private fun pluginColor(context: Context, name: String): Int? =
        if (name in pluginColors) pluginColors[name]
        else hostColor(context, name).also {
            if (it == null) DebugLog.w(TAG, "Missing plugin colour $name; keeping the host label colour")
            else DebugLog.d(TAG, "Resolved plugin colour $name = #${Integer.toHexString(it)}")
            pluginColors[name] = it
        }

    fun popup(
        label: TextView,
        policy: SliderPercentagePolicy,
        iconColor: Int? = null,
        darkSurface: Boolean = VolumeBadgePolicy.isDark(label.context)
    ) {
        popupColor(label, policy, iconColor, darkSurface)
        typography(label, policy, POPUP_TYPEFACE)
    }

    fun popupColor(
        label: TextView,
        policy: SliderPercentagePolicy,
        iconColor: Int?,
        darkSurface: Boolean = VolumeBadgePolicy.isDark(label.context)
    ) {
        val color = iconColor ?: if (policy.unifiedColor) ACTIVE_BLUE else SliderPercentageColors.popup(darkSurface).text
        if (label.currentTextColor != color || label.textColors.isStateful) label.setTextColor(color)
    }

    /** Weight over [base], size relative to the host size; defaults while the custom option is off. */
    private fun typography(label: TextView, policy: SliderPercentagePolicy, base: Typeface) {
        val state = labels[label]?.textBaseline
        val config = policy.typography.effective()
        val current = label.textSize
        if (state != null && abs(current - state.appliedSize) > LabelBaseline.SIZE_EPSILON) state.hostSize = current
        val target = (state?.hostSize ?: current) * config.sizePercent / 100f
        if (state != null && abs(current - target) > LabelBaseline.SIZE_EPSILON) label.setTextSize(TypedValue.COMPLEX_UNIT_PX, target)
        state?.appliedSize = label.textSize

        if (state == null || label.typeface !== state.face || state.weight != config.weight) {
            label.typeface = typefaces.getOrPut(base to config.weight) { Typeface.create(base, config.weight, false) }
            // Variable system fonts take the exact weight; static fonts keep the nearest family member.
            label.fontVariationSettings = "'wght' ${config.weight}"
            state?.face = label.typeface
            state?.weight = config.weight
        }
    }

    fun hostColor(context: Context, name: String): Int? = runCatching {
        val id = ResourceLookup.identifier(context, name, "color", PLUGIN)
        if (id == 0) null else context.getColor(id)
    }.getOrNull()

    companion object {
        private const val TAG = "SliderPercentage"
        private const val PLUGIN = "miui.systemui.plugin"
        /** The host's icon tint below `SliderConfig.ICON_COLOR_CHANGE_POINT`. */
        private const val NEUTRAL_ICON_COLOR = "toggle_slider_icon_color"
        val ACTIVE_BLUE = 0xFF3482FF.toInt()
        /** The popup layout declares `android:fontFamily="MiSans-Medium"`. */
        val POPUP_TYPEFACE: Typeface = Typeface.create("MiSans-Medium", Typeface.NORMAL)
    }
}

// MiBlur view extensions: hidden View APIs present on HyperOS, tolerated when absent.
private fun View.callBlur(name: String, vararg args: Any?) {
    HookFailurePolicy.open("SliderPercentage", "apply label blur", Unit) {
        val types = args.map {
            when (it) { is Int -> Int::class.javaPrimitiveType!!; is Boolean -> Boolean::class.javaPrimitiveType!!; else -> View::class.java }
        }.toTypedArray()
        HostAccess.publicMethod(javaClass, name, *types, accessible = false)?.invoke(this, *args)
    }
}

internal fun View.clearMiBlur() {
    callBlur("setMiViewBlurMode", 0)
    callBlur("setMiBackgroundBlurMode", 0)
    callBlur("setMiBackgroundBlurRadius", 0)
    callBlur("setPassWindowBlurEnabled", false)
    callBlur("clearMiBackgroundBlendColor")
}
