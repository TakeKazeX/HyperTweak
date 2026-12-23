package com.takekazex.hypertweak.hook.rules.mediaeditor

import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HostContext
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys as Keys
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Field

object MediaEditorFeatureHooker : StaticHooker() {
    private const val TAG = "MediaEditorFeatures"
    private val switches by hookSetting(emptyMap<String, Boolean>()) {
        editorKeys.associateWith { Preferences.getBoolean(it, false) }
    }
    private val models = mapOf(
        "aigc_image_edgecloud_deblur" to Keys.KEY_EDITOR_DEBLUR,
        "ai_composition" to Keys.KEY_EDITOR_COMPOSITION,
    )

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = switches.values.any { it }

    override fun onHook() {
        val apk = hookParam.appInfo?.sourceDir ?: return
        prepareDexContract(
            id = "mediaeditor.features", apk = apk, schema = 2, compute = EditorResolver(classLoader)::scan,
            encode = EditorTargets::encode, decode = EditorTargets.Companion::decode, install = ::install,
        )
    }

    private val fullMenu = ThreadLocal<Boolean>()
    internal val buildingFullMenu get() = fullMenu.get() == true

    private fun install(targets: EditorTargets) {
        catalog = targets.modules
        targets.callers.forEach { deoptimize(it) }
        targets.gates.forEach { (key, gate) ->
            val needsCatalog = key in models.values
            gate.hook(key) {
                after { param ->
                    if (switches[key] == true && (!needsCatalog || modules.any { it.key == key })) param.result = true
                }
            }
        }
        // LCC is tested first and selects four of the six Leica filters. Only change that
        // decision inside the two list builders, never in watermarks or capture metadata.
        if (targets.lcc != null && Keys.KEY_EDITOR_FILTERS in targets.gates) {
            targets.lcc.hook("editor_filter_lcc") {
                after { param -> if (buildingFullMenu) param.result = false }
            }
            targets.localMenus.forEach { menu ->
                deoptimize(menu)
                menu.hook("editor_menu_${menu.declaringClass.name}") {
                    intercept { chain ->
                        if (switches[Keys.KEY_EDITOR_FILTERS] != true || buildingFullMenu) return@intercept chain.proceed()
                        fullMenu.set(true)
                        try { chain.proceed() } finally { fullMenu.remove() }
                    }
                }
            }
        }
        targets.filters.forEach { constructor ->
            val allow = requireNotNull(EditorTargets.deviceListIndex(constructor.parameterTypes.map { it.name }))
            constructor.hook("editor_filter_${constructor.declaringClass.name}") {
                before { param ->
                    if (switches[Keys.KEY_EDITOR_FILTERS] == true) {
                        param.args[allow] = listOf("*")
                        param.args[allow + 1] = emptyList<String>()
                    }
                }
            }
        }
        // The catalog initializer reads PhotoShopApp, which is published during attachBaseContext.
        if (HostContext.appContextOrNull == null) main.post { refreshModules() } else refreshModules()
        DebugLog.i(TAG, "gates=${targets.gates.keys} filterModels=${targets.filters.size}")
    }

    private class Module(val key: String, val instance: Any, val field: Field, val original: Boolean)
    private val main = generationMainHandler()
    private var catalog: ModuleFields? by generationState { null }
    private var modules by generationState { emptyList<Module>() }

    private fun adoptModules(fields: ModuleFields) {
        fields.catalog.isAccessible = true
        fields.model.isAccessible = true
        fields.supported.isAccessible = true
        val catalog = fields.catalog.get(null) as? List<*> ?: return
        modules = models.mapNotNull { (model, key) ->
            val entry = catalog.singleOrNull { fields.model.get(it) == model } ?: return@mapNotNull null
            Module(key, entry, fields.supported, fields.supported.getBoolean(entry))
        }
    }

    @Synchronized
    fun refreshModules(): Boolean {
        if (generationRetired) return true
        val enabled = switches
        if (modules.isEmpty() && models.values.any { enabled[it] == true }) {
            val fields = catalog ?: return true // A cold scan publishes its contract asynchronously.
            runCatching { adoptModules(fields) }.onFailure {
                DebugLog.w(TAG, "AI catalog unavailable", it)
                return false
            }
        }
        return updateModules(enabled)
    }

    private fun updateModules(enabled: Map<String, Boolean>): Boolean {
        var applied = true
        modules.forEach { module ->
            runCatching {
                module.field.setBoolean(module.instance, module.original || enabled[module.key] == true)
            }.onFailure {
                applied = false
                DebugLog.w(TAG, "cannot update ${module.key}", it)
            }
        }
        return applied
    }

    override fun onPrepareHotReload() {
        updateModules(emptyMap())
    }
}
