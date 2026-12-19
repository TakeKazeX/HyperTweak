package com.takekazex.hypertweak.hook.rules.systemui.controlcenter

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Switch
import androidx.core.content.ContextCompat
import com.takekazex.hypertweak.BuildConfig
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostContext
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.platform.PlatformLevel
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.locks.ReentrantLock

/** Pure state and stock-list policy for the standalone 5G Quick Settings tile. */
internal object FiveGTilePolicy {
    const val TILE_SPEC = "ht_5g"
    const val STATE_UNAVAILABLE = 0
    const val STATE_INACTIVE = 1
    const val STATE_ACTIVE = 2

    fun resolveState(capable: Boolean, airplaneModeOn: Boolean, userFiveGEnabled: Boolean): Int {
        if (!capable || airplaneModeOn) return STATE_UNAVAILABLE
        return if (userFiveGEnabled) STATE_ACTIVE else STATE_INACTIVE
    }

    fun appendSpecIfMissing(stockTiles: String, spec: String = TILE_SPEC): String {
        if (stockTiles.isBlank()) return spec
        val exists = stockTiles.split(',').any { it.trim() == spec }
        return if (exists) stockTiles else "$stockTiles,$spec"
    }
}

/**
 * Adds a standalone 5G Quick Settings tile to HyperOS 4 Control Center using SystemUI's native
 * `PluginTile` + `MiuiQSTile` path and `QSTileImpl$DrawableIcon`.
 *
 * Unlike borrowing `MiuiNfcTile`, each tile instance gets its own lightweight `MiuiQSTile` proxy
 * with zero NFC listeners or resource-loader injection.
 */
internal object ControlCenterFiveGTileHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingEnabled

    private const val TAG = "FiveGTile"
    private const val QS_FACTORY = "com.android.systemui.qs.tileimpl.MiuiQSFactory"
    private const val PLUGIN_INTERACTOR = "com.android.systemui.qs.pipeline.domain.interactor.QSTilePluginInteractor"
    private const val MIUI_QS_TILE_PLUGIN = "com.android.systemui.plugins.miui.qs.MiuiQSTilePlugin"
    private const val MIUI_QS_TILE = "com.android.systemui.plugins.miui.qs.MiuiQSTile"
    private const val QS_TILE = "com.android.systemui.plugins.qs.QSTile"
    private const val QS_STATE = "com.android.systemui.plugins.qs.QSTile\$State"
    private const val QS_ICON = "com.android.systemui.plugins.qs.QSTile\$Icon"
    private const val QS_CALLBACK = "com.android.systemui.plugins.qs.QSTile\$Callback"
    private const val DRAWABLE_ICON = "com.android.systemui.qs.tileimpl.QSTileImpl\$DrawableIcon"
    private const val HOST_ADAPTER = "com.android.systemui.qs.pipeline.domain.adapter.MiuiQSHostAdapter"
    private const val INTERACTOR_TYPE = "com.android.systemui.qs.pipeline.domain.interactor.CurrentTilesInteractor"
    private const val INTERACTOR_EXT = "com.android.systemui.qs.pipeline.domain.interactor.CurrentTilesInteractorExtKt"
    private const val TELEPHONY = "miui.telephony.TelephonyManager"
    private const val FIVEG_SETTINGS_PKG = "com.android.phone"
    private const val FIVEG_SETTINGS_CLS = "com.android.phone.settings.MiuiFiveGNetworkSetting"
    private const val REFRESH_AFTER_WRITE_MS = 1000L

    private val OBSERVED_GLOBAL_KEYS = listOf(
        "fiveg_user_enable",
        "dual_nr_enabled",
        "multi_sim_data_call",
        Settings.Global.AIRPLANE_MODE_ON,
    )

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingEnabled by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_CC_FIVEG_TILE, false)
    }

    private class Contract(
        val createTile: Method,
        val pluginInteractorField: Field,
        val lazyGet: Method,
        val miuiPluginField: Field,
        val pluginCurrentInteractorField: Field,
        val pluginInterface: Class<*>,
        val getAllPluginTiles: Method,
        val tileInterface: Class<*>,
        val stateCtor: Constructor<*>,
        val stateValueField: Field,
        val stateLabelField: Field,
        val stateContentDescField: Field,
        val stateIconField: Field,
        val stateA11yClassField: Field,
        val stateHandlesLongClickField: Field,
        val stateSpecField: Field,
        val onStateChanged: Method,
        val drawableIconCtor: Constructor<*>,
        val getStockTiles: Method,
        val adapterInteractorField: Field,
        val updateTiles: Method,
    )

    /**
     * Members are looked up at install; nothing is invoked until the host calls the tile. On a cold
     * start `onHook` runs before the Application exists, and calling `getDefault()` then fails the
     * static `Holder` initializers of `miui.telephony`, causing a SystemUI boot crash loop.
     */
    private class Telephony(type: Class<*>) {
        private val getDefault = HostAccess.requirePublicMethod(type, "getDefault", accessible = false)
        private val instance by lazy {
            check(HostContext.appContextOrNull != null) { "application not published" }
            getDefault.invoke(null) ?: error("TelephonyManager.getDefault returned null")
        }
        private val isCapable = HostAccess.requirePublicMethod(type, "isFiveGCapable", accessible = false)
        private val isEnabled = HostAccess.requirePublicMethod(type, "isUserFiveGEnabled", accessible = false)
        private val setEnabled = HostAccess.requirePublicMethod(
            type, "setUserFiveGEnabled", Boolean::class.javaPrimitiveType, accessible = false,
        )
        init {
            check(isCapable.returnType == Boolean::class.javaPrimitiveType)
            check(isEnabled.returnType == Boolean::class.javaPrimitiveType)
            check(setEnabled.returnType == Void.TYPE)
        }
        val capable: Boolean get() = isCapable.invoke(instance) as Boolean
        fun enabled(): Boolean = isEnabled.invoke(instance) as Boolean
        fun set(enabled: Boolean) { setEnabled.invoke(instance, enabled) }
    }

    private class SwapState(
        val pluginInteractor: Any,
        val origPlugin: Any?,
        val tempPlugin: Any,
    )

    private var contract: Contract? by generationState { null }
    private var telephony: Telephony? by generationState { null }
    private var interactorRef: WeakReference<Any>? by generationState { null }
    private val activeDelegates = CopyOnWriteArrayList<WeakReference<FiveGTileDelegate>>()
    private val swapLock = ReentrantLock()
    private val pendingSwap = generationResource(ThreadLocal<SwapState?>()) { it.remove() }
    private val mainHandler = generationMainHandler()

    @Volatile
    private var retired = false

    init {
        generationCleanup {
            retired = true
            clearAllObservers()
            activeDelegates.clear()
        }
        hostRecovery(HostRecoveryPhase.CONTENT) { scope ->
            val component = scope.component ?: return@hostRecovery
            HookFailurePolicy.open(TAG, "recover interactor", Unit) {
                val interactor = HostAccess.provider(component, "currentTilesInteractorImplProvider")
                if (interactor != null) {
                    interactorRef = WeakReference(interactor)
                    if (!retired) triggerTileUpdate(interactor)
                }
            }
        }
    }

    override fun onHook() {
        if (!PlatformLevel.isOs4 || !isMainProcess) return
        retired = false

        val resolved = HookFailurePolicy.open(TAG, "resolve tile contract", null) { resolveContract() } ?: run {
            DebugLog.hookSkipped(TAG, "$QS_FACTORY / $HOST_ADAPTER", "QS tile contract mismatch")
            return
        }
        val resolvedTelephony = HookFailurePolicy.open(TAG, "resolve telephony", null) {
            Telephony(classLoader.loadClass(TELEPHONY))
        } ?: run {
            DebugLog.hookSkipped(TAG, TELEPHONY, "5G API unavailable")
            return
        }
        contract = resolved
        telephony = resolvedTelephony

        resolved.getStockTiles.hook("cc_5g_tile_stock") {
            after { param ->
                HookFailurePolicy.open(TAG, "append stock spec", Unit) {
                    param.thisObject.let { adapter ->
                        resolved.adapterInteractorField.get(adapter)?.let { interactor ->
                            interactorRef = WeakReference(interactor)
                        }
                    }
                    if (retired || !settingEnabled) return@open
                    val current = param.result as? String ?: return@open
                    param.result = FiveGTilePolicy.appendSpecIfMissing(current)
                }
            }
        }

        resolved.createTile.hook("cc_5g_tile_create") {
            before { param ->
                if (retired || !settingEnabled) return@before
                val spec = param.args[0] as? String ?: return@before
                if (spec != FiveGTilePolicy.TILE_SPEC) return@before
                val factory = param.thisObject
                HookFailurePolicy.open(TAG, "prepare plugin swap", Unit) {
                    val lazyInteractor = resolved.pluginInteractorField.get(factory) ?: return@open
                    val pluginInteractor = resolved.lazyGet.invoke(lazyInteractor) ?: return@open
                    resolved.pluginCurrentInteractorField.get(pluginInteractor)?.let { interactor ->
                        interactorRef = WeakReference(interactor)
                    }
                    swapLock.lock()
                    var swapped = false
                    var origPlugin: Any? = null
                    try {
                        origPlugin = resolved.miuiPluginField.get(pluginInteractor)
                        val delegate = FiveGTileDelegate(resolved, resolvedTelephony)
                        activeDelegates.removeAll { it.get() == null }
                        activeDelegates.add(WeakReference(delegate))
                        val tileProxy = Proxy.newProxyInstance(
                            classLoader,
                            arrayOf(resolved.tileInterface),
                            delegate,
                        )
                        val tempPlugin = Proxy.newProxyInstance(
                            classLoader,
                            arrayOf(resolved.pluginInterface),
                            PluginSwapHandler(resolved, origPlugin, tileProxy),
                        )
                        resolved.miuiPluginField.set(pluginInteractor, tempPlugin)
                        pendingSwap.set(SwapState(pluginInteractor, origPlugin, tempPlugin))
                        swapped = true
                    } finally {
                        if (!swapped) {
                            HookFailurePolicy.open(TAG, "rollback plugin field", Unit) {
                                if (resolved.miuiPluginField.get(pluginInteractor) !== origPlugin) {
                                    resolved.miuiPluginField.set(pluginInteractor, origPlugin)
                                }
                            }
                            swapLock.unlock()
                        }
                    }
                }
            }
            after {
                val swap = pendingSwap.get() ?: return@after
                pendingSwap.remove()
                try {
                    HookFailurePolicy.open(TAG, "restore plugin field", Unit) {
                        if (resolved.miuiPluginField.get(swap.pluginInteractor) === swap.tempPlugin) {
                            resolved.miuiPluginField.set(swap.pluginInteractor, swap.origPlugin)
                        }
                    }
                } finally {
                    swapLock.unlock()
                }
            }
        }

        DebugLog.hookRegistered(TAG, "5G quick settings tile")
    }

    private fun resolveContract(): Contract {
        val qsFactory = QS_FACTORY.toClass()
        val qsTile = QS_TILE.toClass()
        val createTile = HostAccess.requireDeclaredMethod(qsFactory, "createTile", String::class.java, accessible = false)
        check(qsTile.isAssignableFrom(createTile.returnType)) { "createTile return type" }
        val pluginInteractorField = qsFactory.getDeclaredField("qSTilePluginInteractor").apply { isAccessible = true }
        val lazyGet = HostAccess.requirePublicMethod(pluginInteractorField.type, "get", accessible = false)

        val pluginInteractorClass = PLUGIN_INTERACTOR.toClass()
        val pluginInterface = MIUI_QS_TILE_PLUGIN.toClass()
        val miuiPluginField = pluginInteractorClass.getDeclaredField("miuiQSTilePlugin").apply { isAccessible = true }
        check(pluginInterface.isAssignableFrom(miuiPluginField.type)) { "miuiQSTilePlugin field type" }
        val interactorInterface = INTERACTOR_TYPE.toClass()
        val pluginCurrentInteractorField = pluginInteractorClass.getDeclaredField("currentTilesInteractor").apply { isAccessible = true }
        check(interactorInterface.isAssignableFrom(pluginCurrentInteractorField.type)) { "currentTilesInteractor field type" }
        val getAllPluginTiles = HostAccess.requirePublicMethod(pluginInterface, "getAllPluginTiles", accessible = false)
        check(Map::class.java.isAssignableFrom(getAllPluginTiles.returnType)) { "getAllPluginTiles return type" }

        val tileInterface = MIUI_QS_TILE.toClass()
        val stateClass = QS_STATE.toClass()
        val iconClass = QS_ICON.toClass()
        val callbackClass = QS_CALLBACK.toClass()
        val stateCtor = stateClass.getDeclaredConstructor().apply { isAccessible = true }
        fun stateField(name: String, expected: Class<*>) =
            stateClass.getDeclaredField(name).apply { isAccessible = true }.also {
                check(it.type == expected) { "QSTile\$State.$name type" }
            }
        val stateValueField = stateField("state", Int::class.javaPrimitiveType!!)
        val stateLabelField = stateField("label", CharSequence::class.java)
        val stateContentDescField = stateField("contentDescription", CharSequence::class.java)
        val stateIconField = stateField("icon", iconClass)
        val stateA11yClassField = stateField("expandedAccessibilityClassName", String::class.java)
        val stateHandlesLongClickField = stateField("handlesLongClick", Boolean::class.javaPrimitiveType!!)
        val stateSpecField = stateField("spec", String::class.java)
        val onStateChanged = HostAccess.requirePublicMethod(callbackClass, "onStateChanged", stateClass, accessible = false)

        val drawableIconCtor = DRAWABLE_ICON.toClass().getDeclaredConstructor(Drawable::class.java).apply { isAccessible = true }

        val hostAdapterClass = HOST_ADAPTER.toClass()
        val getStockTiles = HostAccess.requireDeclaredMethod(hostAdapterClass, "getStockTiles", accessible = false)
        check(getStockTiles.returnType == String::class.java) { "getStockTiles return type" }
        val adapterInteractorField = hostAdapterClass.getDeclaredField("interactor").apply { isAccessible = true }
        check(interactorInterface.isAssignableFrom(adapterInteractorField.type)) { "adapter interactor field type" }

        val interactorExtClass = INTERACTOR_EXT.toClass()
        val updateTiles = HostAccess.requirePublicMethod(interactorExtClass, "updateTiles", interactorInterface, accessible = false)

        return Contract(
            createTile = createTile,
            pluginInteractorField = pluginInteractorField,
            lazyGet = lazyGet,
            miuiPluginField = miuiPluginField,
            pluginCurrentInteractorField = pluginCurrentInteractorField,
            pluginInterface = pluginInterface,
            getAllPluginTiles = getAllPluginTiles,
            tileInterface = tileInterface,
            stateCtor = stateCtor,
            stateValueField = stateValueField,
            stateLabelField = stateLabelField,
            stateContentDescField = stateContentDescField,
            stateIconField = stateIconField,
            stateA11yClassField = stateA11yClassField,
            stateHandlesLongClickField = stateHandlesLongClickField,
            stateSpecField = stateSpecField,
            onStateChanged = onStateChanged,
            drawableIconCtor = drawableIconCtor,
            getStockTiles = getStockTiles,
            adapterInteractorField = adapterInteractorField,
            updateTiles = updateTiles,
        )
    }

    private class PluginSwapHandler(
        private val c: Contract,
        private val origPlugin: Any?,
        private val tileProxy: Any,
    ) : InvocationHandler {
        override fun invoke(proxy: Any, method: Method, args: Array<out Any?>?): Any? {
            if (method.declaringClass == Any::class.java) {
                return when (method.name) {
                    "equals" -> proxy === args?.firstOrNull()
                    "hashCode" -> System.identityHashCode(proxy)
                    "toString" -> "HyperTweakFiveGPluginSwap"
                    else -> null
                }
            }
            if (method.name == "getAllPluginTiles" && (args == null || args.isEmpty())) {
                val origMap = origPlugin?.let { c.getAllPluginTiles.invoke(it) as? Map<*, *> }
                val merged = HashMap<Any?, Any?>((origMap?.size ?: 0) + 1)
                if (origMap != null) merged.putAll(origMap)
                merged[FiveGTilePolicy.TILE_SPEC] = tileProxy
                return merged
            }
            val orig = origPlugin
            return if (orig != null) {
                if (args == null) method.invoke(orig) else method.invoke(orig, *args)
            } else if (method.returnType == String::class.java) {
                ""
            } else {
                null
            }
        }
    }

    private class FiveGTileDelegate(
        private val c: Contract,
        private val tel: Telephony,
    ) : InvocationHandler {
        private val state: Any = c.stateCtor.newInstance()
        private val callbacks = CopyOnWriteArrayList<Any>()
        private val observerLock = Any()
        private var observers: List<AutoCloseable> = emptyList()

        override fun invoke(proxy: Any, method: Method, args: Array<out Any?>?): Any? {
            if (method.declaringClass == Any::class.java) {
                return when (method.name) {
                    "equals" -> proxy === args?.firstOrNull()
                    "hashCode" -> System.identityHashCode(proxy)
                    "toString" -> "HyperTweakFiveGTile"
                    else -> null
                }
            }
            return when (method.name) {
                "isAvailable" -> isAvailable()
                "getTileSpec" -> FiveGTilePolicy.TILE_SPEC
                "newTileState" -> c.stateCtor.newInstance()
                "getState" -> {
                    if (c.stateLabelField.get(state) == null) refreshState()
                    state
                }
                "refreshState" -> {
                    refreshState()
                    null
                }
                "handleClick" -> {
                    handleClick()
                    null
                }
                "getLongClickIntent" -> longClickIntent()
                "addCallback" -> {
                    args?.firstOrNull()?.let { cb ->
                        if (!callbacks.contains(cb)) callbacks.add(cb)
                    }
                    null
                }
                "removeCallback" -> {
                    args?.firstOrNull()?.let(callbacks::remove)
                    null
                }
                "setListening" -> {
                    setListening(args?.firstOrNull() as? Boolean == true)
                    null
                }
                "getMetricsCategory" -> 0
                "composeChangeAnnouncement" -> null
                "getStateMessage" -> null
                else -> defaultReturn(method.returnType)
            }
        }

        private fun isAvailable(): Boolean {
            if (retired || !settingEnabled) return false
            if (HostContext.appContextOrNull == null) return false
            return HookFailurePolicy.open(TAG, "check 5G capability", false) { tel.capable }
        }

        private fun handleClick() {
            if (retired || !settingEnabled) return
            val context = HostContext.appContextOrNull ?: return
            HookFailurePolicy.open(TAG, "toggle 5G", Unit) {
                val capable = tel.capable
                val airplaneOn = isAirplaneModeOn(context)
                if (!capable || airplaneOn) {
                    refreshState()
                    notifyCallbacks()
                    return@open
                }
                val target = !tel.enabled()
                tel.set(target)
                DebugLog.i(TAG, "5G tile toggled enabled=$target")
                refreshState()
                notifyCallbacks()
                // The phone process may refuse or delay; re-read actual state.
                mainHandler.postDelayed({
                    if (!retired) {
                        refreshState()
                        notifyCallbacks()
                    }
                }, REFRESH_AFTER_WRITE_MS)
            }
        }

        private fun refreshState() {
            val context = HostContext.appContextOrNull ?: return
            HookFailurePolicy.open(TAG, "refresh 5G state", Unit) {
                val capable = tel.capable
                val airplaneOn = isAirplaneModeOn(context)
                val enabled = if (capable && !airplaneOn) tel.enabled() else false
                val tileState = FiveGTilePolicy.resolveState(capable, airplaneOn, enabled)
                val moduleContext = context.createPackageContext(BuildConfig.APPLICATION_ID, 0)
                val label = moduleContext.getString(R.string.qs_tile_5g_label)
                val drawable = ContextCompat.getDrawable(moduleContext, R.drawable.ic_qs_tile_5g)?.mutate()

                c.stateValueField.setInt(state, tileState)
                c.stateLabelField.set(state, label)
                c.stateContentDescField.set(state, label)
                c.stateA11yClassField.set(state, Switch::class.java.name)
                c.stateHandlesLongClickField.setBoolean(state, true)
                c.stateSpecField.set(state, FiveGTilePolicy.TILE_SPEC)
                if (drawable != null) {
                    c.stateIconField.set(state, c.drawableIconCtor.newInstance(drawable))
                }
            }
        }

        private fun notifyCallbacks() {
            for (callback in callbacks) {
                HookFailurePolicy.open(TAG, "notify callback", Unit) {
                    c.onStateChanged.invoke(callback, state)
                }
            }
        }

        private fun setListening(listening: Boolean) {
            synchronized(observerLock) {
                if (!listening || retired || !settingEnabled) {
                    clearObserversLocked()
                    return
                }
                if (observers.isNotEmpty()) return
                val context = HostContext.appContextOrNull ?: return
                val resolver = context.contentResolver
                observers = OBSERVED_GLOBAL_KEYS.map { key ->
                    generationObserver(resolver, Settings.Global.getUriFor(key), handler = mainHandler) { _, _ ->
                        if (!retired) {
                            refreshState()
                            notifyCallbacks()
                        }
                    }
                }
            }
        }

        fun clearObservers() {
            synchronized(observerLock) {
                clearObserversLocked()
            }
        }

        private fun clearObserversLocked() {
            val current = observers
            observers = emptyList()
            current.forEach { observer ->
                HookFailurePolicy.open(TAG, "close observer", Unit) { observer.close() }
            }
        }

        private fun longClickIntent(): Intent = Intent(Intent.ACTION_MAIN).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            component = ComponentName(FIVEG_SETTINGS_PKG, FIVEG_SETTINGS_CLS)
        }

        private fun isAirplaneModeOn(context: Context): Boolean =
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1

        private fun defaultReturn(type: Class<*>): Any? = when (type) {
            Boolean::class.javaPrimitiveType -> false
            Int::class.javaPrimitiveType -> 0
            Long::class.javaPrimitiveType -> 0L
            Float::class.javaPrimitiveType -> 0f
            Double::class.javaPrimitiveType -> 0.0
            else -> null
        }
    }

    private fun clearAllObservers() {
        activeDelegates.forEach { it.get()?.clearObservers() }
    }

    private fun triggerTileUpdate(interactor: Any? = interactorRef?.get()) {
        val c = contract ?: return
        val target = interactor ?: return
        HookFailurePolicy.open(TAG, "update tiles", Unit) {
            c.updateTiles.invoke(null, target)
        }
    }

    fun refreshSettings() {
        Preferences.invalidateRuntimeReadCache()
        mainHandler.post {
            if (!retired) {
                if (!settingEnabled) clearAllObservers()
                triggerTileUpdate()
            }
        }
    }

    override fun saveHotReloadState(): Any? = interactorRef?.get()?.let(::WeakReference)

    override fun restoreHotReloadState(state: Any?) {
        val interactor = (state as? WeakReference<*>)?.get() ?: return
        interactorRef = WeakReference(interactor)
        mainHandler.post { if (!retired) triggerTileUpdate(interactor) }
    }

    override fun onPrepareHotReload() {
        retired = true
        clearAllObservers()
        val c = contract ?: return
        val interactor = interactorRef?.get() ?: return
        // Runs after hooks are swapped: if the replacement disables or removes this feature,
        // CurrentTilesInteractorImpl sees oldTile.isAvailable() == false and destroys it cleanly.
        Handler(Looper.getMainLooper()).post {
            HookFailurePolicy.open(TAG, "reload tiles on retire", Unit) {
                c.updateTiles.invoke(null, interactor)
            }
        }
    }
}
