package com.takekazex.hypertweak.hook.rules.googleapp

import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import com.takekazex.hypertweak.hook.base.dex.DexContractMembers
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.BooleanFieldOverrides
import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import com.takekazex.hypertweak.hook.base.dex.DexRuntime
import com.takekazex.hypertweak.hook.base.dex.MethodDescriptorCodec
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.logging.DebugLog
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.FieldData
import org.luckypray.dexkit.result.MethodData
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shows "Ask about this screen" (针对屏幕内容提问) inside the Circle to Search (即圈即搜)
 * **Lensient searchbox** — the OMNI overlay's AI search box (`:googleapp` process). This is a
 * different surface from the live-translate bottom-bar button ([GoogleAppLiveTranslateHooker]).
 *
 * Resolution starts at the semantic screen-thumbnail retention contract (`vidcip` + prototype).
 * It follows that host's coordinator fields, a cached-boolean/OMNI eligibility decision, and the
 * native model's field readers/writers. A candidate hint flag must be constructor-owned, read by
 * the coordinator consumer, and connected to a native TextView hint renderer and model accessor.
 * Helper extraction does not change this graph: traversal stays within each reader/model's owners
 * and terminates at native rendering. Diagnostic log strings, versions, obfuscated names and a
 * fixed helper depth never select a target. Missing or ambiguous graphs fail closed.
 *
 * Each installed decision only ever flips **a successful `false`** to `true`, and the eligibility
 * flip additionally requires Google's own entrypoint check to report OMNI.
 *
 * This is the only chain: there is no fallback to version/flag/index heuristics, so a build this
 * cannot prove itself on installs nothing. That is deliberate — the removed fallback depended on
 * Phenotype flag literals and a fixed constructor parameter index, which is exactly the brittleness
 * this chain exists to eliminate.
 *
 * The feature is fail-closed: ambiguous, missing or unreadable AIM matches install no eligibility
 * or hint bridge; the independent thumbnail retention hook follows upstream's safe fallback.
 * Native model/coordinator field assignments are proven with the shared operand index. Original
 * values are captured before reversible OMNI overrides, and field readers are deoptimized. The
 * shared committed-settings dispatcher refreshes living native peers; disable and retirement
 * restore native values. Google owns rendering on its next bind/overlay invocation.
 *
 * The hook deliberately does **not** forge a thumbnail, spoof Build identity, bypass consent, or
 * manufacture a capture/token path, and it never writes Google's hint text — it only unblocks the
 * native path and lets Google's own model and callback choose the text.
 */
object GoogleAppAskAboutScreenHooker : StaticHooker() {
    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingAskAboutScreen by hookSetting(false) { Preferences.getBoolean(PlatformSettingsKeys.KEY_ASK_ABOUT_SCREEN, false) }
    /** Read by [GoogleAppRuntime] to decide whether the coordinator installs at all. */
    internal val wanted: Boolean get() = settingAskAboutScreen


    const val PACKAGE = "com.google.android.googlequicksearchbox"

    private const val TAG = "AskAboutScreen"

    // ── Markers (obfuscation-independent) ───────────────────────────────────────

    /** Screen-thumbnail retention gate; anchors the whole chain. */
    private const val THUMBNAIL_MARKER = "vidcip"
    private const val MODEL_UNSPECIFIED_MARKER = "MODEL_MODE_UNSPECIFIED"
    private const val MODEL_REGULAR_MARKER = "MODEL_MODE_GEMINI_REGULAR"
    private const val HOST_PREFS_NAME = "hypertweak_ask_screen"
    private const val KEY_REMEMBERED_MODEL = "remembered_model_number"
    private const val MODEL_UNLOADED = Int.MIN_VALUE
    private const val MODEL_UNSET = 0

    private const val HOOK_THUMBNAIL = "google_lens_screen_thumbnail_retention"
    private const val HOOK_ELIGIBILITY = "google_lens_aim_eligibility_bridge"
    private const val HOOK_HINT = "google_lens_aim_hint_bridge"
    private const val HOOK_IMAGE_GEN_OVERLAY = "google_lens_aim_image_gen_overlay"
    private const val HOOK_IMAGE_GEN_MENU = "google_lens_aim_image_gen_menu"
    private const val HOOK_IMAGE_GEN_PARAMS = "google_lens_aim_image_gen_params"
    private const val HOOK_MODEL_INDICATOR = "google_lens_aim_model_indicator"
    private const val HOOK_MODEL_SELECT = "google_lens_aim_model_select"
    private const val HOOK_MODEL_DEFAULT = "google_lens_aim_model_default"
    private const val HOOK_COORDINATOR = "google_lens_aim_coordinator_state"
    private const val HOOK_CAPABILITY = "google_lens_aim_screen_capability_bridge"
    private val RETIRED_HOOK_IDS = setOf(
        HOOK_CAPABILITY,
        HOOK_COORDINATOR,
        HOOK_IMAGE_GEN_OVERLAY,
        HOOK_IMAGE_GEN_MENU,
        HOOK_IMAGE_GEN_PARAMS,
    )
    private val HOOK_IDS = setOf(
        HOOK_THUMBNAIL,
        HOOK_ELIGIBILITY,
        HOOK_HINT,
        HOOK_MODEL_INDICATOR,
        HOOK_MODEL_SELECT,
        HOOK_MODEL_DEFAULT,
    )

    private val models = BooleanFieldOverrides()
    private val modelIndicators = BooleanFieldOverrides()
    @Volatile private var rememberedModelNumber = MODEL_UNLOADED
    @Volatile private var retired = false
    init {
        generationCleanup {
            retired = true
            models.restore(); modelIndicators.restore()
            models.clear(); modelIndicators.clear()
        }
    }

    private var enabledCache by generationState { false }

    private var targets: Targets? by generationState { null }

    private val eligibilityOverrideLogged = generationResource(AtomicBoolean()) { it.set(false) }
    private val thumbnailOverrideLogged = generationResource(AtomicBoolean()) { it.set(false) }
    private val modelDefaultOverrideLogged = generationResource(AtomicBoolean()) { it.set(false) }

    private fun featureEnabled(): Boolean {
        enabledCache = !retired && settingAskAboutScreen
        return enabledCache
    }

    /** Hooks are installed asynchronously by GoogleAppRuntime's shared DexKit session. */
    override val expectsHooks = false

    override fun onHook() {
        // GoogleAppRuntime owns the one shared DexKit session. Keeping this child hooker inert
        // prevents a second scan when BaseHooker attaches the feature runtimes below it.
    }

    // ─── Installation ───────────────────────────────────────────────────────────

    private data class Prepared(val thumbnail: Method, val deoptimizations: List<Executable>, val full: Targets?)
    internal fun prepareInstall(apk: String, existingHookIds: Set<String>): () -> Unit {
        if (existingHookIds.containsAll(HOOK_IDS)) return {}
        val prepared = resolveDexContract("googleapp.ask_screen", apk, schema = 10,
            compute = compute@ { bridge ->
                val thumbnail = resolveThumbnail(bridge) ?: return@compute null
                val full = resolveTargets(bridge, apk, thumbnail)
                Prepared(thumbnail.method, full?.deoptimizations ?: executablesWithCallers(thumbnail.data), full)
            },
            encode = { prepared ->
                val full = prepared.full
                val hintModel = full?.hintModel
                val indicator = full?.modelIndicator
                val persistence = full?.modelPersistence
                DexContractMembers.encode("thumbnail" to prepared.thumbnail, "deoptimizations" to prepared.deoptimizations,
                    "eligibility" to full?.eligibility, "model" to hintModel?.constructor,
                    "hint" to hintModel?.hint, "coordinator" to hintModel?.coordinator, "entryOwner" to full?.entryOwner,
                    "entry" to full?.entry,
                    "attachment" to hintModel?.attachment, "suppressHint" to hintModel?.suppressHint, "peer" to hintModel?.peer,
                    "viewFragment" to full?.viewFragment,
                    "modelIndicatorCtor" to indicator?.peerConstructor,
                    "modelIndicatorFlag" to indicator?.flag,
                    "modelSelectMethod" to persistence?.selectItemMethod,
                    "modelSelectSection" to persistence?.modelsSectionEnumField,
                    "modelDefaultMethod" to persistence?.defaultModelMethod,
                    "modelForNumber" to persistence?.forNumberMethod,
                    "modelConfigField" to persistence?.configField,
                    "modelCapabilitiesField" to persistence?.capabilitiesField,
                    "modelSupportedField" to persistence?.supportedModelsField)
            },
            decode = { members ->
                val thumbnail = members.method("thumbnail")
                require(!Modifier.isStatic(thumbnail.modifiers) && thumbnail.returnType == Boolean::class.javaPrimitiveType && thumbnail.parameterCount == 1 && !thumbnail.parameterTypes[0].isPrimitive)
                val deoptimizations = members.executables("deoptimizations")
                require(thumbnail in deoptimizations)
                val full = members.optionalMethod("eligibility")?.let { eligibility ->
                    val entryOwner = members.field("entryOwner")
                    val entry = members.method("entry")
                    require(listOf(eligibility, entry).all { !Modifier.isStatic(it.modifiers) && it.returnType == Boolean::class.javaPrimitiveType })
                    require(!Modifier.isStatic(entryOwner.modifiers))
                    require(entryOwner.declaringClass.isAssignableFrom(eligibility.declaringClass))
                    require(entry.declaringClass.isAssignableFrom(entryOwner.type) && entry.parameterCount == 0)
                    val hintModel = members.optionalConstructor("model")?.let { constructor ->
                        val hint = members.field("hint")
                        val coordinator = members.field("coordinator")
                        require(listOf(hint, coordinator).all { !Modifier.isStatic(it.modifiers) })
                        require(coordinator.declaringClass.isAssignableFrom(constructor.declaringClass) &&
                            entryOwner.declaringClass.isAssignableFrom(coordinator.type))
                        val attachment = members.text("attachment").takeIf(String::isNotEmpty)?.let { members.field("attachment") }
                        val suppressHint = members.text("suppressHint").takeIf(String::isNotEmpty)?.let { members.field("suppressHint") }
                        val modelFields = listOfNotNull(hint, attachment, suppressHint)
                        require(modelFields.distinct().size == modelFields.size && modelFields.all {
                            it.declaringClass == constructor.declaringClass && it.type == Boolean::class.javaPrimitiveType &&
                                !Modifier.isStatic(it.modifiers)
                        })
                        val peer = members.field("peer")
                        require(peer.type == constructor.declaringClass)
                        HintModelTarget(constructor, hint, coordinator, attachment, suppressHint, peer)
                    }
                    val viewFragment = members.optionalMethod("viewFragment")
                    val modelIndicator = members.optionalConstructor("modelIndicatorCtor")?.let { indicatorCtor ->
                        val flagField = members.field("modelIndicatorFlag")
                        require(!Modifier.isStatic(flagField.modifiers) && flagField.type == Boolean::class.javaPrimitiveType &&
                            flagField.declaringClass == indicatorCtor.declaringClass)
                        ModelIndicatorTarget(indicatorCtor, flagField)
                    }
                    val modelPersistence = members.optionalMethod("modelSelectMethod")?.let { selectMethod ->
                        val sectionField = members.field("modelSelectSection")
                        val defaultMethod = members.method("modelDefaultMethod")
                        val forNumberMethod = members.method("modelForNumber")
                        val configField = members.field("modelConfigField")
                        val capabilitiesField = members.field("modelCapabilitiesField")
                        val supportedField = members.field("modelSupportedField")
                        require(!Modifier.isStatic(selectMethod.modifiers) && selectMethod.parameterCount == 2 &&
                            selectMethod.parameterTypes[0] == sectionField.type && selectMethod.parameterTypes[1] == String::class.java)
                        require(Modifier.isStatic(sectionField.modifiers))
                        require(!Modifier.isStatic(defaultMethod.modifiers) && defaultMethod.parameterCount == 5 &&
                            defaultMethod.parameterTypes[0] == configField.declaringClass &&
                            (1..4).all { defaultMethod.parameterTypes[it] == Boolean::class.javaPrimitiveType })
                        require(Modifier.isStatic(forNumberMethod.modifiers) && forNumberMethod.parameterCount == 1 &&
                            forNumberMethod.parameterTypes[0] == Int::class.javaPrimitiveType &&
                            forNumberMethod.returnType == defaultMethod.returnType)
                        require(!Modifier.isStatic(configField.modifiers) && !Modifier.isStatic(capabilitiesField.modifiers) &&
                            !Modifier.isStatic(supportedField.modifiers) &&
                            capabilitiesField.declaringClass == configField.type &&
                            supportedField.declaringClass == capabilitiesField.type)
                        val sectionValue = requireNotNull(sectionField.get(null))
                        ModelPersistenceTarget(selectMethod, sectionField, sectionValue, defaultMethod, forNumberMethod,
                            configField, capabilitiesField, supportedField)
                    }
                    Targets(thumbnail, eligibility, entryOwner, entry, deoptimizations,
                        hintModel, viewFragment,
                        modelIndicator, modelPersistence)
                }
                Prepared(thumbnail, deoptimizations, full)
            },
        ) ?: return { DebugLog.w(TAG, "Lensient thumbnail bridge unresolved; failing closed") }
        val resolved = prepared.full
        return if (resolved == null) ({
            prepared.deoptimizations.forEach(::deoptimize)
            installThumbnail(prepared.thumbnail, existingHookIds)
            DebugLog.w(TAG, "Lensient AIM bridge unresolved; retained thumbnail only")
        }) else ({
            retired = false
            targets = resolved
            install(resolved, existingHookIds)
        })
    }

    /** Replacement callbacks used before the new generation starts resolving DexKit. */
    internal fun replacement(id: String): XposedInterface.Hooker? {
        // Retired hooks: old capability source overrides, direct coordinator-field writes (writing
        // the coordinator cache leaked srpToAimEnabled into Lens capabilities and broke model
        // switching), and the image-generation gates (the server answers OMNI image prompts with
        // search, so exposing the tool only produced a dead menu item).
        if (id in RETIRED_HOOK_IDS) return XposedInterface.Hooker { chain -> chain.proceed() }
        if (id == HOOK_THUMBNAIL) {
            return XposedInterface.Hooker { chain -> retainThumbnail(chain) }
        }
        // These callbacks must retain the resolved field/method graph from the old generation.
        // If that graph is unavailable, let the new generation resolve and install a fresh hook
        // instead of replacing the old handle with a no-op callback.
        val previousTargets = targets ?: return null
        return when (id) {
            HOOK_ELIGIBILITY -> XposedInterface.Hooker { chain ->
                allowOmniEligibility(chain, previousTargets)
            }
            HOOK_HINT -> previousTargets.hintModel?.let {
                XposedInterface.Hooker { chain -> enableNativeHint(chain, previousTargets) }
            }
            HOOK_MODEL_INDICATOR -> previousTargets.modelIndicator?.let {
                XposedInterface.Hooker { chain -> enableModelIndicator(chain, previousTargets) }
            }
            HOOK_MODEL_SELECT -> previousTargets.modelPersistence?.let {
                XposedInterface.Hooker { chain -> recordSelectedModel(chain, previousTargets) }
            }
            HOOK_MODEL_DEFAULT -> previousTargets.modelPersistence?.let {
                XposedInterface.Hooker { chain -> applyRememberedModel(chain, previousTargets) }
            }
            else -> null
        }
    }

    private fun install(t: Targets, existingHookIds: Set<String>) {
        t.deoptimizations.forEach(::deoptimize)

        // Eligibility: only ever unblock a confirmed-false answer, and only when Google's own
        // entrypoint check says this is the OMNI overlay. Any reflective failure preserves the
        // native result.
        if (!existingHookIds.contains(HOOK_ELIGIBILITY)) {
            t.eligibility.isAccessible = true
            t.eligibility.hook(HOOK_ELIGIBILITY) {
                intercept { chain -> allowOmniEligibility(chain, t) }
            }
        }

        // Native hint: unblock Google's own boolean on builds with a separate searchbox hint model.
        t.hintModel?.let { hintModel ->
            if (!existingHookIds.contains(HOOK_HINT)) {
                hintModel.constructor.isAccessible = true
                hintModel.constructor.hook(HOOK_HINT) {
                    intercept { chain -> enableNativeHint(chain, t) }
                }
            }
        }

        // Thumbnail retention is additive: the OMNI overlay already owns the capture session, so
        // this only stops Google from discarding the frame we are already allowed to use.
        if (!existingHookIds.contains(HOOK_THUMBNAIL)) {
            t.thumbnail.isAccessible = true
            t.thumbnail.hook(HOOK_THUMBNAIL) {
                intercept { chain -> retainThumbnail(chain) }
            }
        }

        t.modelIndicator?.let { indicator ->
            if (!existingHookIds.contains(HOOK_MODEL_INDICATOR)) {
                indicator.peerConstructor.isAccessible = true
                indicator.peerConstructor.hook(HOOK_MODEL_INDICATOR) {
                    intercept { chain -> enableModelIndicator(chain, t) }
                }
            }
        }

        t.modelPersistence?.let { persistence ->
            if (!existingHookIds.contains(HOOK_MODEL_SELECT)) {
                persistence.selectItemMethod.isAccessible = true
                persistence.selectItemMethod.hook(HOOK_MODEL_SELECT) {
                    intercept { chain -> recordSelectedModel(chain, t) }
                }
            }
            if (!existingHookIds.contains(HOOK_MODEL_DEFAULT)) {
                persistence.defaultModelMethod.isAccessible = true
                persistence.defaultModelMethod.hook(HOOK_MODEL_DEFAULT) {
                    intercept { chain -> applyRememberedModel(chain, t) }
                }
            }
        }

        DebugLog.i(
            TAG,
            "HOOK_OK Lensient bridge, eligibility=${t.eligibility}" +
                ", hint=${t.hintModel?.constructor ?: "direct"}" +
                ", thumbnail=${t.thumbnail}" +
                ", modelOverrides=${t.hintModel?.modelOverrides ?: emptyMap<Any, Any>()}" +
                ", modelIndicator=${t.modelIndicator?.flag ?: "unresolved"}" +
                ", modelPersistence=${t.modelPersistence?.defaultModelMethod ?: "unresolved"}" +
                ", reused=${existingHookIds.intersect(HOOK_IDS)}"
        )
    }

    private fun installThumbnail(
        target: Method,
        existingHookIds: Set<String>
    ) {
        if (existingHookIds.contains(HOOK_THUMBNAIL)) return
        target.isAccessible = true
        target.hook(HOOK_THUMBNAIL) {
            intercept { chain -> retainThumbnail(chain) }
        }
        DebugLog.i(TAG, "HOOK_OK Lensient thumbnail retention=$target")
    }

    private fun allowOmniEligibility(chain: XposedInterface.Chain, target: Targets?): Any? {
        val result = chain.proceed()
        if (target == null || target.eligibility != chain.executable ||
            result != false || !featureEnabled()
        ) {
            return result
        }
        return HookFailurePolicy.open(TAG, "eligibility", result) {
            if (target.isOmni(chain.thisObject)) {
                if (eligibilityOverrideLogged.compareAndSet(false, true)) {
                    DebugLog.i(TAG, "runtime opened OMNI Ask Screen eligibility")
                }
                true
            } else {
                result
            }
        }
    }

    private fun enableNativeHint(chain: XposedInterface.Chain, target: Targets?): Any? {
        // Run native construction unchanged, then overlay only proven boolean assignments.
        val result = chain.proceed()
        val hintModel = target?.hintModel ?: return result
        if (hintModel.constructor != chain.executable) return result
        HookFailurePolicy.open(TAG, "capture AIM model", Unit) {
            models.capture(chain.thisObject, hintModel.modelOverrides)
            applyState(target)
        }
        return result
    }

    private fun enableModelIndicator(chain: XposedInterface.Chain, target: Targets): Any? {
        val result = chain.proceed()
        val indicator = target.modelIndicator ?: return result
        if (indicator.peerConstructor != chain.executable) return result
        HookFailurePolicy.open(TAG, "capture model indicator", Unit) {
            modelIndicators.capture(chain.thisObject, listOf(indicator.flag))
            modelIndicators.apply { featureEnabled() }
        }
        return result
    }

    private fun recordSelectedModel(chain: XposedInterface.Chain, target: Targets): Any? {
        val result = chain.proceed()
        val persistence = target.modelPersistence ?: return result
        if (persistence.selectItemMethod != chain.executable || !featureEnabled()) return result
        if (chain.args.getOrNull(0) !== persistence.modelsSectionEnumValue) return result
        HookFailurePolicy.open(TAG, "record selected model", Unit) {
            val number = (chain.args.getOrNull(1) as? String)?.toIntOrNull() ?: return@open
            if (number <= 0) return@open
            val enumVal = persistence.forNumberMethod.invoke(null, number) as? Enum<*> ?: return@open
            if (enumVal.name == MODEL_UNSPECIFIED_MARKER || enumVal.name == "UNRECOGNIZED") return@open
            saveRememberedModelNumber(number)
            DebugLog.i(TAG, "remembered Ask Screen model=$number (${enumVal.name})")
        }
        return result
    }

    private fun applyRememberedModel(chain: XposedInterface.Chain, target: Targets): Any? {
        val result = chain.proceed()
        val persistence = target.modelPersistence ?: return result
        if (persistence.defaultModelMethod != chain.executable || !featureEnabled()) return result
        val args = chain.args
        if (args.size < 5 || (1..4).any { args[it] != false }) return result
        val saved = loadRememberedModelNumber()
        if (saved <= 0) return result
        return HookFailurePolicy.open(TAG, "apply remembered model", result) {
            val config = args[0] ?: return@open result
            val searchboxConfig = persistence.configField.get(config) ?: return@open result
            val capabilities = persistence.capabilitiesField.get(searchboxConfig) ?: return@open result
            val supported = persistence.supportedModelsField.get(capabilities) as? List<*> ?: return@open result
            if (saved !in supported) return@open result
            val chosen = persistence.forNumberMethod.invoke(null, saved) ?: return@open result
            if (chosen === result) return@open result
            if (modelDefaultOverrideLogged.compareAndSet(false, true)) {
                DebugLog.i(TAG, "runtime applied remembered Ask Screen model=$saved")
            }
            chosen
        }
    }

    private fun hostPreferences(): android.content.SharedPreferences? = runCatching {
        val activityThread = Class.forName("android.app.ActivityThread")
        val app = HostAccess.requirePublicMethod(activityThread, "currentApplication", accessible = false)
            .invoke(null) as? android.app.Application ?: return null
        app.getSharedPreferences(HOST_PREFS_NAME, android.content.Context.MODE_PRIVATE)
    }.getOrNull()

    private fun loadRememberedModelNumber(): Int {
        val cached = rememberedModelNumber
        if (cached != MODEL_UNLOADED) return cached
        val loaded = hostPreferences()?.getInt(KEY_REMEMBERED_MODEL, MODEL_UNSET) ?: MODEL_UNSET
        rememberedModelNumber = loaded
        return loaded
    }

    private fun saveRememberedModelNumber(number: Int) {
        rememberedModelNumber = number
        hostPreferences()?.edit()?.putInt(KEY_REMEMBERED_MODEL, number)?.apply()
    }

    private fun applyState(target: Targets) {
        target.hintModel?.let { hintModel ->
            models.apply { model -> featureEnabled() && target.isOmni(hintModel.coordinator.get(model)) }
        }
        modelIndicators.apply { featureEnabled() }
    }

    internal fun hasResolvedTargets(): Boolean = targets != null

    fun refreshSettings(): Boolean = HostAccess.onMain {
        val target = targets ?: return@onMain false
        HookFailurePolicy.open(TAG, "refresh AIM models", false) {
            // Native view→fragment tags survive module replacement and require no unobfuscated
            // FragmentManager accessor. Recover attached peers even without saved feature state.
            val viewFragment = target.viewFragment
            val hintModel = target.hintModel
            if (viewFragment != null && hintModel != null) {
                val activityThread = Class.forName("android.app.ActivityThread")
                val thread = HostAccess.requirePublicMethod(activityThread, "currentActivityThread", accessible = false).invoke(null)
                val records = thread?.let { HostAccess.read(it, "mActivities") } as? Map<*, *>
                records?.values?.filterNotNull()?.forEach { record ->
                    val activity = HostAccess.read(record, "activity") as? android.app.Activity ?: return@forEach
                    if (activity.isDestroyed) return@forEach
                    val root = activity.window?.peekDecorView() ?: return@forEach
                    val views = java.util.ArrayDeque<android.view.View>().apply { add(root) }
                    while (views.isNotEmpty()) {
                        val view = views.removeFirst()
                        val fragment = viewFragment.invoke(null, view)
                        if (fragment != null && hintModel.peer.declaringClass.isInstance(fragment)) {
                            hintModel.peer.get(fragment)?.let { model ->
                                models.capture(model, hintModel.modelOverrides)
                            }
                        }
                        if (view is android.view.ViewGroup) {
                            for (child in 0 until view.childCount) views.add(view.getChildAt(child))
                        }
                    }
                }
            }
            applyState(target)
            // Existing pixels are owned by Google's view/flow lifecycle: the next native bind or
            // reopening the overlay renders the new model; never replay its search-submission API.
            true
        }
    }

    override fun recoverHotReloadHosts() { refreshSettings() }
    override fun onPrepareHotReload() = HostAccess.onMain {
        retired = true
        models.restore()
        modelIndicators.restore()
    }

    private fun retainThumbnail(chain: XposedInterface.Chain): Any? {
        val result = chain.proceed()
        if (featureEnabled() && result == false) {
            if (thumbnailOverrideLogged.compareAndSet(false, true)) {
                DebugLog.i(TAG, "runtime retained Lensient screen thumbnail")
            }
            return true
        }
        return result
    }

    /**
     * Undo AOT inlining for a resolved target and every caller. Resolution is marker-driven, so a
     * renamed caller must not silently keep an inlined copy of the decision we just hooked.
     */
    private fun executablesWithCallers(data: MethodData): List<Executable> =
        (listOf(data) + data.callers.filter { it.isMethod || it.isConstructor }).mapNotNull { target ->
            runCatching<Executable> {
                if (target.isConstructor) target.getConstructorInstance(classLoader)
                else target.getMethodInstance(classLoader)
            }.getOrNull()
        }.distinct()

    // ─── Resolution (upstream 382c75e) ──────────────────────────────────────────

    /** Resolves the independently usable thumbnail retention target. */
    private fun resolveThumbnail(bridge: DexKitBridge): ThumbnailTarget? {
        val thumbnails = bridge.findMethod {
            matcher {
                paramCount(1)
                returnType("boolean")
                usingEqStrings(THUMBNAIL_MARKER)
            }
        }
        if (thumbnails.size != 1) {
            DebugLog.w(TAG, "thumbnail marker '$THUMBNAIL_MARKER' matches=${thumbnails.size}")
            return null
        }
        val thumbnailData = thumbnails.single()
        val thumbnail = runCatching { thumbnailData.getMethodInstance(classLoader) }.getOrNull()
            ?: return null
        if (Modifier.isStatic(thumbnail.modifiers) ||
            thumbnail.parameterTypes.size != 1 ||
            thumbnail.parameterTypes[0].isPrimitive
        ) {
            DebugLog.w(TAG, "thumbnail marker resolved to an unusable receiver: $thumbnail")
            return null
        }
        return ThumbnailTarget(thumbnail, thumbnailData)
    }

    /** Recover the unique native ownership graph from the thumbnail host; diagnostics are not anchors. */
    private fun resolveTargets(
        bridge: DexKitBridge,
        apk: String,
        thumbnailTarget: ThumbnailTarget
    ): Targets? {
        val thumbnail = thumbnailTarget.method
        val thumbnailData = thumbnailTarget.data

        val index = DexRuntime.operands(apk, hookParam.appInfo)
        fun method(descriptor: String) = index.definition(descriptor)
        val graphs = AskScreenGraphContract.resolve(index, thumbnailData.descriptor,
            callers = { reference ->
                bridge.getMethodData(MethodDescriptorCodec.descriptor(reference))?.callers.orEmpty()
                    .mapNotNull { method(it.descriptor) }
            },
            uses = { reference ->
                val data = bridge.getFieldData(MethodDescriptorCodec.descriptor(reference))
                AskScreenGraphContract.FieldUses(
                    data?.readers.orEmpty().mapNotNull { method(it.descriptor) },
                    data?.writers.orEmpty().mapNotNull { method(it.descriptor) },
                )
            },
            isOmniEntry = { reference ->
                bridge.getMethodData(MethodDescriptorCodec.descriptor(reference))?.let(::isOmniEntryTest) == true
            },
        )
        // Ambiguity is rejected before materializing any alternative. No diagnostic-string or
        // version-dependent chain is allowed to rescue a missing/changed ownership graph.
        if (graphs.size != 1) {
            DebugLog.w(TAG, "Ask Screen ownership graph matches=${graphs.size}")
            return null
        }
        val graph = graphs.single()
        val gate = bridge.getMethodData(graph.eligibility) ?: return null
        val entryOwner = bridge.getFieldData(graph.entryOwner) ?: return null
        val entry = bridge.getMethodData(graph.entry) ?: return null
        val legacyHint = if (graph.hasHintModel) {
            val constructor = bridge.getMethodData(graph.constructor!!) ?: return null
            val hint = bridge.getFieldData(graph.hint!!) ?: return null
            val modelOwner = bridge.getFieldData(graph.modelCoordinator!!) ?: return null
            val modelFields = AskScreenGraphContract.modelFields(index, graph, hint.readers.mapNotNull { method(it.descriptor) })
            if (modelFields == null) {
                DebugLog.w(TAG, "Ask Screen model field roles unresolved")
                return null
            }
            LegacyHintResolution(constructor, hint, modelOwner, modelFields)
        } else {
            null
        }
        val extras = resolveOptionalEnhancements(bridge, index)
        val target = buildTargets(bridge, index, legacyHint, extras, thumbnail, thumbnailData, gate, entryOwner, entry)
        DebugLog.i(TAG, "Ask Screen ownership graph unique, materialized=${target != null}")
        return target
    }

    private class OptionalEnhancements(
        val modelIndicator: AskScreenGraphContract.ModelIndicator?,
        val modelPersistence: AskScreenGraphContract.ModelPersistence?,
    )

    private fun resolveOptionalEnhancements(
        bridge: DexKitBridge,
        index: DexOperandIndex,
    ): OptionalEnhancements {
        fun findClinitEnum(marker: String) = AskScreenGraphContract.enumConstantField(
            index,
            bridge.findMethod {
                matcher {
                    name("<clinit>")
                    usingEqStrings(marker)
                }
            }.mapNotNull { index.definition(it.descriptor) },
            marker,
        )

        val modelUnspecified = findClinitEnum(MODEL_UNSPECIFIED_MARKER)
        val modelRegular = findClinitEnum(MODEL_REGULAR_MARKER)
        val regularReaders = modelRegular?.let { field ->
            bridge.getFieldData(MethodDescriptorCodec.descriptor(field))
                ?.readers.orEmpty()
                .mapNotNull { index.definition(it.descriptor) }
        }.orEmpty()

        val modelIndicator = if (modelUnspecified != null && modelRegular != null) {
            AskScreenGraphContract.resolveModelIndicator(index, modelUnspecified, modelRegular, regularReaders)
        } else {
            null
        }

        val modelPersistence = modelRegular?.let { regular ->
            AskScreenGraphContract.resolveModelPersistence(index, regular, regularReaders) { reference ->
                bridge.getMethodData(MethodDescriptorCodec.descriptor(reference))?.callers.orEmpty()
                    .mapNotNull { index.definition(it.descriptor) }
            }
        }

        return OptionalEnhancements(modelIndicator, modelPersistence)
    }

    /**
     * Google's own entrypoint test: a 0-arg `boolean` method reading exactly one enum-constant
     * field and invoking exactly one method that returns that same enum type, where the constant
     * is named `OMNI`. This is the only place the chain accepts a name, and it is a host-side
     * product enum rather than an obfuscated symbol.
     */
    private fun isOmniEntryTest(entry: MethodData): Boolean {
        if (!entry.isMethod || entry.paramCount != 0 || entry.returnTypeName != "boolean") {
            return false
        }
        if (entry.usingFields.size != 1 || entry.invokes.size != 1) return false
        val field = runCatching {
            entry.usingFields[0].field.getFieldInstance(classLoader)
        }.getOrNull() ?: return false
        if (!field.isEnumConstant) return false
        val invokedReturn = runCatching {
            entry.invokes[0].getReturnTypeInstance(classLoader)
        }.getOrNull() ?: return false
        if (invokedReturn != field.type) return false
        field.isAccessible = true
        val value = runCatching { field.get(null) }.getOrNull() ?: return false
        return value is Enum<*> && value.name == "OMNI"
    }

    private class LegacyHintResolution(
        val constructor: MethodData,
        val hint: FieldData,
        val modelOwner: FieldData,
        val modelFields: AskScreenGraphContract.ModelFields,
    )

    /** Materializes the resolved bridge, rejecting any static member (see upstream's guards). */
    private fun buildTargets(
        bridge: DexKitBridge,
        index: DexOperandIndex,
        legacyHint: LegacyHintResolution?,
        extras: OptionalEnhancements,
        thumbnail: Method,
        thumbnailData: MethodData,
        gate: MethodData,
        entryOwner: FieldData,
        entry: MethodData,
    ): Targets? {
        val eligibility = runCatching { gate.getMethodInstance(classLoader) }.getOrNull()
            ?: return null
        val entryOwnerField = runCatching { entryOwner.getFieldInstance(classLoader) }
            .getOrNull() ?: return null
        val entryMethod = runCatching { entry.getMethodInstance(classLoader) }.getOrNull()
            ?: return null
        if (Modifier.isStatic(eligibility.modifiers) || Modifier.isStatic(entryOwnerField.modifiers)) {
            return null
        }
        entryOwnerField.isAccessible = true
        entryMethod.isAccessible = true

        val extraDeopt = ArrayList<MethodData>()
        val extraDeoptFields = ArrayList<Field>()
        val hintModel = legacyHint?.let { legacy ->
            val modelConstructor = runCatching { legacy.constructor.getConstructorInstance(classLoader) }
                .getOrNull() ?: return null
            val hintField = runCatching { legacy.hint.getFieldInstance(classLoader) }.getOrNull() ?: return null
            val modelCoordinator = runCatching { legacy.modelOwner.getFieldInstance(classLoader) }
                .getOrNull() ?: return null
            if (Modifier.isStatic(hintField.modifiers) || Modifier.isStatic(modelCoordinator.modifiers)) {
                return null
            }
            hintField.isAccessible = true
            modelCoordinator.isAccessible = true
            val attachment = legacy.modelFields.attachment?.let { MethodDescriptorCodec.field(it, classLoader) ?: return null }
            val suppressHint = legacy.modelFields.suppressHint?.let { MethodDescriptorCodec.field(it, classLoader) ?: return null }
            val peers = modelConstructor.parameterTypes.filterNot { it.isPrimitive }.flatMap { type ->
                type.declaredFields.filter { !Modifier.isStatic(it.modifiers) && it.type == modelConstructor.declaringClass }
            }.distinct()
            val peer = peers.singleOrNull()?.apply { isAccessible = true } ?: return null
            extraDeopt += legacy.constructor
            extraDeoptFields += listOfNotNull(hintField, attachment, suppressHint)
            HintModelTarget(modelConstructor, hintField, modelCoordinator, attachment, suppressHint, peer)
        }

        val modelIndicator = extras.modelIndicator?.let { spec ->
            val ctorData = bridge.getMethodData(spec.peerConstructor) ?: return@let null
            val createViewData = bridge.getMethodData(spec.createView) ?: return@let null
            val indicatorCtor = runCatching { ctorData.getConstructorInstance(classLoader) }.getOrNull() ?: return@let null
            val flagField = MethodDescriptorCodec.field(spec.flag, classLoader) ?: return@let null
            if (Modifier.isStatic(flagField.modifiers)) return@let null
            flagField.isAccessible = true
            extraDeopt += ctorData
            extraDeopt += createViewData
            extraDeoptFields += flagField
            ModelIndicatorTarget(indicatorCtor, flagField)
        }
        val modelPersistence = extras.modelPersistence?.let { spec ->
            val selectData = bridge.getMethodData(spec.selectItemMethod) ?: return@let null
            val defaultData = bridge.getMethodData(spec.defaultModelMethod) ?: return@let null
            val selectMethod = runCatching { selectData.getMethodInstance(classLoader) }.getOrNull() ?: return@let null
            val defaultMethod = runCatching { defaultData.getMethodInstance(classLoader) }.getOrNull() ?: return@let null
            val sectionField = MethodDescriptorCodec.field(spec.modelsSectionEnum, classLoader) ?: return@let null
            val forNumberMethod = MethodDescriptorCodec.method(spec.forNumberMethod, classLoader) ?: return@let null
            val configField = MethodDescriptorCodec.field(spec.configField, classLoader) ?: return@let null
            val capabilitiesField = MethodDescriptorCodec.field(spec.capabilitiesField, classLoader) ?: return@let null
            val supportedField = MethodDescriptorCodec.field(spec.supportedModelsField, classLoader) ?: return@let null
            if (Modifier.isStatic(selectMethod.modifiers) || Modifier.isStatic(defaultMethod.modifiers) ||
                !Modifier.isStatic(sectionField.modifiers) || !Modifier.isStatic(forNumberMethod.modifiers) ||
                Modifier.isStatic(configField.modifiers) || Modifier.isStatic(capabilitiesField.modifiers) ||
                Modifier.isStatic(supportedField.modifiers)
            ) {
                return@let null
            }
            sectionField.isAccessible = true
            forNumberMethod.isAccessible = true
            configField.isAccessible = true
            capabilitiesField.isAccessible = true
            supportedField.isAccessible = true
            val sectionValue = runCatching { sectionField.get(null) }.getOrNull() ?: return@let null
            extraDeopt += selectData
            extraDeopt += defaultData
            ModelPersistenceTarget(
                selectMethod, sectionField, sectionValue, defaultMethod, forNumberMethod,
                configField, capabilitiesField, supportedField,
            )
        }

        val fragmentHostClass = hintModel?.peer?.declaringClass
        val viewFragment = fragmentHostClass?.let { hostClass ->
            val childManager = HostAccess.requirePublicMethod(hostClass, "getChildFragmentManager", accessible = false)
            val viewFragmentDescriptor = AskScreenGraphContract.fragmentLookup(
                index,
                MethodDescriptorCodec.typeDescriptor(childManager.returnType),
                MethodDescriptorCodec.typeDescriptor(childManager.declaringClass),
            ) ?: return null
            MethodDescriptorCodec.method(viewFragmentDescriptor, classLoader) ?: return null
        }

        return Targets(
            thumbnail, eligibility, entryOwnerField, entryMethod,
            (listOf(thumbnailData, gate) + extraDeopt)
                .flatMap(::executablesWithCallers)
                .plus(extraDeoptFields.flatMap { field ->
                    bridge.getFieldData(field)?.readers.orEmpty().flatMap(::executablesWithCallers)
                }).distinct(),
            hintModel, viewFragment,
            modelIndicator, modelPersistence,
        )
    }

    private class ThumbnailTarget(
        val method: Method,
        val data: MethodData
    )

    private class HintModelTarget(
        val constructor: Constructor<*>,
        val hint: Field,
        val coordinator: Field,
        val attachment: Field?,
        val suppressHint: Field?,
        val peer: Field,
    ) {
        val modelOverrides = buildMap {
            put(hint, true)
            attachment?.let { put(it, true) }
            suppressHint?.let { put(it, false) }
        }
    }

    private class ModelIndicatorTarget(
        val peerConstructor: Constructor<*>,
        val flag: Field,
    )

    private class ModelPersistenceTarget(
        val selectItemMethod: Method,
        val modelsSectionEnumField: Field,
        val modelsSectionEnumValue: Any,
        val defaultModelMethod: Method,
        val forNumberMethod: Method,
        val configField: Field,
        val capabilitiesField: Field,
        val supportedModelsField: Field,
    )

    private class Targets(
        val thumbnail: Method,
        val eligibility: Method,
        val entryOwner: Field,
        val entry: Method,
        val deoptimizations: List<Executable>,
        val hintModel: HintModelTarget?,
        val viewFragment: Method?,
        val modelIndicator: ModelIndicatorTarget?,
        val modelPersistence: ModelPersistenceTarget?,
    ) {
        /** True only when Google's own entrypoint check reports the OMNI overlay. */
        fun isOmni(coordinator: Any?): Boolean {
            if (coordinator == null) return false
            return entry.invoke(entryOwner.get(coordinator)) == true
        }
    }
}
