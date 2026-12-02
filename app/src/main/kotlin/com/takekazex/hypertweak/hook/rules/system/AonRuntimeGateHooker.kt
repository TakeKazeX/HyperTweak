package com.takekazex.hypertweak.hook.rules.system

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.util.logging.DebugLog

/**
 * Forces the AON runtime capability resources in system_server so the sensor services actually
 * act on the Settings toggles revealed by [com.takekazex.hypertweak.hook.rules.settings.VisualPerceptionSettingsHooker].
 *
 * The Settings-side unlock only reveals rows; the feature code that consumes them lives in
 * `miui-services.jar` inside system_server and gates on `android.miui` resource bools read through
 * `Resources#getBoolean(int)` at boot (see docs/FEATURE_DETAIL.md, "AON Visual Perception &
 * Air-Gesture Unlocks"). We force only the ids of the three visual-perception gates:
 *  - 0x110500a0 = config_aon_anti_burn_available  → AntiburnScreenController (非注视感知)
 *  - 0x110500a3 = config_aon_screen_off_available  → MiuiAttentionDetector (感知锁屏)
 *  - 0x110500a4 = config_aon_screen_on_available   → MiuiAttentionDetector (靠近亮屏)
 *
 * Ids are compile-time constants of the `android.miui` resource package; verified against
 * OS4.0.0.25.XPMCNXM device `miui-services.jar` and framework-ext-res `public.xml`. On other
 * builds a drifted id simply never matches and the hook is a no-op (original behaviour).
 *
 * Effect is gated by the 解锁更多主动视觉感知 preference read per call; values apply from the next
 * settings change by refreshing the existing native controllers on their owning handlers.
 */
object AonRuntimeGateHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingUnlockMoreVisualPerception

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingUnlockMoreVisualPerception by hookSetting(false) { Preferences.getBoolean(PlatformSettingsKeys.KEY_UNLOCK_MORE_VISUAL_PERCEPTION, false) }

    private var retired by generationState { false }
    private val nativeRead = ThreadLocal<Boolean>()

    private fun nativeBoolean(context: android.content.Context, id: Int): Boolean {
        nativeRead.set(true)
        return try { context.resources.getBoolean(id) } finally { nativeRead.remove() }
    }

    fun refreshSettings(): Boolean = HookFailurePolicy.open(TAG, "refresh living AON hosts", false) {
        AonLiveHosts.refresh(classLoader, !retired && settingUnlockMoreVisualPerception, ::nativeBoolean)
        true
    }

    override fun recoverHotReloadHosts() { refreshSettings() }

    override fun onPrepareHotReload() {
        retired = true
        refreshSettings()
    }

    private const val TAG = "AonRuntimeGate"

    /** config_aon_anti_burn_available (0x110500a0). */
    private const val ID_ANTI_BURN = 0x110500a0

    /** config_aon_screen_off_available (0x110500a3). */
    private const val ID_AON_SCREEN_OFF = 0x110500a3

    /** config_aon_screen_on_available (0x110500a4). */
    private const val ID_AON_SCREEN_ON = 0x110500a4

    private val visualPerceptionIds = intArrayOf(ID_ANTI_BURN, ID_AON_SCREEN_OFF, ID_AON_SCREEN_ON)

    override fun onHook() {
        retired = false
        // Initialized controllers retain their native observers. Keep their registration funnels
        // inert when the module is disabled on an unsupported device, including delayed callbacks.
        val anti = "com.android.server.sensors.AntiburnScreenController".toClassOrNull()
        anti?.declaredMethods?.filter { it.parameterCount == 0 && it.name in setOf(
            "registerActivityChangeListener", "registerBroadCastListener", "registerSensorManager",
            "registerFoldStateListener", "startScheduler", "registerAonFaceListener"
        ) }?.forEach { method ->
            deoptimize(method)
            method.hook { before { param ->
                HookFailurePolicy.open(TAG, "anti-burn capability", Unit) {
                    val context = HostAccess.read(param.thisObject, "mContext") as? android.content.Context ?: return@open
                    if ((retired || !settingUnlockMoreVisualPerception) && !nativeBoolean(context, ID_ANTI_BURN)) param.result = null
                }
            } }
        }

        val resources = "android.content.res.Resources".toClassOrNull() ?: run { DebugLog.hookSkipped("AonRuntimeGateHooker", "android.content.res.Resources", "not found on host"); return }
        val method = runCatching {
            HostAccess.requireDeclaredMethod(resources, "getBoolean", Int::class.javaPrimitiveType, accessible = false)
        }.getOrNull() ?: return
        method.hook("aon_runtime_visual_gates") { after { param ->
            val id = param.args.getOrNull(0) as? Int ?: return@after
            if (id !in visualPerceptionIds) return@after
            if (param.result == true) return@after
            runCatching {
                if (!retired && nativeRead.get() != true && settingUnlockMoreVisualPerception) {
                    param.result = true
                }
            }.onFailure { t ->
                DebugLog.w(TAG, "failed to force AON resource 0x${id.toString(16)}", t)
            }
        } }
        DebugLog.d(TAG, "forcing AON visual-perception runtime gates ${visualPerceptionIds.joinToString { "0x${it.toString(16)}" }}")
    }
}
