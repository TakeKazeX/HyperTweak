package com.takekazex.hypertweak.hook.rules.securitycenter

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import android.app.Activity
import com.takekazex.hypertweak.hook.base.HostAccess
import java.util.WeakHashMap
import java.lang.ref.WeakReference
import android.content.Context
import android.content.Intent
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.core.view.get
import androidx.core.view.isEmpty
import androidx.core.view.size
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.CompatibleMethodResolver
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.logging.DebugLog
import java.util.Locale
import com.takekazex.hypertweak.util.platform.ResourceLookup

/**
 * Adds an overflow-menu entry to Security Center's app manager that opens Settings' AOSP "All apps"
 * list — SPA route `AllAppList`, served by `com.android.settings.spa.app.AllAppListPageProvider`.
 *
 * The hook is on miuix's `AppCompatActivity.onOptionsMenuViewAdded(Menu, Menu)` rather than on the
 * activity itself, because that is where the end menu is populated; the activity class is checked
 * inside so nothing else in Security Center picks up the entry.
 *
 * **Unverified off-device**: there is no `com.miui.securitycenter` artifact in the
 * reverse-engineering workspace, so every lookup is null-checked and the hooker fails silently.
 */
object AospAppManagerEntryHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingAospAppManagerEntry

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingAospAppManagerEntry by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_AOSP_APP_MANAGER_ENTRY, false)
    }

    private const val TAG = "AospAppManagerEntry"

    private const val APPCOMPAT_ACTIVITY = "miuix.appcompat.app.AppCompatActivity"
    private const val APP_MANAGER_ACTIVITY = "com.miui.appmanager.AppManagerMainActivity"

    /** miuix's own group id for the end menu; falls back to [Menu.NONE] when absent. */
    private const val END_MENU_GROUP_RES = "miuix_action_end_menu_group"

    /** Arbitrary, only has to be stable and not collide with Security Center's own ids. */
    private const val MENU_ITEM_ID = 0x48545F41

    /**
     * Title of the injected "All apps (AOSP)" overflow-menu item. It renders inside Security Center,
     * so it follows the device (system) locale rather than the module's app-language preference.
     */
    private fun allAppsTitle(): String =
        if (Locale.getDefault().language == "zh") "所有应用 (AOSP)" else "All apps (AOSP)"

    private val menus = generationMainResource(WeakHashMap<Menu, WeakReference<Activity>>()) { it.clear() }

    fun refreshSettings() = HostAccess.onMain {
        menus.entries.toList().forEach { (menu, reference) ->
            menu.removeItem(MENU_ITEM_ID)
            reference.get()?.takeIf { !it.isDestroyed }?.let { addEntry(it, menu) }
        }
    }

    override fun onPrepareHotReload() = HostAccess.onMain {
        menus.keys.toList().forEach { it.removeItem(MENU_ITEM_ID) }
    }

    override fun onHook() {
        val appCompat = APPCOMPAT_ACTIVITY.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, APPCOMPAT_ACTIVITY, "class not found")
            return
        }

        val method = CompatibleMethodResolver.find(
            appCompat,
            "onOptionsMenuViewAdded",
            parameterTypes = listOf(Menu::class.java, Menu::class.java)
        ) ?: run {
            DebugLog.hookSkipped(
                TAG,
                "$APPCOMPAT_ACTIVITY#onOptionsMenuViewAdded(Menu,Menu)",
                "method not found"
            )
            return
        }

        runCatching {
            // The method body is empty on this baseline, so ART inlines it away at the call site.
            // Deoptimizing the method alone is not enough; its only caller has to come back too.
            deoptimize(method)
            deoptimizeMenuViewCaller(appCompat)
            method.hook {
                after { param ->
                    HookFailurePolicy.open(TAG, "onOptionsMenuViewAdded", Unit) {
                        val activity = param.thisObject as? Activity ?: return@open
                        if (activity.javaClass.name != APP_MANAGER_ACTIVITY) return@open
                        val endMenu = param.args.getOrNull(1) as? Menu ?: return@open
                        addEntry(activity, endMenu)
                    }
                }
            }
        }.onFailure {
            DebugLog.hookFailed(TAG, "$APPCOMPAT_ACTIVITY#onOptionsMenuViewAdded(Menu,Menu)", it)
        }
    }

    /**
     * `AppCompatActivity$Callback.onPanelViewAdded` is the only caller. It is resolved by looking
     * for the signature among the declared inner classes rather than by name, so an obfuscated or
     * renamed callback class still matches.
     */
    private fun deoptimizeMenuViewCaller(appCompat: Class<*>) {
        val caller = appCompat.declaredClasses.firstNotNullOfOrNull { inner ->
            CompatibleMethodResolver.find(
                inner,
                "onPanelViewAdded",
                parameterTypes = listOf(
                    Int::class.javaPrimitiveType!!,
                    View::class.java,
                    Menu::class.java,
                    Menu::class.java
                )
            )
        }
        if (caller == null) {
            DebugLog.w(TAG, "could not resolve onPanelViewAdded; the menu hook may never fire")
            return
        }
        deoptimize(caller)
    }

    private fun addEntry(activity: Activity, menu: Menu) {
        menus[menu] = WeakReference(activity)
        if (!settingAospAppManagerEntry) {
            menu.removeItem(MENU_ITEM_ID)
            return
        }
        // An empty end menu means miuix has not populated it yet; adding now would be replaced.
        if (menu.isEmpty() || hasEntry(menu)) return

        menu.add(endMenuGroupId(activity), MENU_ITEM_ID, Menu.NONE, allAppsTitle()).apply {
            setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
            setOnMenuItemClickListener {
                runCatching { activity.startActivity(createAllAppsIntent()) }
                    .onFailure { DebugLog.w(TAG, "failed to open the AOSP app list", it) }
                true
            }
        }
    }

    private fun hasEntry(menu: Menu): Boolean = (0 until menu.size).any { index ->
        val item = menu[index]
        item.itemId == MENU_ITEM_ID || item.title?.toString() == allAppsTitle()
    }

    private fun endMenuGroupId(context: Context): Int = runCatching {
        ResourceLookup.identifier(context.resources, END_MENU_GROUP_RES, "id", context.packageName)
    }.getOrNull()?.takeIf { it != 0 } ?: Menu.NONE

    private fun createAllAppsIntent(): Intent = Intent(Intent.ACTION_MAIN).apply {
        setClassName("com.android.settings", "com.android.settings.spa.SpaActivity")
        putExtra("spaActivityDestination", "AllAppList")
        putExtra("sessionSource", "browse")
    }
}
