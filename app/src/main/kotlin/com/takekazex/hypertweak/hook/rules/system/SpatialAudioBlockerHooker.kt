package com.takekazex.hypertweak.hook.rules.system

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.cachedDeclaredField
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import com.takekazex.hypertweak.hook.base.dex.DexRuntime

import android.os.Bundle
import com.takekazex.hypertweak.util.logging.DebugLog
import android.view.View
import android.widget.TextView
import java.lang.reflect.Modifier
import java.util.concurrent.CompletableFuture
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.rules.shared.AirPodsScope
import org.luckypray.dexkit.DexKitBridge
import com.takekazex.hypertweak.util.platform.ResourceLookup

/** Hooks the concrete AirPods and MiLink paths found in the shipped APKs. */
object SpatialAudioBlockerHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingForceAdaptiveAnc || settingDisableSpatialAudio

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingForceAdaptiveAnc by hookSetting(false) { Preferences.getBoolean(PlatformSettingsKeys.KEY_FORCE_ADAPTIVE_ANC, false) }
    private val settingDisableSpatialAudio by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_DISABLE_SPATIAL_AUDIO, false)
    }

    private const val TAG = "SpatialAudio"

    override fun onHook() {
        runCatching {
            if (hookParam.packageName == "com.xiaomi.bluetooth") hookBluetooth()
            if (hookParam.packageName == "com.milink.service") hookMiLink()
        }.onFailure { DebugLog.e(TAG, "spatial/anc hook setup failed", it) }
    }

    private data class BluetoothTargets(val airCore: Class<*>?, val storage: Class<*>?, val repository: Class<*>?) {
        val complete get() = airCore != null && storage != null && repository != null
        val missing get() = listOfNotNull("airCore".takeIf { airCore == null },
            "storage".takeIf { storage == null }, "repository".takeIf { repository == null })
    }

    /** The three fallback names, including which ones this host build lacks, keyed by full APK hash. */
    private object BluetoothTargetsFeature : com.takekazex.hypertweak.hook.base.dex.DexFeature {
        override val id = "bluetooth.spatial_audio.targets"
        override val schema = 1
    }

    private fun directBluetoothTargets() = BluetoothTargets(
        // C5604b.m17767r(BluetoothDevice, String, String), logged as AirCoreManager.setCommand.
        airCore = findFirstClass("p145l1.C5604b", "l1.C1554b"),
        storage = findFirstClass("p156n1.C6409a", "n1.C1582a"),
        repository = findFirstClass("p169q0.C6614a", "q0.C1602a"),
    )

    /**
     * Fallback string-marker queries for the targets [direct] did not find by name; worker only.
     * They run on this contract's own bridge, so a failing query throws out of the scan and nothing
     * is cached; only a completed scan records a target as missing on this build.
     */
    private fun scanBluetoothTargets(bridge: DexKitBridge, direct: BluetoothTargets): BluetoothTargets {
        fun find(markerSets: List<Array<String>>, valid: (Class<*>) -> Boolean): Class<*>? = markerSets.firstNotNullOfOrNull { markers ->
            bridge.findClass { matcher { usingStrings(*markers) } }.singleOrNull()?.name
                ?.let(::findClass)?.takeIf(valid)
                ?.also { DebugLog.d(TAG, "resolved ${it.name} using DexKit(${markers.toList()})") }
        }
        return BluetoothTargets(
            airCore = direct.airCore ?: find(listOf(arrayOf("AirCoreManager", "setCommand"))) { true },
            // C6409a is the AirpodsModel persistence boundary used by get/set/notify Bundle calls.
            // OS4.0.0.24 moved it to a static utility (AirLocalStorage -> f2.a); the dex names stay
            // stable but DexKit's broad string markers now collide with unrelated classes, so resolve
            // with a unique device/VidPid marker and a semantic (method-shape) validator.
            storage = direct.storage ?: find(listOf(
                arrayOf("not bonded device clear: ", "isFeatureSupport"),
                arrayOf("AirLocalStorage", "AirpodsModel"),
            ), ::isStorage),
            // Repository provider path carries the same key/value in a Bundle. On OS4.0.0.24 the
            // "airpodsRepository"/"send_command" strings moved into the content-provider dispatch
            // helper (h1.a) and the old class name now DexKit-resolves to an empty shell, so use the
            // unique AirRepository_BT tag + a Bundle-method validator.
            repository = direct.repository ?: find(listOf(
                arrayOf("AirRepository_BT", "send_command"),
                arrayOf("airpodsRepository", "send_command"),
            ), ::isRepository),
        )
    }

    private fun isStorage(type: Class<*>) =
        type.declaredMethods.any { m -> m.parameterTypes.any { p -> p == android.bluetooth.BluetoothDevice::class.java } }
    private fun isRepository(type: Class<*>) =
        type.declaredMethods.any { m -> m.parameterTypes.any { p -> p == Bundle::class.java } }

    /**
     * Direct names first, DexKit string markers only as a fallback. The fallback result is one
     * cached contract that also records the targets this build lacks, so a host missing one of them
     * neither rescans on every start nor waits for the worker: the install thread replays it, and
     * only a cold cache scans (0.5 s on the Bluetooth process install thread) on the worker.
     */
    private fun resolveBluetoothTargets(): BluetoothTargets? {
        val direct = directBluetoothTargets()
        if (direct.complete) return direct
        val info = hookParam.appInfo ?: return direct
        val apk = info.sourceDir ?: return direct
        return DexRuntime.resolve(
            feature = BluetoothTargetsFeature, apkPath = apk, cacheDir = DexRuntime.cacheDirectory(info),
            appInfo = info, cacheEmpty = true,
            compute = { session ->
                val scanned = requireNotNull(session.dexKit { bridge -> scanBluetoothTargets(bridge, direct) }) {
                    "DexKit session unavailable"
                }
                buildMap {
                    scanned.airCore?.let { put("airCore", it.name) }
                    scanned.storage?.let { put("storage", it.name) }
                    scanned.repository?.let { put("repository", it.name) }
                }
            },
            decode = { values, _ ->
                // A recorded name that no longer loads, or fails its shape, invalidates the entry.
                fun load(key: String, valid: (Class<*>) -> Boolean = { true }): Class<*>? =
                    values[key]?.let { name -> requireNotNull(findClass(name)?.takeIf(valid)) { "stale $key=$name" } }
                BluetoothTargets(
                    airCore = direct.airCore ?: load("airCore"),
                    storage = direct.storage ?: load("storage", ::isStorage),
                    repository = direct.repository ?: load("repository", ::isRepository),
                )
            },
        )
    }

    private fun hookBluetooth() = prepareCachedDexTargets("bluetooth.spatial_audio", resolve = ::resolveBluetoothTargets) { targets ->
        if (targets.missing.size == 3) {
            DebugLog.hookSkipped(TAG, "bluetooth spatial-audio targets", "none of airCore/storage/repository on this host build")
            return@prepareCachedDexTargets
        }
        if (targets.missing.isNotEmpty()) DebugLog.w(TAG, "bluetooth spatial-audio targets missing=${targets.missing}")
        installBluetooth(targets)
    }

    private fun installBluetooth(targets: BluetoothTargets) {
        targets.airCore?.declaredMethods?.filter { it.parameterTypes.size == 3 &&
            it.parameterTypes[0] == android.bluetooth.BluetoothDevice::class.java &&
            it.parameterTypes[1] == String::class.java && it.parameterTypes[2] == String::class.java
        }?.forEach { method -> method.hook {
            before { param -> runCatching {
                // The transport class is AirPods-oriented, but its device argument is still the
                // authority: do not rewrite a common/non-AirPods call just because it has a device.
                if (!isAirPodsTransport(param.thisObjectOrNull, param.args)) return@runCatching
                normalizeValue(param.args, 1, 2)
            }.onFailure { DebugLog.e(TAG, "AirCore command conversion failed", it) } }
        } }

        targets.storage?.declaredMethods
            ?.filter { it.parameterTypes.any { parameter -> parameter == android.bluetooth.BluetoothDevice::class.java } }
            ?.forEach { method -> method.hook {
                before { param ->
                    if (!isAirPodsTransport(param.thisObjectOrNull, param.args)) return@before
                    findKeyValueIndexes(param.args)?.let { (keyIndex, valueIndex) ->
                        normalizeValue(param.args, keyIndex, valueIndex)
                    }
                }
                after { param ->
                    if (!isAirPodsTransport(param.thisObjectOrNull, param.args)) return@after
                    param.result = normalizeResult(param.result, keyFrom(param.args), *param.args)
                }
            } }

        targets.repository?.declaredMethods?.filter { it.parameterTypes.any { p -> p == Bundle::class.java } }
            ?.forEach { method -> method.hook { before { param ->
                val bundle = param.args.lastOrNull { it is Bundle } as? Bundle ?: return@before
                normalizeBundle(bundle, *param.args)
            }
            after { param ->
                val bundle = param.result as? Bundle ?: return@after
                normalizeBundle(bundle, *param.args)
            } } }
    }

    private fun hookMiLink() {
        findClass("com.miui.headset.runtime.AncBatteryController")?.let { type ->
            type.declaredMethods.filter { it.name == "setHeadTracking" }.forEach { method -> method.hook {
                before { param ->
                    if (disableSpatialEnabled() && isAirPodsCall(param.thisObject, param.args)) {
                        param.result = 201
                    }
                }
            } }
            type.declaredMethods.filter { it.name == "setMiAudioEffect" }.forEach { method -> method.hook {
                before { param ->
                    if (disableSpatialEnabled() && isAirPodsCall(param.thisObject, param.args) && param.args.size > 1) {
                        param.args[1] = 0
                    }
                }
            } }
            type.declaredMethods.filter { it.name == "getMiAudioEffect" }.forEach { method -> method.hook {
                after { param ->
                    if (disableSpatialEnabled() && isAirPodsCall(param.thisObject, param.args)) {
                        param.result = 0
                    }
                }
            } }
        }
        findClass("com.xiaomi.mxbluetoothsdk.manager.MxBluetoothManager")?.let { type ->
            type.declaredMethods.filter { it.name == "setSpatialMode" }.forEach { method -> method.hook {
                before { param ->
                    if (disableSpatialEnabled() && isAirPodsCall(param.thisObject, param.args) && param.args.size > 1) {
                        param.args[1] = 0
                    }
                }
            } }
            type.declaredMethods.filter { it.name == "getSpatialMode" }.forEach { method -> method.hook {
                after { param ->
                    if (disableSpatialEnabled() && isAirPodsCall(param.thisObject, param.args)) {
                        param.result = disabledValue(method.returnType)
                    }
                }
            } }
        }
        // Both MiLink spatial cards call this service method. Complete the request
        // locally instead of allowing the async client call to change headset state.
        findClass("com.miui.circulate.api.protocol.headset.HeadsetServiceController")?.let { type ->
            type.declaredMethods.filter { it.name == "setAudioEffect" && it.parameterTypes.size == 2 }
                .forEach { method -> method.hook {
                    before { param ->
                        if (disableSpatialEnabled() && isAirPodsCall(param.thisObject, param.args)) {
                            param.result = CompletableFuture.completedFuture(100)
                        }
                    }
                } }
        }
        findClass("com.miui.headset.runtime.ProfileImpl")?.let { type ->
            type.declaredMethods.filter {
                it.name == "updateHeadsetAudioEffect" && it.parameterTypes.size == 4 &&
                    it.parameterTypes.last() == Int::class.javaPrimitiveType
            }.forEach { method -> method.hook {
                before { param ->
                    if (disableSpatialEnabled() && isAirPodsCall(param.thisObject, param.args)) {
                        param.args[param.args.lastIndex] = 0
                    }
                }
            } }
        }
        // The UI is a custom View section, not a PreferenceScreen. Resolve both spatial-audio
        // cards by their unique log markers and HeadSetsDetail constructor/field contract rather
        // than short obfuscated names that shift across MiLink updates.
        hookMiLinkSpatialCards()
        findRuntimeClass("j", "C6412j", "updateMode: ")?.let { type ->
            type.declaredConstructors.forEach { ctor -> ctor.hook { after { param ->
                if (!forceAdaptiveEnabled() || !isAirPodsCall(param.thisObject, emptyArray())) return@after
                val off = (field(param.thisObject, "h") ?: field(param.thisObject, "f21223h")) as? View
                val titleId = off?.let { ancTitleId(it, param.thisObject.javaClass.classLoader) } ?: 0
                val title: TextView? = if (titleId != 0) off?.findViewById(titleId) else null
                title?.post {
                    val current = title.text?.toString()
                    AirPodsScope.ancTitle(current, true, AirPodsScope.AIRPODS_TYPE)
                        ?.takeIf { it != current }
                        ?.let { title.text = it }
                }
            } } }
            type.declaredMethods.filter { (it.name == "z" || it.name == "m25135z") && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == Int::class.javaPrimitiveType }.forEach { method -> method.hook {
                before { param ->
                    // The converted AirPods adaptive state is rendered by the original OFF item.
                    if (forceAdaptiveEnabled() && isAirPodsCall(param.thisObject, param.args)) {
                        val mode = (param.args.getOrNull(0) as? Number)?.toInt() ?: return@before
                        param.args[0] = AirPodsScope.ancMode(mode, true, AirPodsScope.AIRPODS_TYPE)
                    }
                }
                after { param ->
                    if (forceAdaptiveEnabled() && isAirPodsCall(param.thisObject, param.args)) {
                        setAncAdaptiveText(param.thisObject)
                    }
                }
            } }
        }
        findClass("com.miui.circulate.api.protocol.headset.HeadsetServiceController")?.let { type ->
            type.declaredMethods.filter { it.name == "getBluetoothDeviceMode" }.forEach { method ->
                method.hook { after { param ->
                    if (forceAdaptiveEnabled() && isAirPodsCall(param.thisObject, param.args) && param.result == 4) {
                        param.result = 2
                    }
                } }
            }
        }
        findClass("com.miui.circulateplus.world.headset.HeadSetsDetail")?.let { type ->
            type.declaredMethods.filter { it.name == "E" && it.parameterTypes.contentEquals(arrayOf(Int::class.javaPrimitiveType)) }
                .forEach { method -> method.hook {
                    before { param ->
                        if (forceAdaptiveEnabled() && isAirPodsCall(param.thisObject, param.args)) {
                            val mode = (param.args.getOrNull(0) as? Number)?.toInt() ?: return@before
                            param.args[0] = AirPodsScope.ancMode(mode, true, AirPodsScope.AIRPODS_TYPE)
                        }
                    }
                } }
            type.declaredClasses.flatMap { outer -> listOf(outer) + outer.declaredClasses.toList() }
                .flatMap { it.declaredMethods.toList() }
                .filter { it.name == "onBluetoothModeChanged" && it.parameterTypes.size == 2 }
                .forEach { method -> method.hook {
                    before { param ->
                        if (forceAdaptiveEnabled() && isAirPodsCall(param.thisObject, param.args)) {
                            val mode = (param.args.getOrNull(1) as? Number)?.toInt() ?: return@before
                            param.args[1] = AirPodsScope.ancMode(mode, true, AirPodsScope.AIRPODS_TYPE)
                        }
                    }
                } }
        }
    }

    private fun isAirPodsCall(receiver: Any?, args: Array<out Any?>): Boolean =
        runCatching { AirPodsScope.isAirPodsScope(receiver, args, classLoader) }.getOrDefault(false)

    /**
     * Bluetooth-process gate. AirCore/AirLocalStorage/airpodsRepository are AirPods-only
     * transports, so a BluetoothDevice in the call graph is enough. On OS4.0.0.24 this process no
     * longer bundles HeadsetDeviceManager/HeadsetDeviceInfo, so the strict [isAirPodsScope] type
     * check can never resolve and would keep these rewrites from firing.
     */
    private fun isAirPodsTransport(receiver: Any?, args: Array<out Any?>): Boolean =
        runCatching { AirPodsScope.hasBluetoothDevice(receiver, *args) }.getOrDefault(false)

    private fun normalizeValue(args: Array<Any?>, keyIndex: Int, valueIndex: Int) {
        val key = args.getOrNull(keyIndex)?.toString() ?: return
        val original = args.getOrNull(valueIndex)?.toString() ?: return
        val replacement = when {
            key == "air_anc" -> AirPodsScope.ancValue(
                original,
                adaptiveEnabled(),
                AirPodsScope.AIRPODS_TYPE
            )
            isSpatialKey(key) -> AirPodsScope.spatialValue(
                original,
                disableSpatialEnabled(),
                AirPodsScope.AIRPODS_TYPE
            )
            else -> original
        }
        if (replacement != original) args[valueIndex] = replacement
    }

    private fun findKeyValueIndexes(args: Array<Any?>): Pair<Int, Int>? {
        val stringIndexes = args.indices.filter { args[it] is String }
        val keyIndex = stringIndexes.getOrNull(0) ?: return null
        val valueIndex = stringIndexes.getOrNull(1) ?: return null
        return keyIndex to valueIndex
    }

    private fun keyFrom(args: Array<Any?>): String? =
        args.firstOrNull { it is String }?.toString()

    private fun normalizeResult(result: Any?, key: String?, vararg scopeRoots: Any?): Any? = when (result) {
        is Bundle -> result.also { normalizeBundle(it, *scopeRoots) }
        is String -> when {
            key == "air_anc" -> AirPodsScope.ancValue(
                result,
                adaptiveEnabled(),
                AirPodsScope.AIRPODS_TYPE
            )
            isSpatialKey(key) -> AirPodsScope.spatialValue(
                result,
                disableSpatialEnabled(),
                AirPodsScope.AIRPODS_TYPE
            )
            else -> result
        }
        else -> result
    }

    private fun normalizeBundle(bundle: Bundle, vararg scopeRoots: Any?) {
        if (!isAirPodsTransport(null, arrayOf(bundle, *scopeRoots))) return
        val key = bundle.getString("extra_key") ?: return
        val original = bundle.getString("extra_value") ?: return
        val replacement = when {
            key == "air_anc" -> AirPodsScope.ancValue(
                original,
                adaptiveEnabled(),
                AirPodsScope.AIRPODS_TYPE
            )
            isSpatialKey(key) -> AirPodsScope.spatialValue(
                original,
                disableSpatialEnabled(),
                AirPodsScope.AIRPODS_TYPE
            )
            else -> original
        }
        if (replacement != original) bundle.putString("extra_value", replacement)
    }

    private fun adaptiveEnabled() = settingForceAdaptiveAnc

    private fun forceAdaptiveEnabled() = adaptiveEnabled()

    private fun disableSpatialEnabled() =
        settingDisableSpatialAudio

    private fun isSpatialKey(key: String?): Boolean = key?.contains("spatial", true) == true ||
        key?.contains("head_tracking", true) == true || key?.contains("headtracking", true) == true

    private data class MiLinkSpatialCards(
        val ownerType: Class<*>,
        val miAudioEffect: Class<*>?,
        val audioEffect: Class<*>?,
    )

    private object MiLinkSpatialCardsFeature : com.takekazex.hypertweak.hook.base.dex.DexFeature {
        override val id = "milink.spatial_audio.cards"
        override val schema = 1
    }

    private fun isMiLinkCard(type: Class<*>, ownerType: Class<*>): Boolean {
        val hasOwnerCtor = type.declaredConstructors.any {
            it.parameterTypes.contentEquals(arrayOf(ownerType))
        }
        val hasOwnerField = type.declaredFields.any {
            !Modifier.isStatic(it.modifiers) && ownerType.isAssignableFrom(it.type)
        }
        val hasViewField = type.declaredFields.any {
            !Modifier.isStatic(it.modifiers) && !ownerType.isAssignableFrom(it.type) &&
                View::class.java.isAssignableFrom(it.type)
        }
        val hasBoolSetter = singlePublicVoidMethod(type, Boolean::class.javaPrimitiveType!!) != null
        val hasIntUpdater = singlePublicVoidMethod(type, Int::class.javaPrimitiveType!!) != null
        return hasOwnerCtor && hasOwnerField && hasViewField && hasBoolSetter && hasIntUpdater
    }

    private fun singlePublicVoidMethod(type: Class<*>, paramType: Class<*>): java.lang.reflect.Method? =
        type.declaredMethods.singleOrNull {
            Modifier.isPublic(it.modifiers) && !Modifier.isStatic(it.modifiers) && !it.isSynthetic &&
                it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(paramType))
        }

    private fun resolveMiLinkSpatialCards(ownerType: Class<*>): MiLinkSpatialCards? {
        val info = hookParam.appInfo ?: return null
        val apk = info.sourceDir ?: return null
        return DexRuntime.resolve(
            feature = MiLinkSpatialCardsFeature,
            apkPath = apk,
            cacheDir = DexRuntime.cacheDirectory(info),
            appInfo = info,
            cacheEmpty = true,
            compute = { session ->
                val scanned = requireNotNull(session.dexKit { bridge ->
                    fun find(marker: String): String? = bridge.findClass {
                        matcher { usingStrings(marker) }
                    }.singleOrNull()?.name?.takeIf { name ->
                        findClass(name)?.let { isMiLinkCard(it, ownerType) } == true
                    }
                    buildMap<String, String> {
                        find("updateMiAudioEffectStatus: ")?.let { put("miAudioEffect", it) }
                        find("updateAudioEffect: ")?.let { put("audioEffect", it) }
                    }
                }) { "DexKit session unavailable" }
                scanned
            },
            decode = { values, _ ->
                fun load(key: String): Class<*>? = values[key]?.let { name ->
                    requireNotNull(findClass(name)?.takeIf { isMiLinkCard(it, ownerType) }) { "stale $key=$name" }
                }
                MiLinkSpatialCards(
                    ownerType = ownerType,
                    miAudioEffect = load("miAudioEffect"),
                    audioEffect = load("audioEffect"),
                )
            },
        )
    }

    private fun hookMiLinkSpatialCards() {
        val ownerType = findClass("com.miui.circulateplus.world.headset.HeadSetsDetail") ?: return
        prepareCachedDexTargets(
            name = "milink.spatial_audio.cards",
            resolve = { resolveMiLinkSpatialCards(ownerType) },
        ) { cards ->
            if (cards.miAudioEffect == null && cards.audioEffect == null) {
                DebugLog.hookSkipped(TAG, "milink spatial-audio cards", "neither card matched contract on this host build")
                return@prepareCachedDexTargets
            }
            cards.miAudioEffect?.let { installMiLinkCard(it, cards.ownerType, "setMiAudioEffectVisible") }
            cards.audioEffect?.let { installMiLinkCard(it, cards.ownerType, "setAudioEffectVisible") }
        }
    }

    private fun installMiLinkCard(type: Class<*>, ownerType: Class<*>, ownerSetter: String) {
        type.declaredConstructors.filter { it.parameterTypes.contentEquals(arrayOf(ownerType)) }
            .forEach { ctor ->
                ctor.hook { after { param -> hideMiLinkCard(param.thisObject, ownerType, ownerSetter) } }
            }
        listOfNotNull(
            singlePublicVoidMethod(type, Boolean::class.javaPrimitiveType!!),
            singlePublicVoidMethod(type, Int::class.javaPrimitiveType!!),
        ).forEach { method ->
            method.hook { after { param -> hideMiLinkCard(param.thisObject, ownerType, ownerSetter) } }
        }
    }

    private fun hideMiLinkCard(target: Any, ownerType: Class<*>, ownerSetter: String) {
        if (!disableSpatialEnabled() || !isAirPodsCall(target, emptyArray())) return
        var owner: Any? = null
        target.javaClass.declaredFields.forEach { field ->
            if (Modifier.isStatic(field.modifiers)) return@forEach
            val value = runCatching {
                HostAccess.requireDeclaredField(target.javaClass, field.name, accessible = true).get(target)
            }.getOrNull() ?: return@forEach
            if (ownerType.isInstance(value)) {
                owner = value
            } else if (value is View) {
                value.visibility = View.GONE
            }
        }
        val detail = owner ?: return
        HookFailurePolicy.open("SpatialAudioBlocker", "update owner visibility", Unit) {
            detail.javaClass.methods.firstOrNull {
                it.name == ownerSetter && it.parameterTypes.contentEquals(arrayOf(Boolean::class.javaPrimitiveType))
            }?.invoke(detail, false)
            (detail as? View)?.requestLayout()
        }
    }

    private fun disabledValue(returnType: Class<*>): Any? = when (returnType) {
        Boolean::class.javaPrimitiveType, Boolean::class.java -> false
        Int::class.javaPrimitiveType, Int::class.java -> 0
        Long::class.javaPrimitiveType, Long::class.java -> 0L
        String::class.java -> "0"
        else -> null
    }

    private fun setAncAdaptiveText(target: Any) {
        val off = (field(target, "h") ?: field(target, "f21223h")) as? View ?: return
        val id = ancTitleId(off, target.javaClass.classLoader)
        val title = (if (id != 0) off.findViewById(id) as? TextView else null)
            ?: findTextView(off)
        off.post {
            val current = title?.text?.toString()
            AirPodsScope.ancTitle(current, true, AirPodsScope.AIRPODS_TYPE)
                ?.takeIf { it != current }
                ?.let { title?.text = it }
        }
    }

    private fun findTextView(view: View): TextView? {
        if (view is TextView) return view
        val group = view as? android.view.ViewGroup ?: return null
        for (index in 0 until group.childCount) findTextView(group.getChildAt(index))?.let { return it }
        return null
    }

    private fun ancTitleId(view: View, loader: ClassLoader?): Int = runCatching {
        ResourceLookup.identifier(view.resources, "anc_title", "id", "com.miui.circulate.world").takeIf { it != 0 }
            ?: Class.forName("com.miui.circulate.world.R\$id", false, loader ?: view.context.classLoader)
            .cachedDeclaredField("anc_title", accessible = false).getInt(null)
    }.getOrDefault(0)

    private fun field(target: Any, name: String): Any? = runCatching {
        HostAccess.requireDeclaredField(target.javaClass, name, accessible = true).get(target)
    }.getOrNull()

    private fun findRuntimeClass(runtimeName: String, jadxName: String, vararg strings: String): Class<*>? {
        val prefix = "com.miui.circulateplus.world.headset."
        return findClass(prefix + runtimeName) ?: resolveClass(prefix + jadxName, *strings)
    }

    private fun findFirstClass(vararg names: String): Class<*>? = names.firstNotNullOfOrNull(::findClass)

    private fun resolveClass(name: String, vararg strings: String): Class<*>? {
        findClass(name)?.let {
            DebugLog.d(TAG, "resolved $name directly in ${classLoader.javaClass.name}")
            return it
        }
        val info = hookParam.appInfo ?: return null
        val base = info.deviceProtectedDataDir ?: info.dataDir ?: return null
        val apk = info.sourceDir ?: return null
        val query: (DexKitBridge) -> String? = { bridge ->
            bridge.findClass { matcher { usingStrings(*strings) } }.singleOrNull()?.name
        }
        val resolved = DexRuntime.resolveClasses(java.io.File(base, "cache"), apk, classLoader,
            mapOf(name to query), logMissingQueries = false)[name]
        if (resolved == null) DebugLog.w(TAG, "unable to resolve $name using ${strings.toList()}")
        else DebugLog.d(TAG, "resolved $name as ${resolved.name} using DexKit")
        return resolved
    }

    private fun findClass(name: String): Class<*>? = runCatching { Class.forName(name, false, classLoader) }.getOrNull()
}
