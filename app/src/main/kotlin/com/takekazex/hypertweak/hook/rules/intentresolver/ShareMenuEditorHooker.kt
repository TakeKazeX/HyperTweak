package com.takekazex.hypertweak.hook.rules.intentresolver

import com.takekazex.hypertweak.hook.base.InstallPolicy
import android.content.pm.ResolveInfo
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.DynamicHooker
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.settings.contract.ShareMenuLists
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * User-edited share menu (ChooserActivity, `:chooser`) and Open with (ResolverActivity, main process).
 *
 * - Hide: both menus drop components through AOSP `isComponentFiltered`, which
 *   `filterIneligibleActivities` asks for every resolved activity before ranking. Counts, the
 *   grouped “查看全部” gate and MIUI's recommendation all see the filtered list.
 * - Pin: the share menu reorders MIUI's grouped tiles after `UpdateListTask.onPostExecute` has
 *   applied its own app placements; Open with reorders `mDisplayList` before MIUI's
 *   `onListRebuilt` reads it.
 * - Recommendation card: before `onListRebuilt`, every entry its China-build branch could lift
 *   into the card is set aside and put back at its index afterwards, so the card never fills.
 *
 * Edits apply the next time a menu opens; an open menu keeps the list it was built with.
 */
object ShareMenuEditorHooker : DynamicHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingShareHidden.isNotEmpty() || settingSharePinned.isNotEmpty() || settingOpenWithHidden.isNotEmpty() || settingOpenWithPinned.isNotEmpty() || settingHideRecommend

    private val settingShareHidden by hookSetting(emptySet<String>()) {
        ShareMenuLists.decode(Preferences.getString(PlatformSettingsKeys.KEY_SHARE_MENU_HIDDEN, "")).toHashSet()
    }
    private val settingSharePinned by hookSetting(emptyList<String>()) {
        ShareMenuLists.decode(Preferences.getString(PlatformSettingsKeys.KEY_SHARE_MENU_PINNED, ""))
    }
    private val settingOpenWithHidden by hookSetting(emptySet<String>()) {
        ShareMenuLists.decode(Preferences.getString(PlatformSettingsKeys.KEY_OPEN_WITH_HIDDEN, "")).toHashSet()
    }
    private val settingOpenWithPinned by hookSetting(emptyList<String>()) {
        ShareMenuLists.decode(Preferences.getString(PlatformSettingsKeys.KEY_OPEN_WITH_PINNED, ""))
    }
    private val settingHideRecommend by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_OPEN_WITH_HIDE_RECOMMEND, false)
    }

    private const val TAG = "ShareMenuEditor"
    private const val PACKAGE = "com.android.intentresolver"
    /** Packages the China-build `onListRebuilt` branch compares by name before lifting one into its card. */
    private val RECOMMEND_PACKAGES = setOf("com.miui.video", "cn.wps.moffice_eng.xiaomi.lite")
    private const val RECOMMEND_METADATA_KEY = "mi_appchooser_reommended_enabled_key"

    @Volatile
    private var retired = false
    init { generationCleanup { retired = true } }

    private class ItemAccess(
        val resolveInfo: Field,
        val multiType: Class<*>,
        val multiTargets: Field,
    ) {
        fun keys(item: Any?): List<String> {
            if (item == null) return emptyList()
            if (multiType.isInstance(item)) {
                return (multiTargets.get(item) as? List<*>).orEmpty().flatMap(::keys)
            }
            val info = (resolveInfo.get(item) as? ResolveInfo)?.activityInfo ?: return emptyList()
            return listOf("${info.packageName}/${info.name}")
        }
    }

    override fun onHook() {
        if (hookParam.packageName != PACKAGE || hookParam.processName !in setOf(PACKAGE, "$PACKAGE:chooser")) return
        retired = false
        val items = HookFailurePolicy.open<ItemAccess?>(TAG, "resolve target item contract", null) {
            val display = "$PACKAGE.chooser.DisplayResolveInfo".toClassOrNull() ?: return@open null
            val multi = "$PACKAGE.chooser.MultiDisplayResolveInfo".toClassOrNull() ?: return@open null
            check(display.isAssignableFrom(multi))
            val resolveInfo = HostAccess.requireDeclaredField(display, "mResolveInfo", accessible = true)
            check(resolveInfo.type == ResolveInfo::class.java)
            val targets = HostAccess.requireDeclaredField(multi, "mTargetInfos", accessible = true)
            check(List::class.java.isAssignableFrom(targets.type))
            ItemAccess(resolveInfo, multi, targets)
        } ?: run {
            DebugLog.hookSkipped(TAG, "share menu editor", "target item contract unavailable")
            return
        }
        hookFilter()
        hookChooserOrder(items)
        hookResolverList(items)
    }

    /** Both controllers answer `isComponentFiltered`; the chooser's override reads only the caller's extra. */
    private fun hookFilter() {
        val installed = HookFailurePolicy.open(TAG, "resolve component filter", false) {
            val base = "$PACKAGE.ResolverListController".toClassOrNull() ?: return@open false
            val chooser = "$PACKAGE.ChooserListController".toClassOrNull() ?: return@open false
            check(base.isAssignableFrom(chooser))
            val componentName = android.content.ComponentName::class.java
            val baseFilter = HostAccess.requireDeclaredMethod(base, "isComponentFiltered", componentName, accessible = true)
            val chooserFilter = HostAccess.requireDeclaredMethod(chooser, "isComponentFiltered", componentName, accessible = true)
            check(baseFilter.returnType == Boolean::class.javaPrimitiveType && chooserFilter.returnType == Boolean::class.javaPrimitiveType)
            val caller = HostAccess.requireDeclaredMethod(base, "filterIneligibleActivities", List::class.java, Boolean::class.javaPrimitiveType, accessible = true)
            // The filter body is a few instructions; keep its only caller interpreted so ART cannot
            // inline the original answer past the hook.
            deoptimize(caller)
            listOf(baseFilter to false, chooserFilter to true).forEach { (method, share) ->
                method.hook {
                    after { param ->
                        HookFailurePolicy.open(TAG, "component filter", Unit) {
                            if (retired || param.result == true) return@open
                            // The base method also runs for a chooser that calls super; the
                            // receiver, not the declaring class, says which menu asks.
                            val isShare = share || chooser.isInstance(param.thisObject)
                            val hidden = if (isShare) settingShareHidden else settingOpenWithHidden
                            if (hidden.isEmpty()) return@open
                            val component = param.args[0] as? android.content.ComponentName ?: return@open
                            if (component.flattenToString() in hidden) param.result = true
                        }
                    }
                }
            }
            true
        }
        if (installed) DebugLog.hookRegistered(TAG, "component filter")
        else DebugLog.hookSkipped(TAG, "hide menu entries", "component filter contract unavailable")
    }

    /** MIUI groups the share targets into tiles and moves a few of its apps; pins apply after that. */
    private fun hookChooserOrder(items: ItemAccess) {
        val installed = HookFailurePolicy.open(TAG, "resolve grouped tile order", false) {
            val task = "$PACKAGE.adapter.MiuiChooserGridAdapter\$UpdateListTask".toClassOrNull() ?: return@open false
            val grid = "$PACKAGE.grid.ChooserGridAdapter".toClassOrNull() ?: return@open false
            val post = HostAccess.requireDeclaredMethod(task, "onPostExecute", Any::class.java, accessible = true)
            val grouped = HostAccess.requireDeclaredField(task, "mGroupedTargets", accessible = true)
            val gridRef = HostAccess.requireDeclaredField(task, "mChooserGridAdapter", accessible = true)
            check(grouped.type == WeakReference::class.java && gridRef.type == WeakReference::class.java)
            val notify = HostAccess.requireDeclaredMethod(grid, "notifyDataSetChangedSafely", accessible = true)
            post.hook {
                after { param ->
                    HookFailurePolicy.open(TAG, "pin share tiles", Unit) {
                        if (retired) return@open
                        val pinned = settingSharePinned
                        if (pinned.isEmpty()) return@open
                        @Suppress("UNCHECKED_CAST")
                        val tiles = (grouped.get(param.thisObject) as? WeakReference<*>)?.get() as? MutableList<Any?> ?: return@open
                        val ordered = ShareMenuLists.pinnedOrder(tiles.toList(), pinned, items::keys) ?: return@open
                        tiles.clear()
                        tiles.addAll(ordered)
                        val adapter = (gridRef.get(param.thisObject) as? WeakReference<*>)?.get()
                        if (grid.isInstance(adapter)) notify.invoke(adapter)
                    }
                }
            }
            true
        }
        if (installed) DebugLog.hookRegistered(TAG, "grouped tile order")
        else DebugLog.hookSkipped(TAG, "pin share targets", "grouped tile contract unavailable")
    }

    /** Open with: pins and the recommendation card both act on the list MIUI is about to read. */
    private fun hookResolverList(items: ItemAccess) {
        val installed = HookFailurePolicy.open(TAG, "resolve resolver list", false) {
            val impl = "$PACKAGE.adapter.MiuiResolverAdapterImpl".toClassOrNull() ?: return@open false
            val listAdapter = "$PACKAGE.ResolverListAdapter".toClassOrNull() ?: return@open false
            val rebuilt = HostAccess.requireDeclaredMethod(impl, "onListRebuilt", listAdapter, accessible = true)
            check(rebuilt.returnType == Void.TYPE)
            val displayList = HostAccess.requireDeclaredField(listAdapter, "mDisplayList", accessible = true)
            check(List::class.java.isAssignableFrom(displayList.type))
            val rowAdapter = HostAccess.requireDeclaredField(impl, "mAppResolveRowAdapter", accessible = true)
            val recycler = "androidx.recyclerview.widget.RecyclerView\$Adapter".toClassOrNull() ?: return@open false
            check(recycler.isAssignableFrom(rowAdapter.type))
            val notify = HostAccess.requireDeclaredMethod(recycler, "notifyDataSetChanged", accessible = true)
            rebuilt.hook {
                intercept { chain ->
                    val held = HookFailurePolicy.open<List<Pair<Int, Any?>>?>(TAG, "prepare resolver list", null) {
                        if (retired) return@open null
                        @Suppress("UNCHECKED_CAST")
                        val list = displayList.get(chain.args[0]) as? MutableList<Any?> ?: return@open null
                        ShareMenuLists.pinnedOrder(list.toList(), settingOpenWithPinned, items::keys)?.let {
                            list.clear()
                            list.addAll(it)
                        }
                        if (settingHideRecommend) setAsideRecommendable(list, items) else null
                    }
                    val result = chain.proceed()
                    if (!held.isNullOrEmpty()) {
                        HookFailurePolicy.open(TAG, "restore resolver list", Unit) {
                            @Suppress("UNCHECKED_CAST")
                            val list = displayList.get(chain.args[0]) as? MutableList<Any?> ?: return@open
                            held.forEach { (index, item) -> list.add(index.coerceAtMost(list.size), item) }
                            rowAdapter.get(chain.thisObject)?.let { notify.invoke(it) }
                        }
                    }
                    result
                }
            }
            true
        }
        if (installed) DebugLog.hookRegistered(TAG, "resolver list")
        else DebugLog.hookSkipped(TAG, "edit Open with", "resolver list contract unavailable")
    }

    /**
     * Removes every entry MIUI could lift into the card (a superset is harmless: each goes back at
     * its own index) and returns them in ascending index order for reinsertion.
     */
    private fun setAsideRecommendable(list: MutableList<Any?>, items: ItemAccess): List<Pair<Int, Any?>> {
        val held = ArrayList<Pair<Int, Any?>>()
        for (index in list.indices.reversed()) {
            val item = list[index]
            if (items.multiType.isInstance(item)) continue
            val info = (items.resolveInfo.get(item) as? ResolveInfo)?.activityInfo ?: continue
            if (info.packageName in RECOMMEND_PACKAGES || info.metaData?.getString(RECOMMEND_METADATA_KEY) != null) {
                held += index to list.removeAt(index)
            }
        }
        return held.asReversed()
    }

    override fun onPrepareHotReload() {
        retired = true
    }
}
