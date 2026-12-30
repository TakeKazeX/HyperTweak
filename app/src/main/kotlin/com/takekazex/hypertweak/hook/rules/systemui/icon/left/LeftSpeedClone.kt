package com.takekazex.hypertweak.hook.rules.systemui.icon.left

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.util.platform.ResourceLookup
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * The connection speed beside the clock. It is a `NetworkSpeedView`, not a `StatusBarIconView`:
 * the clone is inflated from the host's own layout, and the blocked right-cluster view, which the
 * host keeps updating without drawing, supplies its text, visibility and tint.
 */
internal class LeftSpeedClone private constructor(
    private val type: Class<*>,
    private val number: Field,
    private val unit: Field,
    private val visible: Field,
    private val areas: Field,
    private val intensity: Field,
    private val tint: Field,
    private val lightColor: Field,
    private val darkColor: Field,
    private val useTint: Field,
    private val setSpeed: Method,
    private val setVisible: Method,
    private val darkChanged: Method,
    private val tintChanged: Method,
    private val themeChanged: Method
) {
    fun owns(view: View): Boolean = type.isInstance(view)

    fun create(context: Context): View? {
        val layout = ResourceLookup.identifier(context, "network_speed", "layout")
        if (layout == 0) return null
        return LayoutInflater.from(context).inflate(layout, null).takeIf(::owns)
    }

    fun update(clone: View, source: View) {
        // The lockscreen group has no dark dispatcher to register the clone with.
        darkChanged.invoke(clone, areas.get(source), intensity.getFloat(source), tint.getInt(source))
        tintChanged.invoke(clone, lightColor.getInt(source), darkColor.getInt(source), useTint.getBoolean(source))
        val numberText = number.get(source)?.toString()
        val unitText = unit.get(source)?.toString()
        if (numberText != number.get(clone)?.toString() || unitText != unit.get(clone)?.toString()) {
            setSpeed.invoke(clone, numberText, unitText)
        }
        // The host creates the view before its first sample.
        setVisible.invoke(clone, numberText != null && visible.getBoolean(source))
    }

    fun applyThemeChange(clone: View, force: Boolean) { themeChanged.invoke(clone, force) }

    companion object {
        const val VIEW_CLASS = "com.android.systemui.statusbar.views.NetworkSpeedView"

        fun resolve(type: Class<*>): LeftSpeedClone? {
            val int = Int::class.javaPrimitiveType
            val float = Float::class.javaPrimitiveType
            val boolean = Boolean::class.javaPrimitiveType
            fun field(name: String, fieldType: Class<*>?) = HostSelect.field(type) { name(name); type(fieldType) }
            fun method(name: String, vararg types: Class<*>?) = HostSelect.method(type) { name(name); params(*types) }
            return LeftSpeedClone(
                type = type,
                number = field("mNetworkSpeedNumber", CharSequence::class.java) ?: return null,
                unit = field("mNetworkSpeedUnit", CharSequence::class.java) ?: return null,
                visible = field("mVisibleByController", boolean) ?: return null,
                areas = field("mAreas", ArrayList::class.java) ?: return null,
                intensity = field("mDarkIntensity", float) ?: return null,
                tint = field("mTint", int) ?: return null,
                lightColor = field("mLightColor", int) ?: return null,
                darkColor = field("mDarkColor", int) ?: return null,
                useTint = field("mUseTint", boolean) ?: return null,
                setSpeed = method("setNetworkSpeed", String::class.java, String::class.java) ?: return null,
                setVisible = method("setVisibilityByController", boolean) ?: return null,
                darkChanged = method("onDarkChanged", ArrayList::class.java, float, int) ?: return null,
                tintChanged = method("onLightDarkTintChanged", int, int, boolean) ?: return null,
                themeChanged = method("onMiuiThemeChanged", boolean) ?: return null
            )
        }
    }
}
