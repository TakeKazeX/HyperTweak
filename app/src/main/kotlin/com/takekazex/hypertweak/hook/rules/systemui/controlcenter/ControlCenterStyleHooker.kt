package com.takekazex.hypertweak.hook.rules.systemui.controlcenter

import android.content.ContentResolver
import android.provider.Settings
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostContext
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.dex.DexRuntime
import com.takekazex.hypertweak.hook.base.dex.MethodDescriptorCodec
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.platform.PlatformLevel
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Unlocks the classic / new Control Center style switch on HyperOS 4.
 *
 * SystemUI's `ControlCenterSettingsRepositoryImpl` computes `forceUseControlCenter = true` on
 * flagship phones, pads, and foldables; `ControlCenterSettingsInteractor` then publishes
 * `Settings.System.force_use_control_panel = 1` and forces `use_control_panel` back to `1`.
 *
 * Clearing `forceUseControlCenter` and syncing `force_use_control_panel = 0` lets SystemUI's
 * preserved classic QS panel (`MiuiQSFragment` / `MiuiQSPanel`) and Settings' style picker work.
 * Turning the switch off restores the native `forceUseControlCenter` value, writes back
 * `force_use_control_panel`, and resets `use_control_panel = 1` when the device natively enforces
 * the new style so the user is never stranded in classic mode without a Settings entry.
 */
internal object ControlCenterStyleHooker : StaticHooker() {
    private const val TAG = "ControlCenterStyle"
    private const val KEY_FORCE_USE_CONTROL_PANEL = "force_use_control_panel"
    private const val KEY_USE_CONTROL_PANEL = "use_control_panel"

    private val enabled by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_CONTROL_CENTER_UNLOCK_CLASSIC_STYLE, false)
    }

    private data class Targets(
        val constructor: Constructor<*>,
        val forceField: Field,
        val mapEmit: Method,
        val mapOwnerField: Field,
    )

    private var targets: Targets? by generationState { null }
    private var repositoryRef: WeakReference<Any>? by generationState { null }
    private var nativeForceUse: Boolean? by generationState { null }

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = enabled

    init {
        hostRecovery(HostRecoveryPhase.CONTENT) {
            refreshSettings()
        }
    }

    override fun saveHotReloadState(): Any? {
        val repo = repositoryRef?.get() ?: return null
        val native = nativeForceUse ?: return null
        return arrayOf<Any?>(WeakReference(repo), native)
    }

    override fun restoreHotReloadState(state: Any?) {
        val payload = state as? Array<*> ?: return
        if (payload.size != 2) return
        val repo = (payload[0] as? WeakReference<*>)?.get() ?: return
        val native = payload[1] as? Boolean ?: return
        repositoryRef = WeakReference(repo)
        nativeForceUse = native
        refreshSettings()
    }

    override fun onHook() {
        if (!PlatformLevel.isOs4 || !isMainProcess) return
        val apk = hookParam.appInfo?.sourceDir ?: return
        prepareDexTargets(TAG, resolve = {
            val index = DexRuntime.operands(apk)
            val contract = ControlCenterStyleContract.resolve(index) ?: return@prepareDexTargets null
            Targets(
                constructor = MethodDescriptorCodec.constructor(
                    MethodDescriptorCodec.descriptor(contract.constructor),
                    classLoader,
                )?.apply { isAccessible = true } ?: return@prepareDexTargets null,
                forceField = index.field(contract.forceField, classLoader)?.apply { isAccessible = true }
                    ?.takeIf { it.type == Boolean::class.javaPrimitiveType }
                    ?: return@prepareDexTargets null,
                mapEmit = index.method(contract.mapEmit, classLoader)?.apply { isAccessible = true }
                    ?: return@prepareDexTargets null,
                mapOwnerField = index.field(contract.mapOwnerField, classLoader)?.apply { isAccessible = true }
                    ?: return@prepareDexTargets null,
            )
        }) { resolved ->
            targets = resolved
            resolved.constructor.hook("control_center_style:repo_init") {
                after { param ->
                    if (generationRetired) return@after
                    val repo = param.thisObject
                    HookFailurePolicy.open(TAG, "repo constructor", Unit) {
                        captureAndApply(resolved, repo, syncSystemSettings = false)
                    }
                }
            }
            resolved.mapEmit.hook("control_center_style:map_emit") {
                before { param ->
                    if (generationRetired) return@before
                    val collector = param.thisObject
                    HookFailurePolicy.open(TAG, "map emit", Unit) {
                        val repo = resolved.mapOwnerField.get(collector) ?: return@open
                        val firstCapture = repositoryRef?.get() !== repo
                        captureAndApply(resolved, repo, syncSystemSettings = firstCapture)
                    }
                }
            }
            // If SystemUI is already running when the switch is enabled or upgraded, prod the
            // use_control_panel observer so mapEmit delivers the living repository singleton.
            refreshSettings()
        }
    }

    fun refreshSettings() {
        val resolved = targets ?: return
        val repo = repositoryRef?.get()
        if (repo != null) {
            HookFailurePolicy.open(TAG, "refresh settings", Unit) {
                applyState(resolved, repo, syncSystemSettings = true)
            }
        } else if (enabled) {
            // Wake SettingsProxyExt.observerFlow without modifying stored values.
            notifyUseControlPanelChanged()
        }
    }

    @Synchronized
    private fun captureAndApply(resolved: Targets, repo: Any, syncSystemSettings: Boolean) {
        if (repositoryRef?.get() !== repo) {
            repositoryRef = WeakReference(repo)
            if (nativeForceUse == null) {
                nativeForceUse = resolved.forceField.getBoolean(repo)
            }
        }
        applyState(resolved, repo, syncSystemSettings)
    }

    @Synchronized
    private fun applyState(resolved: Targets, repo: Any, syncSystemSettings: Boolean) {
        val native = nativeForceUse ?: resolved.forceField.getBoolean(repo).also { nativeForceUse = it }
        val desiredForce = if (enabled) false else native
        val currentForce = resolved.forceField.getBoolean(repo)
        if (currentForce != desiredForce) {
            resolved.forceField.setBoolean(repo, desiredForce)
            DebugLog.i(TAG, "forceUseControlCenter: $currentForce -> $desiredForce (enabled=$enabled, native=$native)")
        }
        if (!syncSystemSettings) return
        val desiredForceInt = if (desiredForce) 1 else 0
        writeSystemIntForOwner(KEY_FORCE_USE_CONTROL_PANEL, desiredForceInt)
        if (!enabled && native) {
            writeSystemIntForOwner(KEY_USE_CONTROL_PANEL, 1)
        } else {
            notifyUseControlPanelChanged()
        }
    }

    private fun writeSystemIntForOwner(key: String, value: Int) {
        val resolver = HostContext.appContextOrNull?.contentResolver ?: return
        runCatching {
            val putIntForUser = HostAccess.requirePublicMethod(
                Settings.System::class.java,
                "putIntForUser",
                ContentResolver::class.java,
                String::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                accessible = true,
            )
            putIntForUser.invoke(null, resolver, key, value, 0)
        }.onFailure { err ->
            DebugLog.w(TAG, "putIntForUser($key=$value) failed, falling back to putInt: ${err.message}")
            runCatching { Settings.System.putInt(resolver, key, value) }
                .onFailure { fallbackErr -> DebugLog.w(TAG, "putInt($key=$value) failed: ${fallbackErr.message}") }
        }
    }

    private fun notifyUseControlPanelChanged() {
        val resolver = HostContext.appContextOrNull?.contentResolver ?: return
        runCatching {
            resolver.notifyChange(Settings.System.getUriFor(KEY_USE_CONTROL_PANEL), null)
        }.onFailure { err ->
            DebugLog.w(TAG, "notifyChange($KEY_USE_CONTROL_PANEL) failed: ${err.message}")
        }
    }
}
