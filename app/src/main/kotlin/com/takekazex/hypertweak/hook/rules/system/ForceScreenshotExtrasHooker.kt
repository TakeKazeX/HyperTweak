package com.takekazex.hypertweak.hook.rules.system

import android.hardware.display.DisplayManager
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.dex.DexFeature
import com.takekazex.hypertweak.hook.base.dex.DexRuntime
import com.takekazex.hypertweak.util.logging.DebugLog
import java.io.File

private object ForceScreenshotExtrasFeature : DexFeature {
    override val id = "system.force_screenshot_extras"
    override val schema = 1
}

/**
 * HyperCeiler-parity screenshot extensions, limited to the Xiaomi OS4 framework:
 * - hide screenshot/recording detection callbacks;
 * - let secure windows reach virtual displays used by screen recording;
 * - make WindowState.isSecureLocked answer false outside Surface creation.
 *
 * This is a separate WHEN_ENABLED hooker so the switch-off state has no hot-path hook and a
 * missing extension symbol cannot disable the core ForceScreenshotHooker.
 */
object ForceScreenshotExtrasHooker : StaticHooker() {
    private const val TAG = "ForceScreenshotExtras"
    private const val SERVICES = "/system/framework/services.jar"

    override val hookerName = TAG
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    private var extras: ForceScreenshotExtras? by generationState { null }

    override fun isFeatureEnabled(): Boolean = ForceScreenshotHooker.isExtensionEnabled

    fun refreshSettings(): Boolean {
        refreshFeatureState()
        return !isFeatureEnabled() || isHooked
    }

    override fun onHook() {
        extras = null
        runCatching {
            val cached = resolve(cacheOnly = true)
            DebugLog.d(TAG, "prepare cached=${cached != null}")
            if (cached != null) install(cached) else prepareDexTargets(
                name = ForceScreenshotExtrasFeature.id,
                resolve = { resolve(cacheOnly = false) },
                install = ::install,
            )
        }.onFailure { DebugLog.hookFailed(TAG, "screenshot extension preparation", it) }
    }

    private fun resolve(cacheOnly: Boolean): ForceScreenshotExtras? = DexRuntime.resolve(
        feature = ForceScreenshotExtrasFeature,
        apkPath = SERVICES,
        cacheDir = dexCacheDirectory ?: File("/data/system/hypertweak/cache"),
        cacheOnly = cacheOnly,
        compute = { ForceScreenshotExtrasResolver(DexRuntime.operands(SERVICES)).resolve() },
        decode = { values, _ -> ForceScreenshotExtras.decode(values, classLoader) },
    )

    private fun install(target: ForceScreenshotExtras) {
        DebugLog.d(TAG, "install callers=${target.isSecureLockedCallers.size} creators=${target.virtualDisplayCreators.size}")
        try {
            target.isSecureLockedCallers.forEach { caller ->
                check(deoptimize(caller)) { "Cannot deoptimize secure predicate caller: $caller" }
            }
            check(deoptimize(target.isSecureLocked)) { "Cannot deoptimize secure predicate: $target.isSecureLocked" }

            target.isSecureLocked.hook("force_screenshot_secure_locked") {
                before { param ->
                    if (extras === target && !isSurfaceCreationCall()) param.result = false
                }
            }
            target.registerScreenCaptureObserver.hook("force_screenshot_capture_observer") {
                before { param -> if (extras === target) param.result = null }
            }
            target.registerScreenRecordingCallback.hook("force_screenshot_recording_callback") {
                before { param -> if (extras === target) param.result = false }
            }
            target.virtualDisplayCreators.forEach { method ->
                method.hook("force_screenshot_virtual_display_${method.parameterCount}") {
                    before { param -> if (extras === target) param.args[1] = true }
                }
            }
            target.virtualDisplayLocked.hook("force_screenshot_virtual_display_locked") {
                before { param ->
                    if (extras !== target) return@before
                    val args = param.args
                    val caller = args.getOrNull(2) as? Int
                    // Keep app-created, non-MediaProjection virtual displays native.
                    if (caller != null && caller >= 10000 && args.getOrNull(1) == null) return@before
                    val index = target.virtualDisplayFlagsIndex
                    val flags = args.getOrNull(index) as? Int ?: return@before
                    args[index] = flags or DisplayManager.VIRTUAL_DISPLAY_FLAG_SECURE
                }
            }
            extras = target
            DebugLog.i(TAG, "detection, recording and virtual-display hooks ready")
        } catch (t: Throwable) {
            // Keep this extension optional: the core display-capture policy is already independent.
            DebugLog.hookFailed(TAG, "screenshot extension contract", t)
        }
    }

    /** Mirrors HyperCeiler's surface-creation exception; failure keeps the native verdict. */
    private fun isSurfaceCreationCall(): Boolean = runCatching {
        StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE).walk { frames ->
            frames.limit(16).anyMatch { frame ->
                val owner = frame.declaringClass?.name ?: return@anyMatch false
                frame.declaringClass?.classLoader === classLoader &&
                    ((frame.methodName == "setInitialSurfaceControlProperties" && owner.endsWith("WindowState")) ||
                        (frame.methodName == "createSurfaceLocked" && owner.endsWith("WindowStateAnimator")))
            }
        }
    }.getOrDefault(true)

    override fun recoverHotReloadHosts() {
        refreshSettings()
    }

    override fun onPrepareHotReload() {
        extras = null
    }
}
