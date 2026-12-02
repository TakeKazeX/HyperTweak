package com.takekazex.hypertweak.hook.rules.systemui.island

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.TextView
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.DynamicHooker
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.rules.systemui.island.template.IslandLayoutInvalidation
import com.takekazex.hypertweak.util.logging.DebugLog
import java.io.File
import java.lang.reflect.Field
import java.util.WeakHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Uses the font resource and axes declared by the native narrowFont renderer. */
class IslandTimeFontHooker : DynamicHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingIslandNarrowTimeFont

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingIslandNarrowTimeFont by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_ISLAND_NARROW_TIME_FONT, false)
    }

    private data class Font(val typeface: Typeface?, val variation: String?) {
        fun matches(view: TextView) = typeface === view.typeface && variation == view.fontVariationSettings
        fun restore(view: TextView) {
            view.typeface = typeface
            view.fontVariationSettings = variation
        }
    }
    private data class Lease(val original: Font, val applied: Font)
    private data class Slot(val field: Field, val numeric: Boolean)
    private val main = Handler(Looper.getMainLooper())
    private val holders = WeakHashMap<Any, Boolean>()
    private val islandOwners = WeakHashMap<Any, Boolean>()
    private var discover: ((List<Any>) -> List<Any>)? = null
    private val narrowGlyphs = WeakHashMap<TextView, Boolean>()
    private val leases = WeakHashMap<TextView, Lease>()
    /** Last native text budget per holder; a font swap re-runs the holder's own width pass with it. */
    private val budgets = WeakHashMap<Any, Int>()
    @Volatile private var retiring = false
    private var update: ((Any) -> Boolean)? = null
    private var reflow: ((Collection<Any>) -> Unit)? = null

    fun snapshotHolders(): List<Any> = synchronized(holders) { holders.keys.toList() }
    fun restoreHolders(values: List<Any>) {
        synchronized(holders) { values.forEach { holders[it] = true } }
        refreshSettings()
    }
    fun restoreIslandOwners(values: List<Any>) {
        synchronized(islandOwners) { values.forEach { islandOwners[it] = true } }
        refreshSettings()
    }
    private val refresh = Runnable {
        if (!retiring) {
            HookFailurePolicy.open(TAG, "recover existing timer holders", Unit) {
                val owners = synchronized(islandOwners) { islandOwners.keys.toList() }
                val existing = discover?.invoke(owners).orEmpty()
                synchronized(holders) { existing.forEach { holders[it] = true } }
            }
            val existing = snapshotHolders()
            val changed = existing.filter { holder ->
                HookFailurePolicy.open(TAG, "refresh timer font", false) { update?.invoke(holder) == true }
            }
            HookFailurePolicy.open(TAG, "re-measure timer islands", Unit) { reflow?.invoke(changed) }
            DebugLog.i(TAG, "settings applied enabled=${settingIslandNarrowTimeFont} holders=${existing.size} " +
                "changed=${changed.size} narrowViews=${leases.size}")
        }
    }
    fun refreshSettings() {
        main.removeCallbacks(refresh)
        if (!retiring) main.post(refresh)
    }

    override fun onHook() {
        retiring = false // A switch re-enable reuses this object after retirement.
        val base = "miui.systemui.dynamicisland.module.BaseIslandModuleViewHolder".toClassOrNull() ?: run { DebugLog.hookSkipped("IslandTimeFontHooker", "miui.systemui.dynamicisland.module.BaseIslandModuleViewHolder", "not found on host"); return }
        val template = classLoader.loadClass("miui.systemui.dynamicisland.model.IslandTemplate")
        val data = classLoader.loadClass("com.android.systemui.plugins.miui.dynamicisland.DynamicIslandData")
        val currentData = HostAccess.requirePublicMethod(base, "getDynamicIslandData", accessible = false)
        check(currentData.returnType == data)
        val extras = HostAccess.requirePublicMethod(data, "getExtras", accessible = false)
        check(extras.returnType == Bundle::class.java)
        val fixedFont = HostAccess.requireDeclaredMethod(base, "setFixedFont", TextView::class.java, accessible = false)
        val source = IslandCondensedFontSource.resolve(File("/product/etc/mi_fonts_customization.xml"), File("/product/fonts"))
        val narrow = requireNotNull(Typeface.Builder(source)
            .setFontVariationSettings(IslandCondensedFontSource.AXES).build()) { "native condensed font could not load" }
        DebugLog.i(TAG, "native font source=$source axes=${IslandCondensedFontSource.AXES} namedFamilyFallsBack=${Typeface.create(IslandCondensedFontSource.FAMILY, Typeface.NORMAL) == Typeface.DEFAULT}")
        // These named Kotlin model/holder APIs are checked as a complete typed contract.
        // Numeric holders also cover blank chronometers before their first tick and paused digits.
        val slots = listOf(
            "IslandSameWidthDigitViewHolder" to mapOf("sameWidthDigit" to true, "title" to true),
            "IslandFixedWidthDigitViewHolder" to mapOf("fixedWidthDigit" to true),
            "IslandIconFixedWidthTextHolder" to mapOf("title" to false),
            "IslandTextViewHolder" to mapOf("title" to false, "frontTitle" to false, "content" to false),
            "IslandRightTextViewHolder" to mapOf("title" to false, "frontTitle" to false, "content" to false),
            "IslandTextOverIconHolder" to mapOf("title" to false)
        ).associate { (name, fields) ->
            val owner = classLoader.loadClass("miui.systemui.dynamicisland.module.$name")
            check(base.isAssignableFrom(owner))
            owner to fields.map { (field, numeric) ->
                Slot(HostAccess.requireDeclaredField(owner, field, accessible = true).apply {
                    isAccessible = true
                    check(TextView::class.java.isAssignableFrom(type))
                }, numeric)
            }
        }
        // Hot reload does not rerun bind on an already visible island. Recover those holders
        // from the native factory's four builder maps, including its fake measurement views.
        val coordinator = classLoader.loadClass("miui.systemui.dynamicisland.event.DynamicIslandEventCoordinator")
        val getWindow = HostAccess.requirePublicMethod(coordinator, "getWindowView", accessible = false)
        val getContents = HostAccess.requirePublicMethod(getWindow.returnType, "getContentViews", accessible = false)
        val content = classLoader.loadClass("miui.systemui.dynamicisland.window.content.DynamicIslandBaseContentView")
        val getController = HostAccess.requirePublicMethod(content, "getController", accessible = false)
        val getFactory = HostAccess.requirePublicMethod(getController.returnType, "getIslandTemplateFactory", accessible = false)
        val factory = classLoader.loadClass("miui.systemui.dynamicisland.template.IslandTemplateFactory")
        check(getFactory.returnType == factory)
        val builder = classLoader.loadClass("miui.systemui.dynamicisland.template.IslandTemplateBuilder")
        val adapter = classLoader.loadClass("miui.systemui.dynamicisland.module.IslandModuleViewHolderAdapter")
        val builders = listOf("bigIslandBuilderMap", "smallIslandBuilderMap", "fakeBigIslandBuilderMap", "fakeSmallIslandBuilderMap")
            .map { name -> HostAccess.requireDeclaredField(factory, name, accessible = true).apply {
                isAccessible = true
                check(Map::class.java.isAssignableFrom(type))
            } }
        val getAdapter = builder.declaredFields.single { it.type == adapter }.apply { isAccessible = true }
        val nativeHolders = HostAccess.requireDeclaredField(adapter, "holders", accessible = true).apply {
            isAccessible = true
            check(Map::class.java.isAssignableFrom(type))
        }
        discover = { owners ->
            val factories = owners.filter(coordinator::isInstance).flatMap { owner ->
                val window = getWindow.invoke(owner)
                (getContents.invoke(window) as? List<*>)?.filterNotNull().orEmpty()
            }.filter(content::isInstance).mapNotNull { view ->
                getController.invoke(view)?.let { getFactory.invoke(it) }
            }.distinct()
            factories.flatMap { owner ->
                builders.flatMap { field ->
                    (field.get(owner) as? Map<*, *>)?.values?.toList().orEmpty()
                }.filter(builder::isInstance).flatMap { item ->
                    val moduleAdapter = getAdapter.get(item)
                    (nativeHolders.get(moduleAdapter) as? Map<*, *>)?.values?.filterNotNull().orEmpty()
                }
            }.filter { it.javaClass in slots }.distinct()
        }
        val binds = slots.keys.map { HostAccess.requireDeclaredMethod(it, "bind", template, data, accessible = false) }
        fun holderSlots(holder: Any) = slots[holder.javaClass].orEmpty()
        /** Returns whether the view's font changed, which invalidates the host's width budget. */
        fun apply(holder: Any, view: TextView, slot: Slot): Boolean {
            val packageName = (currentData.invoke(holder)?.let { extras.invoke(it) } as? Bundle)
                ?.getString("miui.pkg.name")
            if (retiring || !settingIslandNarrowTimeFont ||
                !IslandTimeFontPolicy.eligible(packageName, slot.numeric, view.text)) {
                return release(view)
            }
            val previous = leases[view]
            if (previous?.applied?.matches(view) == true) return false
            leases.remove(view)
            val original = Font(view.typeface, view.fontVariationSettings)
            try {
                val textSize = view.textSize
                view.typeface = narrow
                check(view.setFontVariationSettings(IslandCondensedFontSource.AXES)) { "native condensed axes rejected" }
                check(view.textSize == textSize) { "timer font changed text size" }
                leases[view] = Lease(original, Font(view.typeface, view.fontVariationSettings))
                if (narrowGlyphs[view] != true) {
                    refreshGlyphs(view)
                    narrowGlyphs[view] = true
                    DebugLog.d(TAG, "glyphs rebound widget=${view.javaClass.name} textSize=$textSize axes=${view.fontVariationSettings}")
                }
                IslandLayoutInvalidation.request(view)
                return true
            } catch (failure: Throwable) {
                leases.remove(view)
                narrowGlyphs.remove(view)
                original.restore(view)
                throw failure
            }
        }
        fun applyHolder(holder: Any): Boolean = holderSlots(holder).map { slot ->
            (slot.field.get(holder) as? TextView)?.let { apply(holder, it, slot) } == true
        }.any { it }
        // The holder sizes its text views from the font current at its last updateWidth, and the
        // island areas are measured from those sizes. A font swap outside that pass re-runs the
        // holder's own pass with its last budget, then the island's own measurement.
        val holderView = HostAccess.requirePublicMethod(base, "getView", accessible = false)
        val holderWidth = HostAccess.requireDeclaredMethod(base, "updateWidth", Int::class.javaPrimitiveType!!, accessible = false)
        // Virtual: the content view re-measures both areas, runs its helper and applies the layout.
        val islandView = content
        val measureIsland = HostAccess.requirePublicMethod(content, "calculateBigIslandWidth", accessible = false)
        fun remeasure(holders: Collection<Any>) {
            if (holders.isEmpty()) return
            val islands = LinkedHashSet<Any>()
            holders.forEach { holder ->
                HookFailurePolicy.open(TAG, "re-run timer holder width", Unit) {
                    budgets[holder]?.let { holderWidth.invoke(holder, it) }
                    var parent = (holderView.invoke(holder) as? android.view.View)?.parent
                    while (parent != null && !islandView.isInstance(parent)) parent = parent.parent
                    parent?.let(islands::add)
                }
            }
            islands.forEach { island ->
                HookFailurePolicy.open(TAG, "re-measure timer island", Unit) { measureIsland.invoke(island) }
            }
            DebugLog.d(TAG, "timer font changed; holders=${holders.size} islands=${islands.size} re-measured")
        }
        update = ::applyHolder
        reflow = ::remeasure
        // Native updateWidth reapplies FIXED_FONT before measuring. Override at that boundary,
        // so its measurement uses the same font as the real/fake rendered timer.
        deoptimize(fixedFont)
        fixedFont.hook {
            before { param ->
                if (Looper.myLooper() == main.looper) HookFailurePolicy.open(TAG, "release fixed font", Unit) {
                    (param.args.firstOrNull() as? TextView)?.let { release(it, resetGlyphs = false) }
                }
            }
            after { param ->
                if (retiring || Looper.myLooper() != main.looper) return@after
                HookFailurePolicy.open(TAG, "native timer font", Unit) {
                    val view = param.args.firstOrNull() as? TextView ?: return@open
                    val slot = holderSlots(param.thisObject).singleOrNull { it.field.get(param.thisObject) === view }
                        ?: return@open
                    apply(param.thisObject, view, slot)
                }
            }
        }
        binds.forEach { bind ->
            deoptimize(bind)
            bind.hook {
                before { param ->
                    if (Looper.myLooper() != main.looper) return@before
                    HookFailurePolicy.open(TAG, "release previous timer font", Unit) {
                        holderSlots(param.thisObject).forEach { slot ->
                            (slot.field.get(param.thisObject) as? TextView)?.let { release(it, resetGlyphs = false) }
                        }
                    }
                }
                after { param ->
                    if (retiring) return@after
                    val holder = param.thisObject
                    synchronized(holders) { holders[holder] = true }
                    val action = Runnable {
                        if (!retiring) HookFailurePolicy.open(TAG, "bind timer font", Unit) { applyHolder(holder) }
                    }
                    if (Looper.myLooper() == main.looper) action.run() else main.post(action)
                }
            }
        }
        slots.keys.forEach { owner ->
            owner.declaredMethods.filter { it.name == "updatePartial" || it.name == "updateWidth" }
                .forEach { method ->
                    deoptimize(method)
                    if (method.name == "updatePartial") method.hook {
                        after { param ->
                            if (!retiring && Looper.myLooper() == main.looper) {
                                HookFailurePolicy.open(TAG, "update timer font", Unit) {
                                    // New text can change eligibility; the host does not re-measure for it.
                                    if (applyHolder(param.thisObject)) remeasure(listOf(param.thisObject))
                                }
                            }
                        }
                    } else if (method.parameterTypes.toList() == listOf(Int::class.javaPrimitiveType)) method.hook {
                        before { param ->
                            if (Looper.myLooper() == main.looper) (param.args[0] as? Int)?.let { budgets[param.thisObject] = it }
                        }
                    }
                }
        }
        DebugLog.hookRegistered(TAG, "native Clock/Recorder condensed timer digits")
    }

    private fun refreshGlyphs(view: TextView) {
        // Native setText clears effect-span paints/bitmaps even when the content is unchanged.
        // Keep the timer's base, running state, value, colors and animation-enable flag intact.
        view.text = view.text
        view.invalidate()
    }

    private fun release(view: TextView, resetGlyphs: Boolean = true): Boolean {
        val lease = leases.remove(view)
        val restored = lease?.applied?.matches(view) == true
        if (restored) {
            lease.original.restore(view)
            IslandLayoutInvalidation.request(view)
        }
        if (resetGlyphs && narrowGlyphs.remove(view) == true) refreshGlyphs(view)
        return restored
    }

    override fun saveHotReloadState(): Any = listOf(snapshotHolders(),
        synchronized(islandOwners) { islandOwners.keys.toList() }, HashMap(budgets))
    override fun restoreHotReloadState(state: Any?) {
        val values = state as? List<*> ?: return
        restoreHolders((values.getOrNull(0) as? List<*>)?.filterNotNull().orEmpty())
        restoreIslandOwners((values.getOrNull(1) as? List<*>)?.filterNotNull().orEmpty())
        (values.getOrNull(2) as? Map<*, *>)?.forEach { (holder, width) ->
            if (holder != null && width is Int) budgets[holder] = width
        }
    }

    override fun onPrepareHotReload() {
        retiring = true
        main.removeCallbacksAndMessages(null)
        val cleanup = Runnable {
            (leases.keys.toList() + narrowGlyphs.keys.toList()).distinct().forEach { release(it) }
            synchronized(holders) { holders.clear() }
            synchronized(islandOwners) { islandOwners.clear() }
            discover = null
            update = null
            reflow = null
            budgets.clear()
        }
        if (Looper.myLooper() == main.looper) cleanup.run() else {
            val done = CountDownLatch(1)
            main.post { try { cleanup.run() } finally { done.countDown() } }
            check(done.await(5, TimeUnit.SECONDS)) { "island timer font restoration timed out" }
        }
    }

    private companion object { const val TAG = "IslandTimeFont" }
}
