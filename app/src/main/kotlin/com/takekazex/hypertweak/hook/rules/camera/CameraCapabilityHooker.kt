package com.takekazex.hypertweak.hook.rules.camera

import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.dex.MethodDescriptorCodec
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.CameraSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Opens features the camera ships but hides behind a device or HAL capability check. */
object CameraCapabilityHooker : StaticHooker() {
    private const val TAG = "CamCapability"
    private const val FILTER_COLOR_PAD_STYLE_VERSION = 2
    private const val SMART_SCENE_VIDEO = 4

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = filterColorPad || wideDepthExpand || videoSceneSuggestion

    private val filterColorPad by hookSetting(false) {
        Preferences.getBoolean(CameraSettingsKeys.KEY_CAMERA_FILTER_COLOR_PAD, false)
    }
    private val wideDepthExpand by hookSetting(false) {
        Preferences.getBoolean(CameraSettingsKeys.KEY_CAMERA_WIDE_DEPTH_EXPAND, false)
    }
    private val videoSceneSuggestion by hookSetting(false) {
        Preferences.getBoolean(CameraSettingsKeys.KEY_CAMERA_VIDEO_SCENE_SUGGESTION, false)
    }

    override fun onHook() {
        CameraApplicationInit.afterConfigProviderCreate(this) { installGates() }
    }

    private fun installGates() {
        val semantics = CameraSemantics.create(CameraResolver.Ctx(classLoader, hookParam.appInfo), TAG) ?: return
        val style = semantics.cachedUnique("style version", ::isIntGetter) {
            CameraCapabilityGates.styleVersion(semantics.dex)
        }
        val depth = semantics.cachedUnique("wide depth expansion", validate = {
            Modifier.isStatic(it.modifiers) && it.returnType == java.lang.Boolean.TYPE && it.parameterCount == 1
        }) { CameraCapabilityGates.wideDepthExpand(semantics.dex) }
        val scene = semantics.cachedUnique("smart scene mask", ::isIntGetter) {
            CameraCapabilityGates.smartSceneMask(semantics.dex)
        }
        // These getters are small enough for dex2oat to inline, so their callers must be deoptimized.
        semantics.cachedMethods("capability gate callers", validate = { true }) {
            semantics.dex.callers(listOfNotNull(style, depth, scene).map { MethodDescriptorCodec.descriptor(it) })
        }.orEmpty().forEach(::deoptimize)

        style?.hook("cam_style_version") {
            after { param ->
                if (filterColorPad) param.result = maxOf(param.result as Int, FILTER_COLOR_PAD_STYLE_VERSION)
            }
        }
        depth?.hook("cam_wide_depth_expand") { after { param -> if (wideDepthExpand) param.result = true } }
        scene?.hook("cam_smart_scene_mask") {
            after { param ->
                if (videoSceneSuggestion) param.result = param.result as Int or SMART_SCENE_VIDEO
            }
        }
        DebugLog.i(TAG, "capability gates: style=${style != null}, " +
            "wideDepth=${depth != null}, videoScene=${scene != null}")
    }

    private fun isIntGetter(method: Method) = !Modifier.isStatic(method.modifiers) &&
        method.returnType == Integer.TYPE && method.parameterCount == 0
}
