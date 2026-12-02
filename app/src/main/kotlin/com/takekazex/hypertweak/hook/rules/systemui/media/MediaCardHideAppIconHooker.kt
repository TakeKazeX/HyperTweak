package com.takekazex.hypertweak.hook.rules.systemui.media

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

import android.view.View
import android.view.ViewGroup
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Field
import java.util.WeakHashMap
import androidx.core.view.isGone
import com.takekazex.hypertweak.util.platform.ResourceLookup

/**
 * Hides the source-app icon overlay on the media cards (封面隐藏来源应用图标), OS4 SystemUI.
 *
 * The notification-shade media card (`miui_media_session.xml`) stacks a 24dp `CachingIconView`
 * (`@id/icon`, the playing app's launcher icon) on the top-left corner of the album cover, and
 * the island media card (`miui_media_session_island`) mirrors the same layout. The icon is
 * written by the flip-animation callback (`MiuiMediaViewControllerImpl$startFlipAnimation$1` /
 * `MiuiIslandMediaViewBinderImpl$startFlipAnimation$1` via `holder.appIcon.setImageDrawable`),
 * and no code ever restores the view to VISIBLE, so hiding it once per attach is permanent for
 * that holder instance.
 *
 * Two independent render chains, each with its own holder and binder:
 * - shade card: `MiuiMediaViewControllerImpl.attach(MiuiMediaViewHolder)`; hide
 *   `holder.appIcon`;
 * - island: `MiuiIslandMediaViewBinderImpl.attach(MiuiIslandMediaViewHolder,
 *   MiuiIslandMediaViewHolder)` (real + dummy holder); hide both `appIcon` views.
 *
 * Existing holders are recovered after replacement; retirement restores native visibility.
 */
object MediaCardHideAppIconHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingMediaCardHideAppIcon

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingMediaCardHideAppIcon by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_MEDIA_CARD_HIDE_APP_ICON, false)
    }

    init {
        hostRecovery(HostRecoveryPhase.WINDOWS) {
            recoverExistingViews(it.views)
        }
    }

    private const val TAG = "MediaCardHideAppIcon"
    private const val SHADE_VC =
        "com.android.systemui.statusbar.notification.mediacontrol.MiuiMediaViewControllerImpl"
    private const val SHADE_HOLDER =
        "com.android.systemui.statusbar.notification.mediacontrol.MiuiMediaViewHolder"
    private const val ISLAND_BINDER =
        "com.android.systemui.statusbar.notification.mediaisland.MiuiIslandMediaViewBinderImpl"
    private const val ISLAND_HOLDER =
        "com.android.systemui.statusbar.notification.mediaisland.MiuiIslandMediaViewHolder"

    private var shadeAppIconField: Field? by generationState { null }

    private var islandAppIconField: Field? by generationState { null }

    private val originals = generationMainResource(WeakHashMap<View, Int>()) { it.clear() }
    /** Every media app-icon overlay the hooks have seen, for a settings pass that re-applies. */
    private val knownViews: MutableSet<View> =
        java.util.Collections.newSetFromMap(WeakHashMap<View, Boolean>())
    private var enabled by generationState { false }

    override fun saveHotReloadState(): Any = HostAccess.onMain { originals.keys.toList() }
    override fun restoreHotReloadState(state: Any?) {
        HostAccess.onMain {
            if (enabled) (state as? List<*>)?.filterIsInstance<View>()?.forEach(::hideIcon)
        }
    }

    internal fun recoverExistingViews(views: List<View>) {
        views.filterIsInstance<ViewGroup>().forEach { root ->
            val name = runCatching { root.resources.getResourceEntryName(root.id) }.getOrNull()
            if (name != "mi_media_controls") return@forEach
            val id = ResourceLookup.identifier(root.resources, "icon", "id", "com.android.systemui")
            if (id != 0) root.findViewById<View>(id)?.let { icon ->
                // All three verified native templates declare this overlay visible, and
                // their binders never change visibility. Older generations hid it permanently
                // without a snapshot; recover that native baseline during this migration.
                if (icon.isGone && !originals.containsKey(icon)) icon.visibility = View.VISIBLE
                if (enabled) hideIcon(icon)
            }
        }
    }

    private fun hideIcon(icon: View) {
        knownViews += icon
        if (!enabled) return
        originals.putIfAbsent(icon, icon.visibility)
        icon.visibility = View.GONE
    }

    /**
     * Accepted-snapshot refresh. The host hooks stay installed for the generation and read
     * [enabled] per bind, so enabling only needs the overlay hidden on the living cards while
     * disabling restores the original visibility of every icon this module hid.
     */
    fun refreshSettings() {
        val next = settingMediaCardHideAppIcon
        val changed = next != enabled
        enabled = next
        HostAccess.onMain {
            if (enabled) {
                knownViews.filter { it.isAttachedToWindow }.forEach(::hideIcon)
            } else if (changed) {
                originals.forEach { (view, visibility) -> view.visibility = visibility }
                originals.clear()
            }
        }
        DebugLog.i(TAG, "settings applied enabled=" + enabled + " icons=" + originals.size)
    }

    override fun onHook() {
        shadeAppIconField = null
        islandAppIconField = null
        enabled = settingMediaCardHideAppIcon
        installShadeHook()
        installIslandHook()
    }

    override fun onPrepareHotReload() {
        HostAccess.onMain {
            originals.forEach { (view, visibility) -> view.visibility = visibility }
            originals.clear()
            knownViews.clear()
        }
    }

    // ─── Shade card ───────────────────────────────────────────────────────────

    private fun installShadeHook() {
        val vc = SHADE_VC.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, SHADE_VC, "class not found")
            return
        }
        val holderCls = SHADE_HOLDER.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, SHADE_HOLDER, "class not found")
            return
        }
        val attach = HostSelect.method(vc) { name("attach"); paramCount(1) } ?: run {
            DebugLog.hookSkipped(TAG, "$SHADE_VC#attach", "method not found")
            return
        }
        shadeAppIconField = findAppIconField(holderCls)
        if (shadeAppIconField == null) {
            DebugLog.hookSkipped(TAG, "$SHADE_HOLDER#appIcon", "field not found")
            return
        }
        attach.hook {
            after { param ->
                HookFailurePolicy.open(TAG, "shade attach", Unit) {
                    val holder = param.args.getOrNull(0) ?: return@open
                    hideAppIcon(holder, shadeAppIconField)
                }
            }
        }
        DebugLog.d(TAG, "shade media card app icon hidden on attach")
    }

    // ─── Island ───────────────────────────────────────────────────────────────

    private fun installIslandHook() {
        val binder = ISLAND_BINDER.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, ISLAND_BINDER, "class not found")
            return
        }
        val holderCls = ISLAND_HOLDER.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, ISLAND_HOLDER, "class not found")
            return
        }
        val attach = HostSelect.method(binder) { name("attach"); paramCount(2) } ?: run {
            DebugLog.hookSkipped(TAG, "$ISLAND_BINDER#attach", "method not found")
            return
        }
        islandAppIconField = findAppIconField(holderCls)
        if (islandAppIconField == null) {
            DebugLog.hookSkipped(TAG, "$ISLAND_HOLDER#appIcon", "field not found")
            return
        }
        attach.hook {
            after { param ->
                HookFailurePolicy.open(TAG, "island attach", Unit) {
                    // Real holder + dummy holder (the second may be null).
                    hideAppIcon(param.args.getOrNull(0), islandAppIconField)
                    hideAppIcon(param.args.getOrNull(1), islandAppIconField)
                }
            }
        }
        DebugLog.d(TAG, "island media card app icon hidden on attach")
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    private fun hideAppIcon(holder: Any?, field: Field?) {
        if (holder == null || field == null) return
        val icon = field.get(holder) as? View ?: return
        hideIcon(icon)
    }

    /** Resolves the public `appIcon` ImageView field, walking the class hierarchy. */
    private fun findAppIconField(cls: Class<*>): Field? {
        var type: Class<*>? = cls
        while (type != null && type != Any::class.java) {
            try {
                return HostAccess.requireDeclaredField(type, "appIcon", accessible = true)
            } catch (_: NoSuchFieldException) {
                type = type.superclass
            }
        }
        return null
    }
}
