package com.takekazex.hypertweak.hook.rules.system

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import com.takekazex.hypertweak.hook.base.dex.DexRuntime

import android.os.Bundle
import com.takekazex.hypertweak.util.logging.DebugLog
import android.view.View
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.CompletableFuture
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.rules.shared.AirPodsScope
import org.luckypray.dexkit.DexKitBridge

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
        hookMiLinkAdaptiveAncCard()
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
            key == "air_anc" -> if (HeadsetAncProviderAllowlistHooker.shouldPreserveOff(args)) {
                original
            } else {
                AirPodsScope.ancValue(
                    original,
                    adaptiveEnabled(),
                    AirPodsScope.AIRPODS_TYPE
                )
            }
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
            key == "air_anc" -> if (HeadsetAncProviderAllowlistHooker.shouldPreserveOff(scopeRoots)) {
                result
            } else {
                AirPodsScope.ancValue(
                    result,
                    adaptiveEnabled(),
                    AirPodsScope.AIRPODS_TYPE
                )
            }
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
            key == "air_anc" -> if (HeadsetAncProviderAllowlistHooker.shouldPreserveOff(bundle, scopeRoots)) {
                original
            } else {
                AirPodsScope.ancValue(
                    original,
                    adaptiveEnabled(),
                    AirPodsScope.AIRPODS_TYPE
                )
            }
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

    private data class MiLinkAdaptiveAncTargets(
        val ownerType: Class<*>,
        val cardType: Class<*>?,
        val predicate: Method?,
    )

    private object MiLinkAdaptiveAncFeature : com.takekazex.hypertweak.hook.base.dex.DexFeature {
        override val id = "milink.adaptive_anc.card"
        override val schema = 1
    }

    private fun resolveStaticStringBooleanMethod(className: String, methodName: String): Method? =
        findClass(className)?.declaredMethods?.singleOrNull {
            it.name == methodName &&
                Modifier.isStatic(it.modifiers) &&
                it.returnType == Boolean::class.javaPrimitiveType &&
                it.parameterTypes.contentEquals(arrayOf(String::class.java))
        }

    private fun resolveMiLinkAdaptiveAncTargets(ownerType: Class<*>): MiLinkAdaptiveAncTargets? {
        val info = hookParam.appInfo ?: return null
        val apk = info.sourceDir ?: return null
        return DexRuntime.resolve(
            feature = MiLinkAdaptiveAncFeature,
            apkPath = apk,
            cacheDir = DexRuntime.cacheDirectory(info),
            appInfo = info,
            cacheEmpty = true,
            compute = { session ->
                requireNotNull(session.dexKit { bridge ->
                    val card = bridge.findClass {
                        matcher { usingStrings("updateMode: ") }
                    }.singleOrNull { data ->
                        findClass(data.name)?.declaredConstructors?.any {
                            it.parameterTypes.contentEquals(arrayOf(ownerType))
                        } == true
                    } ?: return@dexKit emptyMap()
                    val ctor = card.methods.singleOrNull {
                        it.isConstructor && it.paramCount == 1 && it.paramTypeNames == listOf(ownerType.name)
                    } ?: return@dexKit emptyMap()
                    val predicate = ctor.invokes.filter {
                        it.paramCount == 1 &&
                            it.paramTypeNames == listOf("java.lang.String") &&
                            it.returnTypeName == "boolean"
                    }.mapNotNull { call ->
                        resolveStaticStringBooleanMethod(call.className, call.methodName)
                    }.distinctBy { "${it.declaringClass.name}#${it.name}" }.singleOrNull()
                        ?: return@dexKit emptyMap()
                    mapOf(
                        "card" to card.name,
                        "predicateClass" to predicate.declaringClass.name,
                        "predicateMethod" to predicate.name,
                    )
                }) { "DexKit session unavailable" }
            },
            decode = { values, _ ->
                val cardName = values["card"]
                val predClass = values["predicateClass"]
                val predMethod = values["predicateMethod"]
                if (cardName == null || predClass == null || predMethod == null) {
                    return@resolve MiLinkAdaptiveAncTargets(ownerType, null, null)
                }
                val cardType = requireNotNull(findClass(cardName)?.takeIf { type ->
                    type.declaredConstructors.any { it.parameterTypes.contentEquals(arrayOf(ownerType)) }
                }) { "stale card=$cardName" }
                val predicate = requireNotNull(resolveStaticStringBooleanMethod(predClass, predMethod)) {
                    "stale predicate=$predClass#$predMethod"
                }
                MiLinkAdaptiveAncTargets(ownerType, cardType, predicate)
            },
        )
    }

    /**
     * MiLink's ANC card natively replaces the 3rd button (mode 2 = Off) with Adaptive (mode 3,
     * `headset_adaptive_selector`, `circulate_headset_control_anc_adaptive`) when the static
     * vidPid predicate inside `<init>(HeadSetsDetail)` returns true. Scoping that predicate
     * to the AirPods card constructor lets MiLink render and dispatch native mode 3 <-> "04".
     */
    private fun hookMiLinkAdaptiveAncCard() {
        val ownerType = findClass("com.miui.circulateplus.world.headset.HeadSetsDetail") ?: return
        prepareCachedDexTargets(
            name = "milink.adaptive_anc.card",
            resolve = { resolveMiLinkAdaptiveAncTargets(ownerType) },
        ) { targets ->
            val cardType = targets.cardType
            val predicate = targets.predicate
            if (cardType == null || predicate == null) {
                DebugLog.hookSkipped(TAG, "milink adaptive ANC card", "contract did not match on this host build")
                return@prepareCachedDexTargets
            }
            val inAirPodsCardCtor = ThreadLocal<Boolean>()
            generationCleanup { inAirPodsCardCtor.remove() }
            cardType.declaredConstructors
                .filter { it.parameterTypes.contentEquals(arrayOf(targets.ownerType)) }
                .forEach { ctor ->
                    ctor.hook {
                        before { param ->
                            if (forceAdaptiveEnabled() && isAirPodsHeadSetsDetail(param.args.getOrNull(0))) {
                                inAirPodsCardCtor.set(true)
                            }
                        }
                        after {
                            inAirPodsCardCtor.remove()
                        }
                    }
                }
            predicate.hook {
                before { param ->
                    if (inAirPodsCardCtor.get() == true && forceAdaptiveEnabled()) {
                        param.result = true
                    }
                }
            }
            DebugLog.i(
                TAG,
                "milink adaptive ANC card enabled card=${cardType.name} predicate=${predicate.declaringClass.name}#${predicate.name}",
            )
        }
    }

    private fun isAirPodsHeadSetsDetail(detail: Any?): Boolean {
        if (detail == null) return false
        return runCatching {
            val info = HostAccess.requirePublicMethod(detail.javaClass, "getHeadsetDeviceInfo", accessible = false)
                .invoke(detail)
            AirPodsScope.isAirPodsInfo(info)
        }.getOrDefault(false)
    }

    private fun disabledValue(returnType: Class<*>): Any? = when (returnType) {
        Boolean::class.javaPrimitiveType, Boolean::class.java -> false
        Int::class.javaPrimitiveType, Int::class.java -> 0
        Long::class.javaPrimitiveType, Long::class.java -> 0L
        String::class.java -> "0"
        else -> null
    }

    private fun findFirstClass(vararg names: String): Class<*>? = names.firstNotNullOfOrNull(::findClass)

    private fun findClass(name: String): Class<*>? = runCatching { Class.forName(name, false, classLoader) }.getOrNull()
}
