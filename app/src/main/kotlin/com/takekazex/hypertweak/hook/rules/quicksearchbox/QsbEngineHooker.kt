package com.takekazex.hypertweak.hook.rules.quicksearchbox

import android.os.Handler
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostContext
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.dex.DexContractMembers
import com.takekazex.hypertweak.hook.rules.shared.InliningCallers
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.FieldUsingType
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Modifier

/**
 * Adds search engines to Xiaomi Search's engine switcher.
 *
 * The engine list is cloud data, parsed on the engine provider's own HandlerThread. Each scene
 * (search box, hot list) becomes one model built by
 * `(LinkedHashMap<name, item> map, List<item> list, int visibleCount, int sceneId, boolean reset)`.
 * The switcher shows the list, searches look the current engine up in the map, and the parser
 * truncates the search-box list to the visible count. Before that constructor runs, the added
 * engines go into both the map and the list, after the visible host engines, and the count grows
 * to include them. Both scenes get them: a hot-word search switches to the hot-list scene, and
 * the provider copies the chosen engine into every scene.
 *
 * Contracts:
 * - scene constructor: the only constructor of that shape, called from the parser class that
 *   reads `homepageSearchEngineCount` and `searchEngineSceneId`;
 * - engine item: the class whose `toString` starts with `SearchEngineItem{searchEngineName='`,
 *   built through its `(name, channel, showIcon, url, iconUrl, zh_CN, zh_TW, en_US, bo_CN, ug_CN)`
 *   constructor, the argument order its JSON reader uses;
 * - engine provider: the class that logs `QSB.SearchEngineDataProvider` / `notifyInitDataFinish:`.
 *   Its static self-typed field holds the living instance, its Handler field runs its parse task,
 *   and its Runnable-typed field is that parse task.
 *
 * Enabling, disabling and hot reload repost the provider's own parse task, which re-reads the
 * local engine file, so a living Xiaomi Search shows the change without a restart.
 */
object QsbEngineHooker : StaticHooker() {
    private val settingExtraEngines by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_QSB_EXTRA_ENGINES, false)
    }

    private const val TAG = "QsbEngines"
    private const val TARGET = "Xiaomi Search engine list"
    private const val ITEM_MARKER = "SearchEngineItem{searchEngineName='"
    private const val PROVIDER_TAG = "QSB.SearchEngineDataProvider"
    private const val PROVIDER_READY = "notifyInitDataFinish:"
    private const val SCENE_COUNT_KEY = "homepageSearchEngineCount"
    private const val SCENE_ID_KEY = "searchEngineSceneId"

    private val SCENE_SHAPE: Array<Class<*>> = arrayOf(
        java.util.LinkedHashMap::class.java, List::class.java,
        Integer.TYPE, Integer.TYPE, java.lang.Boolean.TYPE,
    )
    private val ITEM_SHAPE: Array<Class<*>> = arrayOf(
        String::class.java, String::class.java, java.lang.Boolean.TYPE,
        String::class.java, String::class.java, String::class.java, String::class.java,
        String::class.java, String::class.java, String::class.java,
    )

    private data class Targets(
        val scene: Constructor<*>,
        val sceneCallers: List<Executable>,
        val item: Constructor<*>,
        val itemName: Field,
        val provider: ProviderAccess,
    )

    private data class ProviderAccess(val instance: Field, val handler: Field, val task: Field) {
        /** Reposts the living provider's parse task; false when Xiaomi Search has no provider yet. */
        fun reparse(): Boolean {
            val provider = instance.get(null) ?: return false
            val handler = handler.get(provider) as? Handler ?: return false
            val task = task.get(provider) as? Runnable ?: return false
            return handler.post(task)
        }
    }

    @Volatile private var provider: ProviderAccess? = null

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingExtraEngines

    init {
        // Retirement (switch off, hot reload) re-reads the engine file without the added engines.
        generationCleanup {
            reparse("retire")
            provider = null
        }
    }

    override fun onHook() {
        if (hookParam.processName != QsbBrowserHooker.PACKAGE) return
        if (!settingExtraEngines) {
            DebugLog.hookSkippedDebug(TAG, TARGET, "disabled")
            return
        }
        val apk = hookParam.appInfo?.sourceDir ?: run {
            DebugLog.hookSkipped(TAG, TARGET, "source APK unavailable")
            return
        }
        prepareDexContract("quicksearchbox.extra_engines", apk, compute = ::resolve, encode = {
            DexContractMembers.encode(
                "scene" to it.scene, "sceneCallers" to it.sceneCallers, "item" to it.item, "itemName" to it.itemName,
                "instance" to it.provider.instance, "handler" to it.provider.handler, "task" to it.provider.task,
            )
        }, decode = { members ->
            val scene = members.constructor("scene").also { require(it.parameterTypes.contentEquals(SCENE_SHAPE)) }
            val item = members.constructor("item").also { require(it.parameterTypes.contentEquals(ITEM_SHAPE)) }
            val itemName = members.field("itemName").also {
                require(it.declaringClass == item.declaringClass && it.type == String::class.java)
                it.isAccessible = true
            }
            val provider = requireNotNull(providerAccess(members.field("instance").declaringClass)) { "engine provider fields changed" }
            require(provider == ProviderAccess(members.field("instance"), members.field("handler"), members.field("task")))
            Targets(scene, members.executables("sceneCallers"), item, itemName, provider)
        }, install = ::install)
    }

    private fun resolve(bridge: DexKitBridge): Targets? {
        val parser = bridge.findClass { matcher { usingStrings(SCENE_COUNT_KEY, SCENE_ID_KEY) } }.singleOrNull() ?: return null
        val sceneData = bridge.findMethod {
            matcher {
                name("<init>")
                paramTypes(*SCENE_SHAPE)
            }
        }.singleOrNull()?.takeIf { data -> data.callers.any { it.declaredClassName == parser.name } } ?: return null
        val scene = runCatching { sceneData.getConstructorInstance(classLoader) }.getOrNull() ?: return null
        val itemClass = bridge.findClass { matcher { usingStrings(ITEM_MARKER) } }.singleOrNull() ?: return null
        val itemData = bridge.findMethod {
            matcher {
                declaredClass(itemClass.name)
                name("<init>")
                paramTypes(*ITEM_SHAPE)
            }
        }.singleOrNull() ?: return null
        val item = runCatching { itemData.getConstructorInstance(classLoader) }.getOrNull() ?: return null
        // The constructor stores its first argument (the engine key) first.
        val itemName = itemData.usingFields.firstOrNull { it.usingType == FieldUsingType.Write }?.field
            ?.takeIf { it.declaredClassName == itemClass.name && it.typeName == String::class.java.name }
            ?.let { runCatching { it.getFieldInstance(classLoader) }.getOrNull() } ?: return null
        val providerClass = bridge.findClass { matcher { usingStrings(PROVIDER_TAG, PROVIDER_READY) } }.singleOrNull()
            ?.let { runCatching { it.getInstance(classLoader) }.getOrNull() } ?: return null
        val provider = providerAccess(providerClass) ?: return null
        return Targets(scene, InliningCallers.of(sceneData, classLoader), item, itemName, provider)
    }

    private fun providerAccess(type: Class<*>): ProviderAccess? {
        val fields = type.declaredFields
        val instance = fields.singleOrNull { Modifier.isStatic(it.modifiers) && it.type == type } ?: return null
        val handler = fields.singleOrNull { !Modifier.isStatic(it.modifiers) && Handler::class.java.isAssignableFrom(it.type) } ?: return null
        val task = fields.singleOrNull {
            !Modifier.isStatic(it.modifiers) && Runnable::class.java.isAssignableFrom(it.type) && !Handler::class.java.isAssignableFrom(it.type)
        } ?: return null
        listOf(instance, handler, task).forEach { it.isAccessible = true }
        return ProviderAccess(instance, handler, task)
    }

    private fun install(targets: Targets) {
        runCatching {
            targets.sceneCallers.forEach(::deoptimize)
            targets.scene.isAccessible = true
            targets.item.isAccessible = true
            targets.itemName.isAccessible = true
            targets.scene.hook {
                before { param ->
                    HookFailurePolicy.open(TAG, TARGET, Unit) {
                        if (!settingExtraEngines) return@open
                        val map = param.args[0] as? java.util.LinkedHashMap<*, *> ?: return@open
                        val list = param.args[1] as? List<*> ?: return@open
                        val count = param.args[2] as? Int ?: return@open
                        val (merged, visible) = QsbExtraEngines.merge(
                            list.filterNotNull(), count,
                            name = { targets.itemName.get(it) as? String },
                            create = { newItem(targets.item, it) },
                        )
                        if (merged.size == list.size) return@open
                        val names = LinkedHashMap<Any?, Any?>(map)
                        merged.forEach { names.putIfAbsent(targets.itemName.get(it), it) }
                        param.args[0] = names
                        param.args[1] = ArrayList(merged)
                        param.args[2] = visible
                        DebugLog.d(TAG, "scene ${param.args[3]} engines ${list.size}->${merged.size} visible $count->$visible")
                    }
                }
            }
            provider = targets.provider
            DebugLog.hookRegistered(TAG, TARGET)
            reparse("install")
        }.onFailure { DebugLog.hookFailed(TAG, targets.scene.toGenericString(), it) }
    }

    private fun newItem(item: Constructor<*>, engine: QsbExtraEngine): Any = item.newInstance(
        engine.name, "", engine.icon != null, engine.template, engine.icon.orEmpty(),
        engine.titleZhCn, engine.titleZhTw, engine.titleEn, engine.titleEn, engine.titleEn,
    )

    /** Never touches host singletons before the Application exists (cold-start install). */
    private fun reparse(reason: String) {
        if (HostContext.appContextOrNull == null) return
        val access = provider ?: return
        runCatching { access.reparse() }
            .onSuccess { if (it) DebugLog.d(TAG, "engine list reparse posted ($reason)") }
            .onFailure { DebugLog.w(TAG, "engine list reparse failed ($reason)", it) }
    }
}
