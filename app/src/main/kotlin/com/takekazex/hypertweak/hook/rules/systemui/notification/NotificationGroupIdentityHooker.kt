package com.takekazex.hypertweak.hook.rules.systemui.notification

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.service.notification.NotificationListenerService.Ranking
import android.view.View
import android.widget.ImageView
import androidx.core.view.isVisible
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.platform.ResourceLookup
import java.lang.reflect.Method
import java.util.WeakHashMap

/**
 * Draws a notification group that holds one conversation like a single conversation notification:
 * its avatar with the publishing app as a badge, and no repeated avatar on the children. The
 * header text stays the host's.
 *
 * HyperOS always draws the publishing app on the group. The summary and every child must share one valid
 * conversation shortcut, so a group mixing several chats keeps the app's icon.
 *
 * The MIUI notification style draws the icon in the injector's icon area; the native Android style
 * draws it in the container's framework header instead.
 */
object NotificationGroupIdentityHooker : StaticHooker() {
    private const val TAG = "NotificationGroupIdentity"
    private const val STACK = "com.android.systemui.statusbar.notification.stack"
    private const val CONTAINER = "$STACK.NotificationChildrenContainer"
    private const val INJECTOR = "$STACK.NotificationChildrenContainerInjectorImpl"
    private const val REGISTRY = "com.miui.systemui.interfacesmanager.InterfacesImplManager"
    private const val ICONS = "com.miui.systemui.graphics.AppIconsManager"
    private const val ROW = "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow"
    private const val PUBLISHER_ICON = "com.android.systemui.statusbar.notification.utils.NotifImageUtil"
    private const val SBN = "com.android.systemui.statusbar.notification.ExpandedNotification"

    /** Badge icon side as part of the avatar: 16dp in the bottom end corner of 40dp. */
    private const val BADGE = 16f / 40f

    private val enabled by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_GROUP_CONVERSATION_ICON, false)
    }
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = enabled

    /** [stamp] is null when the icon must be loaded again; the old one stays up meanwhile. */
    private class Identity(val shortcut: String, var stamp: Long?, var icon: Drawable?)

    // Keyed by the host's per-container injector; main thread only.
    private val groups = generationMainResource(WeakHashMap<Any, Identity>()) { it.clear() }
    private val worker = generationWorker("group-identity")
    private val main by lazy { generationMainHandler() }
    private var refresh: Method? by generationState { null }
    @Volatile private var retiring = false

    init {
        generationCleanup { retiring = true }
        hostRecovery(HostRecoveryPhase.CONTENT) { scope ->
            scope.views.filter { it.javaClass.name == CONTAINER }.forEach { container ->
                HookFailurePolicy.open(TAG, "recover", Unit) {
                    HostAccess.read(container, "mInjector")?.let { refresh?.invoke(it, false) }
                }
            }
        }
    }

    override fun onHook() {
        retiring = false
        if (!isMainProcess) return
        val injector = INJECTOR.toClassOrNull()
        val header = injector?.let { HostAccess.method(it, "updateMiuiHeader", Boolean::class.javaPrimitiveType!!) }
        if (header == null) {
            DebugLog.hookSkipped(TAG, INJECTOR, "group header method not found")
            return
        }
        refresh = header
        // Every summary update and child count change ends here, after the native icon was set.
        header.hook("notification_group_identity_header") {
            after { param ->
                if (param.hasThrowable) return@after
                HookFailurePolicy.open(TAG, "header", Unit) {
                    if (param.args[0] == true) groups[param.thisObject]?.stamp = null
                    bind(param.thisObject)
                }
            }
        }
        val row = ROW.toClassOrNull()
        val detach = row?.let { type ->
            CONTAINER.toClassOrNull()?.let { HostAccess.method(it, "removeNotification", type) }
        }
        detach?.hook("notification_group_identity_detach") {
            after { param ->
                HookFailurePolicy.open(TAG, "detach", Unit) {
                    val child = param.args[0] ?: return@open
                    // A dismissed row keeps its look while it animates away, like the host's own icon.
                    if (HostAccess.read(child, "mRemoved") != true) showAvatar(child, true)
                }
            }
        }
        DebugLog.hookRegistered(TAG, "group conversation avatar")
    }

    private fun bind(injector: Any) {
        if (retiring) return
        val shortcut = sharedShortcut(injector)
        if (shortcut == null) {
            if (groups.remove(injector) != null) restore(injector)
            return
        }
        val key = "${shortcut.userHandle}/${shortcut.`package`}/${shortcut.id}"
        val identity = groups[injector]?.takeIf { it.shortcut == key }
            ?: Identity(key, null, null).also { groups[injector] = it }
        // Until the avatar is ready the children keep theirs, so the group is never without one.
        if (bindIcon(injector, identity) > 0) children(injector).forEach { showAvatar(it, false) }
        val stamp = shortcut.lastChangedTimestamp
        if (identity.stamp == stamp) return
        identity.stamp = stamp
        val container = HostAccess.read(injector, "view") as View
        val miuiStyle = usesMiuiStyle(injector)
        val size = if (miuiStyle) HostAccess.read(injector, "mMiuiAppIconSize") as Int
        else (40 * container.resources.displayMetrics.density).toInt()
        val publisher = publisherIcon(container)
        worker.execute {
            val icon = HookFailurePolicy.open(TAG, "load icon", null) {
                loadAvatar(container.context, shortcut, size, miuiStyle)?.let { compose(container.context, it, publisher, size, !miuiStyle) }
            } ?: return@execute
            main.post {
                // Skips a group that changed identity or received a newer icon meanwhile.
                if (retiring || groups[injector] !== identity || identity.stamp != stamp) return@post
                HookFailurePolicy.open(TAG, "show icon", Unit) {
                    identity.icon = icon
                    val views = bindIcon(injector, identity)
                    if (views > 0) children(injector).forEach { showAvatar(it, false) }
                    DebugLog.d(TAG, "group avatar applied package=${shortcut.`package`} miuiStyle=$miuiStyle views=$views")
                }
            }
        }
    }

    private fun sharedShortcut(injector: Any): ShortcutInfo? {
        val container = HostAccess.read(injector, "view") ?: return null
        val summary = HostAccess.read(container, "mContainingNotification")?.let(::conversation) ?: return null
        val children = children(injector)
        return summary.takeIf { children.isNotEmpty() && children.all { conversation(it)?.id == summary.id } }
    }

    private fun children(injector: Any): List<Any> =
        (HostAccess.read(injector, "view")?.let { HostAccess.read(it, "mAttachedChildren") } as? List<*>).orEmpty().filterNotNull()

    private fun conversation(row: Any): ShortcutInfo? {
        val entry = HostAccess.invoke(row, "getEntry") ?: return null
        val ranking = HostAccess.read(entry, "mRanking") as? Ranking ?: return null
        return if (ranking.isConversation) ranking.conversationShortcutInfo else null
    }

    private fun usesMiuiStyle(injector: Any) = HostAccess.read(injector, "iconArea") != null

    /** Framework headers of the native Android style, regular and minimized. */
    private fun headers(injector: Any): List<Any> {
        val container = HostAccess.read(injector, "view") ?: return emptyList()
        return listOfNotNull(
            HostAccess.read(container, "mGroupHeaderWrapper"),
            HostAccess.read(container, "mMinimizedGroupHeaderWrapper")
        )
    }

    /** Number of views that now show the icon. */
    private fun bindIcon(injector: Any, identity: Identity): Int {
        val icon = identity.icon ?: return 0
        val views = if (usesMiuiStyle(injector)) listOf(HostAccess.read(injector, "mAppIcon"))
        else headers(injector).map { HostAccess.read(it, "mIcon") }
        return views.filterIsInstance<ImageView>().onEach { view ->
            view.setImageDrawable(icon.constantState?.newDrawable(view.resources) ?: icon)
        }.size
    }

    /**
     * Shows or hides the avatar of a child row. Only frames the host never touches are changed, so
     * they survive its own updates. The full layout keeps the empty column, like ordinary children
     * whose repeated icon is hidden; the one-line preview closes it to line up with the header.
     */
    private fun showAvatar(row: Any, visible: Boolean) {
        val layout = HostAccess.invoke(row, "getPrivateLayout") ?: return
        listOf("getContractedChild", "getExpandedChild", "getHeadsUpChild").forEach { getter ->
            val content = HostAccess.invoke(layout, getter) as? View ?: return@forEach
            val frame = ResourceLookup.identifier(content.resources, "conversation_icon_container", "id", "android")
            content.findViewById<View>(frame)?.visibility = if (visible) View.VISIBLE else View.INVISIBLE
        }
        val preview = HostAccess.invoke(layout, "getSingleLineView") ?: return
        ((HostAccess.read(preview, "mConversationIconView") as? View)?.parent as? View)?.isVisible = visible
    }

    /** `updateMiuiHeader` only redraws the MIUI style; everything else is put back here. */
    private fun restore(injector: Any) {
        children(injector).forEach { showAvatar(it, true) }
        headers(injector).forEach { HostAccess.invoke(it, "resolveHeaderViews") }
    }

    /** The icon the host would show on the group, including its own customizations. */
    private fun publisherIcon(container: View): Drawable? {
        val row = HostAccess.read(container, "mContainingNotification") ?: return null
        val sbn = HostAccess.invoke(row, "getEntry")?.let { HostAccess.read(it, "mSbn") } ?: return null
        val target = ImageView(container.context)
        HostAccess.requirePublicMethod(
            PUBLISHER_ICON.toClass(), "applyAppIconAllowCustom",
            Context::class.java, SBN.toClass(), ImageView::class.java, Boolean::class.javaPrimitiveType!!, accessible = true
        ).invoke(null, container.context, sbn, target, true)
        // Other views share this drawable; drawing it here must not move its bounds.
        return target.drawable?.let { it.constantState?.newDrawable(container.resources) ?: it }
    }

    /** The native style uses the raw shortcut icon like a conversation row, MIUI its own icon shape. */
    private fun loadAvatar(context: Context, shortcut: ShortcutInfo, size: Int, miuiStyle: Boolean): Drawable? {
        val raw = context.getSystemService(LauncherApps::class.java)
            .getShortcutIconDrawable(shortcut, context.resources.configuration.densityDpi) ?: return null
        if (!miuiStyle) return raw
        val int = Int::class.javaPrimitiveType!!
        val iconsType = ICONS.toClass()
        val icons = HostAccess.requirePublicMethod(REGISTRY.toClass(), "getImpl", Class::class.java, accessible = true)
            .invoke(null, iconsType)
        return HostAccess.requirePublicMethod(
            iconsType, "getIconStyleDrawable", Drawable::class.java, int, int, accessible = true
        ).invoke(icons, raw, size, size) as? Drawable
    }

    /** Host look: a circular avatar, and a badge without backing because HyperOS makes that transparent. */
    private fun compose(context: Context, avatar: Drawable, publisher: Drawable?, size: Int, round: Boolean): Drawable {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        avatar.setBounds(0, 0, size, size)
        avatar.draw(canvas)
        if (round) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val mask = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            Canvas(mask).drawCircle(size / 2f, size / 2f, size / 2f, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            canvas.drawBitmap(mask, 0f, 0f, paint)
        }
        if (publisher != null) {
            val start = (size * (1 - BADGE)).toInt()
            publisher.setBounds(start, start, size, size)
            publisher.draw(canvas)
        }
        return BitmapDrawable(context.resources, bitmap)
    }

    /** Runs while the hooks still exist: [retiring] makes them inert, so the host redraws its own. */
    override fun onPrepareHotReload() {
        retiring = true
        HostAccess.onMain {
            groups.keys.toList().forEach { injector ->
                HookFailurePolicy.open(TAG, "restore", Unit) {
                    refresh?.invoke(injector, false)
                    restore(injector)
                }
            }
        }
    }
}
