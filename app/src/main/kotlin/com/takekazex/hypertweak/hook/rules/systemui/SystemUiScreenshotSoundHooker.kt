package com.takekazex.hypertweak.hook.rules.systemui

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

import android.media.MediaActionSound
import android.net.Uri
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.logging.DebugLog
import java.io.File

/** Keeps the HyperOS screenshot sound when the lockscreen status bar is hidden. */
object SystemUiScreenshotSoundHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingHideLockscreenStatusBar

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingHideLockscreenStatusBar by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_HIDE_LOCKSCREEN_STATUS_BAR, false)
    }

    private const val HYPEROS_SHUTTER_SOUND_PATH = "/system/media/audio/ui/camera_click.ogg"
    private const val MIUI_SCREENSHOT_PROVIDER =
        "com.miui.screenshot.core.dependencies.ScreenshotSoundProviderImpl"
    private val hyperOsShutterSoundUri = Uri.fromFile(File(HYPEROS_SHUTTER_SOUND_PATH))

    override fun onHook() {
        if (hookParam.packageName == "com.miui.screenshot") {
            hookMiuiScreenshotSoundProvider()
        } else {
            hookSystemUiFallbackSound()
        }
    }

    private fun hookSystemUiFallbackSound() {
        runCatching {
            HostAccess.requirePublicMethod(MediaActionSound::class.java, "play", Int::class.javaPrimitiveType, accessible = false).hook {
                before { param ->
                    if (
                        settingHideLockscreenStatusBar &&
                            (param.args.getOrNull(0) as? Number)?.toInt() == MediaActionSound.SHUTTER_CLICK
                    ) {
                        // The MIUI screenshot process owns the real HyperOS shutter playback.
                        // SystemUI's MediaActionSound is only the AOSP fallback; suppress it here
                        // to avoid playing the same shutter twice for one screenshot.
                        param.result = null
                    }
                }
            }
            DebugLog.hookRegistered("SystemUiScreenshotSound", "SystemUI MediaActionSound#play(Int)")
        }.onFailure {
            DebugLog.hookFailed("SystemUiScreenshotSound", "SystemUI MediaActionSound#play(Int)", it)
        }
    }

    private fun hookMiuiScreenshotSoundProvider() {
        runCatching {
            val providerClass = classLoader.loadClass(MIUI_SCREENSHOT_PROVIDER)
            HostAccess.requireDeclaredMethod(providerClass, "resolveSoundUri", Boolean::class.javaPrimitiveType, accessible = true).hook("miui_screenshot_sound_uri") {
                before { param ->
                    if (
                        settingHideLockscreenStatusBar &&
                            (param.args.getOrNull(0) as? Boolean) == false
                    ) {
                        param.result = hyperOsShutterSoundUri
                    }
                }
            }
            DebugLog.hookRegistered(
                "SystemUiScreenshotSound",
                "${MIUI_SCREENSHOT_PROVIDER}#resolveSoundUri(Boolean)"
            )
        }.onFailure {
            DebugLog.hookFailed(
                "SystemUiScreenshotSound",
                "${MIUI_SCREENSHOT_PROVIDER}#resolveSoundUri(Boolean)",
                it
            )
        }
    }

}
