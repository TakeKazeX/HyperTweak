package com.takekazex.hypertweak.hook.rules.camera

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.HostClass
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.settings.contract.CameraSettingsKeys

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Modifier

object CameraUltraQualityHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingCameraUltraHdQuality || settingCameraSelfieSettings

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingCameraUltraHdQuality by hookSetting(false) {
        Preferences.getBoolean(CameraSettingsKeys.KEY_CAMERA_ULTRA_HD_QUALITY, false)
    }
    private val settingCameraSelfieSettings by hookSetting(false) {
        Preferences.getBoolean(CameraSettingsKeys.KEY_CAMERA_SELFIE_SETTINGS, false)
    }

    private const val TAG = "CamUltraQuality"
    private const val PACKAGE = "com.android.camera"
    private val hostProfile by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        CameraHostProfile.resolve(CameraResolver.Ctx(classLoader, hookParam.appInfo), TAG)
    }

    override fun onHook() {
        if (hookParam.packageName != PACKAGE) return
        CameraApplicationInit.afterConfigProviderCreate(this) {
            installHooks()
        }
    }

    private fun installHooks() {
        val features: List<Pair<String, () -> Unit>> = listOf(
            "hookImageQuality" to { hookImageQuality() },
            "hookSelfieCapabilityGates" to { hookSelfieCapabilityGates() },
            "hookSelfieMirrorPreference" to { hookSelfieMirrorPreference() },
            "hookCommonMirrorPreference" to { hookCommonMirrorPreference() },
        )
        features.forEach { (name, install) ->
            runCatching(install).onFailure { DebugLog.w(TAG, "$name initialization failed; other features continue", it) }
        }
    }

    private fun hookImageQuality() {
        val profile = hostProfile ?: return
        val semantics = CameraSemantics.create(CameraResolver.Ctx(classLoader, hookParam.appInfo), TAG) ?: return
        val gate = semantics.cachedUnique("JPEG quality capability",
            validate = { profile.isConfigGetter(it, java.lang.Boolean.TYPE) }) {
            semantics.dex.strings("pref_camera_jpegquality_key").filter { ref ->
                semantics.reflect(ref)?.returnType?.isEnum == true
            }.flatMap {
                semantics.dex.code(it).calls.map { call -> call.method }
            }.filter { DexOperandIndex.isInstanceGetter(it, DexOperandIndex.descriptor(profile.configType), "Z") }
        } ?: return
        val methods = listOfNotNull(gate, profile.configInstance()?.javaClass?.let {
            profile.configMethod(it, gate.name, java.lang.Boolean.TYPE)
        }).distinct()
        methods.forEach { method ->
            deoptimize(method)
            method.hook("cam_ultra_quality_${method.declaringClass.name}") {
                after { param -> if (cameraUltraHdQuality()) param.result = true }
            }
        }
        DebugLog.i(TAG, "native JPEG quality capability hooked through its preference consumer")
    }


    private fun cameraUltraHdQuality(): Boolean =
        settingCameraUltraHdQuality

    private fun hookSelfieMirrorPreference() {
        val clazz = CameraFeatureResolver.selfieSettings(
            CameraResolver.Ctx(classLoader, hookParam.appInfo), TAG,
        ) ?: return
        val method = HostSelect.method(clazz) { name("addCurrentPreferences"); noParams() } ?: return
        val semantics = CameraSemantics.create(CameraResolver.Ctx(classLoader, hookParam.appInfo), TAG) ?: return
        val ids = semantics.cachedValues("front mirror preference resources", validate = { values ->
            values.all { it.toIntOrNull() != null }
        }) {
            semantics.dex.preferenceResources("pref_front_mirror_boolean_key").map { it.toString() }
        }.orEmpty().map(String::toInt)
        if (ids.size != 2) { DebugLog.w(TAG, "mirror preference resources are not unique"); return }
        val groupField = generateSequence(clazz) { it.superclass }.flatMap { it.declaredFields.asSequence() }
            .firstOrNull { it.name == "mPreferenceGroup" }?.apply { isAccessible = true } ?: return
        val add = clazz.methods.singleOrNull {
            it.name == "addCheckBoxPreference" && it.parameterCount == 5 &&
                HostClass.isNamed(it.parameterTypes[0], "androidx.preference.PreferenceGroup")
        }?.apply { isAccessible = true } ?: return
        deoptimize(method)
        method.hook("cam_selfie_mirror_preference") {
            before { param ->
                if (!settingCameraSelfieSettings) return@before
                runCatching {
                    val group = groupField.get(param.thisObject) ?: return@runCatching
                    add.invoke(param.thisObject, group, "pref_front_mirror_boolean_key", true, ids[0], ids[1])
                }.onFailure {
                    DebugLog.w(TAG, "native selfie mirror preference creation skipped", it)
                }
            }
        }
    }

    private fun hookCommonMirrorPreference() {
        val clazz = CameraFeatureResolver.commonSettings(
            CameraResolver.Ctx(classLoader, hookParam.appInfo), TAG,
        ) ?: return
        val method = HostSelect.method(clazz) { name("addCommonPreferences1"); noParams() } ?: return
        val semantics = CameraSemantics.create(CameraResolver.Ctx(classLoader, hookParam.appInfo), TAG) ?: return
        val groupClass = HostClass.forName("androidx.preference.PreferenceGroup", classLoader)
        val groupField = generateSequence(clazz) { it.superclass }.flatMap { it.declaredFields.asSequence() }
            .firstOrNull { it.name == "mPreferenceGroup" }?.apply { isAccessible = true } ?: return
        val find = groupClass.methods.singleOrNull {
            it.parameterTypes.contentEquals(arrayOf(CharSequence::class.java)) &&
                HostClass.isNamed(it.returnType, "androidx.preference.Preference")
        } ?: return
        val preference = HostClass.forName("androidx.preference.Preference", classLoader)
        val remove = semantics.cachedUnique("preference removal", validate = {
            it.declaringClass == groupClass && it.returnType == java.lang.Boolean.TYPE &&
                it.parameterTypes.contentEquals(arrayOf(preference))
        }) {
            semantics.dex.declared(DexOperandIndex.descriptor(groupClass)).filter { ref ->
                ref.returnType == "Z" && ref.parameterTypes.map(CharSequence::toString) == listOf("Landroidx/preference/Preference;") &&
                    semantics.dex.code(ref).calls.any { it.method.name == "remove" && it.method.definingClass == "Ljava/util/ArrayList;" }
            }
        } ?: return
        deoptimize(method)
        method.hook("cam_remove_common_selfie_mirror") {
            after { param ->
                if (!settingCameraSelfieSettings) return@after
                runCatching {
                    val group = groupField.get(param.thisObject) ?: return@runCatching
                    val pref = find.invoke(group, "pref_front_mirror_boolean_key")
                    if (pref != null) remove.invoke(group, pref)
                }.onFailure {
                    DebugLog.w(TAG, "common selfie mirror removal skipped", it)
                }
            }
        }
    }

    private fun hookSelfieCapabilityGates() {
        val semantics = CameraSemantics.create(CameraResolver.Ctx(classLoader, hookParam.appInfo), TAG) ?: return
        val keys = listOf("pref_ai_aperture_key", "pref_beautify_nevus_wipe_switch",
            "pref_beautify_makeup_male_switch", "pref_photo_selfie_setting")
        keys.forEach { key ->
            val gate = semantics.preferenceGate(key) ?: return@forEach
            if (!Modifier.isStatic(gate.modifiers)) return@forEach
            deoptimize(gate)
            gate.hook("cam_selfie_$key") {
                after { param ->
                    if (settingCameraSelfieSettings) param.result = true
                }
            }
        }
    }

}
