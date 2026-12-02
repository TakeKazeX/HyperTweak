package com.takekazex.hypertweak.hook.rules.systemui.media

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

import android.view.View
import androidx.core.view.isGone
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.DynamicHooker
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Hides the device-switch icon on the control-center main media card (隐藏设备切换按钮, plugin
 * half), OS4 miui.systemui.plugin.
 *
 * The plugin's main media card (`media_player_view.xml` / `media_player_wide_flip_view.xml`) has
 * no `media_seamless` — its device-switch equivalent is `@id/device_icon`, whose visibility is
 * written by exactly one place:
 * `MediaPlayerController$MediaPlayerViewHolder.setDetailAvailable(boolean)` — `VISIBLE` (0) when
 * detail is available, `GONE` (8) otherwise. Hooking it after the original body and re-hiding the
 * icon keeps `detailAvailable` true, so tapping the card still opens the MiPlay detail; only the
 * icon disappears. The view is re-hidden on every bind (`updateIcon()` → `setDetailAvailable()`
 * runs on `onBindViewHolder` / `onCreate` / `onSuperPowerModeChanged` / `onUserSwitched`), so the
 * one after-hook covers every path that could restore it.
 *
 * Attached ONLY from `SystemUIPluginHooker.attachPluginHooker` with the plugin PathClassLoader —
 * the class lives in the miui.systemui.plugin APK, not in SystemUI. The master switch gates
 * attachment at plugin load; each callback re-reads it live so disabling applies without a
 * SystemUI restart.
 */
class MediaPlayerDeviceIconHooker : DynamicHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingMediaCardHideDeviceSwitch

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingMediaCardHideDeviceSwitch by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_MEDIA_CARD_HIDE_DEVICE_SWITCH, false)
    }

    private companion object {
        const val TAG = "MediaPlayerDeviceIcon"
        const val HOLDER_CLASS =
            "miui.systemui.controlcenter.panel.main.media.MediaPlayerController\$MediaPlayerViewHolder"
    }

    private var bindingField: Field? by generationState { null }

    private var getDeviceIcon: Method? by generationState { null }

    /**
     * Living holders with the visibility the host asked for before the module hid the icon.
     * Restoring the host value (never an assumed VISIBLE) keeps a card whose detail is genuinely
     * unavailable unchanged when the switch is turned off.
     */
    private val hiddenIcons = generationMainResource(java.util.WeakHashMap<Any, HostIconState>()) { it.clear() }

    @Volatile private var retiring = false

    private class HostIconState(val view: View, val visibility: Int)

    override fun onHook() {
        retiring = false // A switch re-enable reuses this object after retirement.
        bindingField = null
        getDeviceIcon = null
        val holder = HOLDER_CLASS.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, HOLDER_CLASS, "class not found")
            return
        }
        val bindingType = HostSelect.field(holder) { name("binding") } ?: run {
            DebugLog.hookSkipped(TAG, "$HOLDER_CLASS#binding", "field not found")
            return
        }
        bindingField = bindingType.apply { isAccessible = true }
        val iconGetter = bindingType.type.methods.firstOrNull { it.name == "getDeviceIcon" } ?: run {
            DebugLog.hookSkipped(TAG, "${bindingType.type.name}#getDeviceIcon", "method not found")
            return
        }
        getDeviceIcon = iconGetter
        val setDetail = HostSelect.method(holder) { name("setDetailAvailable"); paramCount(1) } ?: run {
            DebugLog.hookSkipped(TAG, "$HOLDER_CLASS#setDetailAvailable", "method not found")
            return
        }
        // This one-line setter is a frequent AOT-inline candidate. Deoptimize it before
        // registering the hook, otherwise updateIcon() can keep executing the inlined original
        // and the device icon remains visible even though the hook is registered successfully.
        deoptimize(setDetail)
        setDetail.hook {
            after { param ->
                HookFailurePolicy.open(TAG, "plugin setDetailAvailable", Unit) {
                    val binding = bindingField?.get(param.thisObject) ?: return@open
                    val icon = getDeviceIcon?.invoke(binding) as? View ?: return@open
                    if (isEnabled()) hideIcon(param.thisObject, icon)
                    else showIcon(param.thisObject, icon)
                }
            }
        }
        DebugLog.d(TAG, "plugin media card device icon hidden after setDetailAvailable")
    }

    /**
     * Accepted-snapshot refresh. Enabling hides the icon on the cards that are on screen now;
     * disabling hands each one back the visibility the host last asked for. `detailAvailable`
     * and the card click behaviour are never touched, so the detail entry keeps working.
     */
    fun refreshSettings() {
        if (retiring) return
        val enabled = isEnabled()
        hiddenIcons.keys.toList().forEach { holder ->
            val state = hiddenIcons[holder] ?: return@forEach
            if (enabled) hideIcon(holder, state.view) else showIcon(holder, state.view)
        }
        DebugLog.i(TAG, "settings applied enabled=" + enabled + " icons=" + hiddenIcons.size)
    }

    private fun isEnabled(): Boolean =
        settingMediaCardHideDeviceSwitch

    private fun hideIcon(holder: Any, icon: View) {
        val known = hiddenIcons[holder]
        // A rebind can swap the icon view; the host value of the new one is read again.
        if (known == null || known.view !== icon) hiddenIcons[holder] = HostIconState(icon, icon.visibility)
        if (!icon.isGone) icon.visibility = View.GONE
    }

    /** The host's own value, unless the host hid it after the module captured it. */
    private fun showIcon(holder: Any, icon: View) {
        val state = hiddenIcons[holder] ?: return
        if (state.view !== icon) { hiddenIcons.remove(holder); return }
        if (icon.isGone && state.visibility != View.GONE) icon.visibility = state.visibility
        hiddenIcons.remove(holder)
    }

    override fun onPrepareHotReload() {
        retiring = true
    }
}
