package com.takekazex.hypertweak.hook.rules.systemui.controlcenter

import com.takekazex.hypertweak.hook.base.InstallPolicy
import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.view.View
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostContext
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.cachedDeclaredField
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Adds per-SIM "Use 5G networks" switches to the cellular detail page of the control center
 * (long-press on mobile data), between the native "Other settings" divider and Smart dual SIM.
 *
 * Host (SystemUI 17.03.260226.r): `MiuiCellularTile$CellularDetailAdapter.updateItems()` builds
 * `SelectableItem`s (tag = SIM slot) and, with two SIMs, a `TextDividerItem` plus one `ToggleItem`.
 * Its `onDetailItemClick` treats *every* ToggleItem as Smart dual SIM, so injected rows are routed by
 * identity and any foreign ToggleItem whose title is not the host's Smart dual SIM title is
 * swallowed. R8 removed ToggleItem's constructor, so rows are allocated without one.
 * The switch writes through `miui.telephony.TelephonyManager.setUserFiveGEnabled(enabled, slot)`;
 * row visibility follows the phone-published `fiveg_switch_visible<slot>` (carrier and cloud gates).
 */
object CellularDetailFiveGHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingEnabled

    private const val TAG = "CellularFiveG"
    private const val ADAPTER = "com.android.systemui.qs.tiles.MiuiCellularTile\$CellularDetailAdapter"
    private const val CONTENT = "com.android.systemui.qs.QSDetailContent"
    private const val SUFFIX = "Cellular"
    private const val PHONE = "com.android.phone"
    private const val REFRESH_AFTER_WRITE_MS = 1000L

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingEnabled by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_CC_CELLULAR_FIVEG_TOGGLE, false)
    }

    private class Contract(
        val adapterType: Class<*>,
        val itemType: Class<*>,
        val toggleType: Class<*>,
        val selectableType: Class<*>,
        val dividerType: Class<*>,
        val divider: Constructor<*>,
        val callback: Field,
        val adapterItems: Field,
        val suffix: Method,
        val updateItems: Method,
        val toggleTitle: Field,
        val toggleSummary: Field,
        val toggleChecked: Field,
        val selectableTitle: Field,
        val selectableTag: Field,
        val getType: Method,
    )

    /**
     * Members are looked up at install; nothing is invoked until the first injection. On a cold start
     * onHook runs before the Application exists, and `getDefault()` then fails the static `Holder`
     * initializers of miui.telephony (they read `ActivityThread.currentApplication()`), leaving those
     * classes permanently erroneous for SystemUI itself: a boot crash loop.
     */
    private class Telephony(type: Class<*>) {
        private val getDefault = HostAccess.requirePublicMethod(type, "getDefault", accessible = false)
        private val instance by lazy {
            check(HostContext.appContextOrNull != null) { "application not published" }
            getDefault.invoke(null) ?: error("TelephonyManager.getDefault returned null")
        }
        private val isCapable = HostAccess.requirePublicMethod(type, "isFiveGCapable", accessible = false)
        private val isDualNr = HostAccess.requirePublicMethod(type, "isDualNrSupported", accessible = false)
        private val isEnabled = HostAccess.requirePublicMethod(type, "isUserFiveGEnabled", Int::class.javaPrimitiveType, accessible = false)
        private val setEnabled = HostAccess.requirePublicMethod(
            type, "setUserFiveGEnabled", Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType, accessible = false
        )
        init {
            check(listOf(isCapable, isDualNr, isEnabled).all { it.returnType == Boolean::class.javaPrimitiveType })
            check(setEnabled.returnType == Void.TYPE)
        }
        val capable: Boolean by lazy { isCapable.invoke(instance) as Boolean }
        val dualNr: Boolean by lazy { isDualNr.invoke(instance) as Boolean }
        fun enabled(slot: Int) = isEnabled.invoke(instance, slot) as Boolean
        fun set(enabled: Boolean, slot: Int) { setEnabled.invoke(instance, enabled, slot) }
    }

    /** Resource ids only: SystemUI survives a locale change, so strings are resolved at use. */
    private class LabelIds(val otherSettings: Int, val smartDualSim: Int, val switchTitle: Int, val simTitle: Int)
    private class Labels(val otherSettings: String, val switchTitle: String, val simTitle: String)

    private var contract: Contract? by generationState { null }
    private var telephony: Telephony? by generationState { null }
    private var labelIds: LabelIds? by generationState { null }
    private val adapters = instanceTracker()
    /** Identity-keyed: ToggleItem.equals/hashCode include isChecked, which the host flips before the callback. */
    private val rows = ArrayList<Pair<WeakReference<Any>, Int>>()
    private var binding = 0
    /** Rows are injected only with the bind guard installed: without it a recycled holder can write 5G. */
    private var bindGuarded by generationState { false }
    private var observers: List<AutoCloseable> by generationState { emptyList() }
    private val main = generationMainHandler()
    @Volatile private var retired = false
    init { generationCleanup { retired = true; rows.clear(); binding = 0 } }

    override fun onHook() {
        if (!isMainProcess) return
        retired = false
        val resolved = HookFailurePolicy.open(TAG, "resolve detail contract", null) { resolve() } ?: run {
            DebugLog.hookSkipped(TAG, "$ADAPTER / $CONTENT", "detail contract mismatch")
            return
        }
        telephony = HookFailurePolicy.open(TAG, "resolve telephony", null) {
            Telephony(classLoader.loadClass("miui.telephony.TelephonyManager"))
        } ?: run {
            DebugLog.hookSkipped(TAG, "miui.telephony.TelephonyManager", "5G API unavailable")
            return
        }
        contract = resolved

        // setCallback() and setItems() only post to the view's main-thread handler, which hands the
        // posted Item[] to handleSetItems(). Hook the handler's handleMessage(): its only caller is
        // the framework's Handler.dispatchMessage, which cannot inline app code, so no caller needs
        // deoptimization (setItems and handleSetItems are both within the inliner's size limit).
        val itemArray = java.lang.reflect.Array.newInstance(resolved.itemType, 0).javaClass
        val uiHandler = "$CONTENT\$uiHandler\$1".toClassOrNull()
        val handleMessage = uiHandler?.takeIf { Handler::class.java.isAssignableFrom(it) }?.let { type ->
            runCatching { HostAccess.requireDeclaredMethod(type, "handleMessage", android.os.Message::class.java, accessible = false) }.getOrNull()
        }
        val handlerOwner = uiHandler?.declaredFields?.singleOrNull { it.type == CONTENT.toClass() }?.apply { isAccessible = true }
        if (handleMessage == null || handlerOwner == null) {
            DebugLog.hookSkipped(TAG, "$CONTENT\$uiHandler\$1#handleMessage", "detail item handler mismatch")
            return
        }
        handleMessage.hook("cc_cellular_5g_rows") {
            before { param -> guarded("inject rows") {
                val message = param.args[0] as? android.os.Message ?: return@guarded
                if (!itemArray.isInstance(message.obj)) return@guarded
                val content = handlerOwner.get(param.thisObject) ?: return@guarded
                val holder = arrayOf<Any?>(message.obj)
                injectRows(resolved, content, holder)
                if (holder[0] !== message.obj) message.obj = holder[0]
            } }
        }

        val onClick = HostAccess.requireDeclaredMethod(resolved.adapterType, "onDetailItemClick", resolved.itemType, accessible = false)
        onClick.hook("cc_cellular_5g_click") {
            before { param -> guarded("route toggle") { if (routeClick(resolved, param.args[0])) param.result = null } }
        }

        // Rebinding a recycled ToggleItemHolder calls setChecked() while the previous row's listener
        // is still attached, which reports the old item. Treat callbacks during bind as spurious.
        // Only the typed onBindViewHolder(ItemHolder, int) is hooked: the bridges reach it, and its
        // body (1257 code units on this host) is far above the inliner's limit, so no deopt is needed.
        val adapterClass = "$CONTENT\$Adapter".toClassOrNull()
        val binds = adapterClass?.declaredMethods?.filter { it.name == "onBindViewHolder" }.orEmpty()
        val group = adapterClass?.let { type -> HookFailurePolicy.open(TAG, "resolve row grouping", null) { resolveGroup(type, binds) } }
        if (group == null) {
            DebugLog.hookSkipped(TAG, "$CONTENT\$Adapter#onBindViewHolder(ItemHolder,int)", "bind guard unavailable")
            return
        }
        group.typedBind.hook {
            before { binding++ }
            after { param ->
                if (binding > 0) binding--
                guarded("group rows") { groupRow(resolved, group, param) }
            }
        }
        bindGuarded = true
        DebugLog.hookRegistered(TAG, "cellular detail 5G rows")
    }

    private class Group(
        val typedBind: Method,
        val owner: Field,
        val items: Field,
        val radius: Field,
        val itemView: Field,
    )

    /** `onBindViewHolder(ItemHolder, int)` and the fields its native toggle branch styles from. */
    private fun resolveGroup(adapter: Class<*>, binds: List<Method>): Group {
        val content = CONTENT.toClass()
        val holder = "$CONTENT\$ItemHolder".toClass()
        val typed = binds.single { it.parameterTypes.contentEquals(arrayOf(holder, Int::class.javaPrimitiveType)) }
        val owner = adapter.declaredFields.single { it.type == content }.apply { isAccessible = true }
        val itemArray = java.lang.reflect.Array.newInstance("$CONTENT\$Item".toClass(), 0).javaClass
        val items = content.declaredFields.single { it.type == itemArray }.apply { isAccessible = true }
        val radius = content.cachedDeclaredField("universalCornerRadius", accessible = true)
            .also { check(it.type == Float::class.javaPrimitiveType) }
        val itemView = "androidx.recyclerview.widget.RecyclerView\$ViewHolder".toClass()
            .cachedDeclaredField("itemView", accessible = true).also { check(it.type == View::class.java) }
        return Group(typed, owner, items, radius, itemView)
    }

    /**
     * The host draws every ToggleItem as its own rounded card. When a run of adjacent toggles holds
     * an injected row (卡1/卡2 5G + Smart dual SIM), round only the run's outer corners, as the host
     * does for grouped SIM rows; backgrounds are plain shapes, so the outline alone forms the card.
     */
    private fun groupRow(c: Contract, g: Group, param: com.takekazex.hypertweak.hook.base.HookParam) {
        if (retired || !settingEnabled) return
        val content = g.owner.get(param.thisObject) ?: return
        val items = g.items.get(content) as? Array<*> ?: return
        val position = param.args[1] as? Int ?: return
        if (position !in items.indices || !c.toggleType.isInstance(items[position])) return
        var first = position
        while (first > 0 && c.toggleType.isInstance(items[first - 1])) first--
        var last = position
        while (last < items.lastIndex && c.toggleType.isInstance(items[last + 1])) last++
        if (first == last) return
        if ((first..last).none { index -> rows.any { it.first.get() === items[index] } }) return
        val view = g.itemView.get(param.args[0]) as? View ?: return
        val r = g.radius.getFloat(content)
        view.outlineProvider = CornerOutline(if (position == first) r else 0f, if (position == last) r else 0f)
        view.clipToOutline = true
        view.invalidateOutline()
    }

    private class CornerOutline(private val top: Float, private val bottom: Float) : android.view.ViewOutlineProvider() {
        override fun getOutline(view: View, outline: android.graphics.Outline) {
            val path = android.graphics.Path()
            path.addRoundRect(
                android.graphics.RectF(0f, 0f, view.width.toFloat(), view.height.toFloat()),
                floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom), android.graphics.Path.Direction.CW,
            )
            outline.setPath(path)
        }
    }

    private fun resolve(): Contract {
        val adapterType = ADAPTER.toClass()
        val content = CONTENT.toClass()
        val itemType = "$CONTENT\$Item".toClass()
        val toggleType = "$CONTENT\$ToggleItem".toClass()
        val selectableType = "$CONTENT\$SelectableItem".toClass()
        val dividerType = "$CONTENT\$TextDividerItem".toClass()
        val callbackType = "$CONTENT\$Callback".toClass()
        check(callbackType.isAssignableFrom(adapterType))
        listOf(toggleType, selectableType, dividerType).forEach { check(itemType.isAssignableFrom(it)) }
        val callback = content.declaredFields.single { it.type == callbackType }.apply { isAccessible = true }
        val adapterItems = adapterType.declaredFields.single { it.type == content }.apply { isAccessible = true }
        val suffix = HostAccess.requireDeclaredMethod(content, "getSuffix", accessible = false)
        check(suffix.returnType == String::class.java)
        val updateItems = HostAccess.requireDeclaredMethod(adapterType, "updateItems", accessible = true)
        fun field(type: Class<*>, name: String, expected: Class<*>) =
            type.cachedDeclaredField(name, accessible = true).also { check(it.type == expected) { "$name type" } }
        val toggleTitle = field(toggleType, "title", CharSequence::class.java)
        val toggleSummary = field(toggleType, "summary", CharSequence::class.java)
        val toggleChecked = field(toggleType, "isChecked", Boolean::class.javaPrimitiveType!!)
        val selectableTitle = field(selectableType, "title", CharSequence::class.java)
        val selectableTag = field(selectableType, "tag", Any::class.java)
        val divider = dividerType.getDeclaredConstructor(CharSequence::class.java)
        val getType = HostAccess.requirePublicMethod(itemType, "getType", accessible = false)
        check(getType.returnType == Int::class.javaPrimitiveType)
        return Contract(
            adapterType, itemType, toggleType, selectableType, dividerType, divider, callback, adapterItems,
            suffix, updateItems, toggleTitle, toggleSummary, toggleChecked, selectableTitle, selectableTag, getType,
        )
    }

    private var kinds: Boolean? by generationState { null }

    /**
     * Item kinds are told apart by getType(); an allocated row must report a kind of its own. Run at
     * the first injection, never in onHook: allocating or invoking host items initializes host classes.
     */
    private fun kindsValid(c: Contract): Boolean = kinds ?: HookFailurePolicy.open(TAG, "check item kinds", false) {
        val toggle = c.getType.invoke(allocate(c.toggleType)) as Int
        toggle != c.getType.invoke(allocate(c.selectableType)) as Int &&
            toggle != c.getType.invoke(c.divider.newInstance("")) as Int
    }.also { kinds = it; if (!it) DebugLog.w(TAG, "item kinds overlap; 5G rows disabled") }

    /** `SubscriptionInfo.areUiccApplicationsEnabled()` is a SystemApi; a disabled SIM gets no row. */
    private val uiccEnabled: Method? by lazy {
        runCatching {
            HostAccess.requirePublicMethod(android.telephony.SubscriptionInfo::class.java, "areUiccApplicationsEnabled", accessible = false)
                .takeIf { it.returnType == Boolean::class.javaPrimitiveType }
        }.getOrNull()
    }

    private val unsafe: sun.misc.Unsafe by lazy {
        sun.misc.Unsafe::class.java.cachedDeclaredField("theUnsafe", accessible = true).get(null) as sun.misc.Unsafe
    }

    @Suppress("DEPRECATION") // ToggleItem has no constructor on this host; ART's Unsafe is the allocator.
    private fun allocate(type: Class<*>): Any = unsafe.allocateInstance(type)

    private fun injectRows(c: Contract, content: Any, args: Array<Any?>) {
        // The suffix is set synchronously and kept; the callback is posted on open and cleared on
        // hide, so items refreshed while the page is closed arrive with a null callback. Missing
        // them there left a native list for the next open's expand animation to show first.
        if (c.suffix.invoke(content) != SUFFIX) return
        val adapter = c.callback.get(content)
        if (adapter != null && !c.adapterType.isInstance(adapter)) return
        adapter?.let(adapters::add)
        val context = (content as? View)?.context ?: return
        rows.removeAll { it.first.get() == null }
        if (retired || !settingEnabled || !bindGuarded) return
        ensureObservers(context)
        val items = args[0] as? Array<*> ?: return
        if (items.isEmpty()) return
        val tel = telephony ?: return
        if (HostContext.appContextOrNull == null || !kindsValid(c)) return
        if (!tel.capable) return
        val text = labels(context) ?: return
        val toggles = fiveGRows(c, context, tel, text, items)
        if (toggles.isEmpty()) return

        val result = ArrayList<Any?>(items.size + toggles.size + 1)
        val dividerIndex = items.indexOfFirst { c.dividerType.isInstance(it) }
        if (dividerIndex >= 0) {
            result.addAll(items.toList().subList(0, dividerIndex + 1))
            result.addAll(toggles)
            result.addAll(items.toList().subList(dividerIndex + 1, items.size))
        } else {
            result.addAll(items)
            result.add(c.divider.newInstance(text.otherSettings))
            result.addAll(toggles)
        }
        DebugLog.d(TAG) { "injected 5G rows=${toggles.size} divider=${dividerIndex >= 0}" }
        val array = java.lang.reflect.Array.newInstance(c.itemType, result.size)
        result.forEachIndexed { index, item -> java.lang.reflect.Array.set(array, index, item) }
        args[0] = array
    }

    // Runs with SystemUI's manifest-granted READ_PHONE_STATE, not the module app identity.
    @SuppressLint("MissingPermission")
    private fun fiveGRows(c: Contract, context: Context, tel: Telephony, text: Labels, items: Array<*>): List<Any> {
        val resolver = context.contentResolver
        if (Settings.Global.getInt(resolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1) return emptyList()
        val subscriptions = context.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
        val dataSlot = SubscriptionManager.getSlotIndex(SubscriptionManager.getDefaultDataSubscriptionId())
        val built = items.filter { c.selectableType.isInstance(it) }.mapNotNull { sim ->
            val slot = c.selectableTag.get(sim) as? Int ?: return@mapNotNull null
            if (Settings.Global.getInt(resolver, "fiveg_switch_visible$slot", 0) != 1) return@mapNotNull null
            if (slot != dataSlot && !tel.dualNr) return@mapNotNull null
            val info = subscriptions.getActiveSubscriptionInfoForSimSlotIndex(slot) ?: return@mapNotNull null
            if (uiccEnabled?.invoke(info) == false) return@mapNotNull null
            val carrier = c.selectableTitle.get(sim)?.toString().orEmpty()
            slot to allocate(c.toggleType).also { row ->
                c.toggleTitle.set(row, String.format(text.simTitle, (slot + 1).toString(), carrier))
                c.toggleSummary.set(row, text.switchTitle)
                c.toggleChecked.setBoolean(row, tel.enabled(slot))
            }
        }.sortedBy { it.first }
        // Earlier rows stay registered while reachable: a holder bound before a refresh keeps reporting
        // its old instance until rebound. Slots are physical, so the map stays valid.
        built.forEach { (slot, row) -> rows += WeakReference(row) to slot }
        return built.map { it.second }
    }

    /** True when the host's Smart dual SIM branch must not run for [item]. */
    private fun routeClick(c: Contract, item: Any?): Boolean {
        if (item == null || !c.toggleType.isInstance(item)) return false
        val slot = rows.firstOrNull { it.first.get() === item }?.second
        val checked = c.toggleChecked.getBoolean(item)
        if (binding > 0) {
            // Spurious report from a recycled holder: undo the listener's write and keep settings.
            if (slot == null && !settingEnabled) return false
            c.toggleChecked.setBoolean(item, !checked)
            DebugLog.d(TAG) { "ignored toggle callback during bind slot=$slot" }
            return true
        }
        if (slot != null) {
            if (retired) { c.toggleChecked.setBoolean(item, !checked); return true }
            telephony?.set(checked, slot)
            DebugLog.i(TAG, "5G slot=$slot enabled=$checked")
            // The phone process may refuse; re-read the real state even when no setting changes.
            main.postDelayed({ refresh() }, REFRESH_AFTER_WRITE_MS)
            return true
        }
        // Without the host's own title nothing can be told apart: leave the native branch alone.
        val context = HostContext.appContextOrNull ?: return false
        val id = (labelIds ?: labelIds(context))?.smartDualSim ?: return false
        if (c.toggleTitle.get(item)?.toString() == context.resources.getString(id)) return false
        // A row injected by a retired generation or before the switch was turned off.
        c.toggleChecked.setBoolean(item, !checked)
        DebugLog.d(TAG) { "swallowed stale 5G row" }
        return true
    }

    private fun labelIds(context: Context): LabelIds? {
        labelIds?.let { return it }
        return HookFailurePolicy.open(TAG, "resolve labels", null) {
            fun id(res: android.content.res.Resources, pkg: String, name: String) =
                res.getIdentifier(name, "string", pkg).takeIf { it != 0 }
            val host = context.resources
            val phone = context.createPackageContext(PHONE, 0).resources
            LabelIds(
                otherSettings = id(host, context.packageName, "quick_settings_other_settings") ?: return@open null,
                smartDualSim = id(host, context.packageName, "quick_settings_intelligent_dual_sim_accelerate_title") ?: return@open null,
                switchTitle = id(phone, PHONE, "fiveg_switch_title") ?: return@open null,
                simTitle = id(phone, PHONE, "sim_fiveg_network_title") ?: return@open null,
            )
        }.also {
            if (it == null) DebugLog.w(TAG, "host or phone labels missing; 5G rows disabled")
            labelIds = it
        }
    }

    /** Current-locale strings; the phone package context is recreated so it follows the configuration. */
    private fun labels(context: Context): Labels? {
        val ids = labelIds(context) ?: return null
        return HookFailurePolicy.open(TAG, "load labels", null) {
            val phone = context.createPackageContext(PHONE, 0).resources
            Labels(context.resources.getString(ids.otherSettings), phone.getString(ids.switchTitle), phone.getString(ids.simTitle))
        }
    }

    private fun ensureObservers(context: Context) {
        if (observers.isNotEmpty() || retired) return
        val resolver = context.contentResolver
        observers = listOf("fiveg_user_enable", "dual_nr_enabled", "fiveg_switch_visible0", "fiveg_switch_visible1",
            "multi_sim_data_call", Settings.Global.AIRPLANE_MODE_ON).map { key ->
            generationObserver(resolver, Settings.Global.getUriFor(key), handler = main) { _, _ -> refresh() }
        }
    }

    /** Rebuilds living cellular detail pages through the host's own item builder. */
    private fun refresh() {
        val c = contract ?: return
        adapters.snapshot().forEach { adapter ->
            HookFailurePolicy.open(TAG, "refresh detail", Unit) {
                if (c.adapterItems.get(adapter) != null) c.updateItems.invoke(adapter)
            }
        }
    }

    fun refreshSettings() {
        Preferences.invalidateRuntimeReadCache()
        main.post { if (!retired) refresh() }
    }

    override fun saveHotReloadState(): Any? = adapters.snapshot()

    override fun restoreHotReloadState(state: Any?) {
        (state as? List<*>)?.forEach { adapters.add(it) }
        main.post { if (!retired) refresh() }
    }

    override fun onPrepareHotReload() {
        retired = true
        val c = contract ?: return
        val living = adapters.snapshot()
        if (living.isEmpty()) return
        // updateItems() only posts the rebuilt list; it lands after this generation's hooks are gone,
        // so it restores native rows when the replacement has no such feature. A replacement with it
        // re-injects in restoreHotReloadState() and swallows any stale row tapped in between.
        Handler(Looper.getMainLooper()).post {
            living.forEach { adapter ->
                HookFailurePolicy.open(TAG, "restore native rows", Unit) {
                    if (c.adapterItems.get(adapter) != null) c.updateItems.invoke(adapter)
                }
            }
        }
    }

    private inline fun guarded(operation: String, action: () -> Unit) = HookFailurePolicy.open(TAG, operation, Unit, action)
}
