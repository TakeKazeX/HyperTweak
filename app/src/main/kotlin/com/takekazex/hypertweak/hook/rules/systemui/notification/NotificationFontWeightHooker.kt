package com.takekazex.hypertweak.hook.rules.systemui.notification

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.util.logging.DebugLog
import java.util.WeakHashMap

/** Restores the framework notification typefaces after MIUI's notification bindings run. */
object NotificationFontWeightHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingNotificationFontWeight

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingNotificationFontWeight by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_FONT_WEIGHT, false)
    }

    init {
        hostRecovery(HostRecoveryPhase.WINDOWS) {
            it.views.forEach(::recoverHybrid)
        }
    }

    private const val TAG = "NotificationFontWeight"
    private const val HYBRID_VIEW_CLASS =
        "com.android.systemui.statusbar.notification.row.HybridNotificationView"
    private const val HYBRID_CONVERSATION_VIEW_CLASS =
        "com.android.systemui.statusbar.notification.row.HybridConversationNotificationView"
    private const val NATIVE_TEMPLATE_WRAPPER_CLASS =
        "com.android.systemui.statusbar.notification.row.wrapper.NotificationTemplateViewWrapper"
    private const val BIG_TEXT_WRAPPER_CLASS =
        "com.android.systemui.statusbar.notification.row.wrapper.MiuiNotificationBigTextViewWrapper"
    private const val TEMPLATE_WRAPPER_CLASS =
        "com.android.systemui.statusbar.notification.row.wrapper.MiuiNotificationTemplateViewWrapper"

    private const val TITLE_WEIGHT = 700
    private const val BODY_WEIGHT = 400
    private const val ACTION_WEIGHT = 500

    private val baseTypeface = Typeface.create("sans-serif", Typeface.NORMAL)
    private val titleTypeface = Typeface.create(baseTypeface, TITLE_WEIGHT, false)
    private val bodyTypeface = Typeface.create(baseTypeface, BODY_WEIGHT, false)
    private val actionTypeface = Typeface.create(baseTypeface, ACTION_WEIGHT, false)

    @Volatile
    private var retiring = false
    init { generationCleanup { retiring = true } }
    private val originals = generationMainResource(WeakHashMap<TextView, Typeface?>()) { it.clear() }
    private val applied = generationMainResource(WeakHashMap<TextView, Int>()) { it.clear() }
    /**
     * Native owners (hybrid views and template wrappers) this module has styled. Their text views
     * are replaced on every rebind, so the owner is the only stable handle for re-applying or
     * releasing the weight on notifications that are already displayed.
     */
    private val owners: MutableSet<Any> =
        java.util.Collections.newSetFromMap(WeakHashMap<Any, Boolean>())

    override fun saveHotReloadState(): Any = HostAccess.onMain {
        applied.entries.map { (view, weight) -> listOf(view, weight) }
    }
    override fun restoreHotReloadState(state: Any?) {
        HostAccess.onMain {
            if (!isEnabled()) return@onMain
            (state as? List<*>)?.filterIsInstance<List<*>>()?.forEach { item ->
                val view = item.getOrNull(0) as? TextView ?: return@forEach
                val weight = item.getOrNull(1) as? Int ?: return@forEach
                applyTypeface(view, Typeface.create(baseTypeface, weight, false), weight)
            }
        }
    }
    override fun onPrepareHotReload() {
        retiring = true
        HostAccess.onMain {
            originals.forEach { (view, typeface) -> view.typeface = typeface }
            originals.clear()
            applied.clear()
            owners.clear()
        }
    }
    internal fun recoverHybrid(view: View) {
        if (isEnabled() && generateSequence<Class<*>>(view.javaClass) { it.superclass }
            .any { it.name == HYBRID_VIEW_CLASS }) forceHybridTypeface(view)
    }
    /**
     * Accepted-snapshot refresh. Enabling re-runs every tracked owner's own styling entry point,
     * which walks the current children of already displayed notifications; disabling restores
     * each original typeface. Neither waits for the next bind or a SystemUI restart.
     */
    fun refreshSettings() {
        HostAccess.onMain {
            val live = owners.toList().filter { it is View && it.isAttachedToWindow }
            if (isEnabled()) live.forEach(::restyle)
            else {
                originals.forEach { (view, typeface) -> view.typeface = typeface }
                originals.clear()
                applied.clear()
                owners.clear()
            }
            DebugLog.d(TAG, "settings applied enabled=" + isEnabled() +
                " owners=" + live.size + " textViews=" + applied.size)
        }
    }

    /** Re-applies the weight through the styling path that owns this native object. */
    private fun restyle(owner: Any) {
        runCatching {
            when {
                owner.javaClass.name.endsWith("MiuiNotificationBigTextViewWrapper") ||
                    owner.javaClass.name.endsWith("MiuiNotificationTemplateViewWrapper") ->
                    forceMiuiWrapperTypeface(owner)
                owner.javaClass.name.endsWith("NotificationTemplateViewWrapper") ->
                    forceNativeWrapperTypeface(owner)
                else -> forceHybridTypeface(owner)
            }
        }.onFailure { DebugLog.w(TAG, "restyle failed", it) }
    }

    private fun applyTypeface(view: TextView, typeface: Typeface, weight: Int) {
        if (!isEnabled()) return
        if (!originals.containsKey(view)) originals[view] = view.typeface
        applied[view] = weight
        view.typeface = typeface
    }

    override fun onHook() {
        retiring = false
        var hookCount = 0
        hookCount += hookAfter(HYBRID_VIEW_CLASS, "bind", 3, "notification_font_hybrid_bind") { target, _ ->
            forceHybridTypeface(target)
        }
        hookCount += hookAfter(
            HYBRID_CONVERSATION_VIEW_CLASS,
            "onFinishInflate",
            0,
            "notification_font_conversation_inflate"
        ) { target, _ ->
            forceHybridTypeface(target)
        }
        hookCount += hookAfter(
            NATIVE_TEMPLATE_WRAPPER_CLASS,
            "onContentUpdated",
            1,
            "notification_font_native_template_updated"
        ) { target, _ ->
            forceNativeWrapperTypeface(target)
        }
        hookCount += hookAfter(
            BIG_TEXT_WRAPPER_CLASS,
            "onContentUpdated",
            1,
            "notification_font_miui_big_text_updated"
        ) { target, _ ->
            forceMiuiWrapperTypeface(target)
        }
        hookCount += hookAfter(
            TEMPLATE_WRAPPER_CLASS,
            "onContentUpdated",
            1,
            "notification_font_miui_template_updated"
        ) { target, _ ->
            forceMiuiWrapperTypeface(target)
        }
        DebugLog.d(TAG, "notification native typeface hooks installed=$hookCount")
    }

    private fun hookAfter(
        className: String,
        methodName: String,
        parameterCount: Int,
        hookId: String,
        action: (Any?, Array<Any?>) -> Unit
    ): Int {
        val targetClass = className.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, "$className#$methodName", "class not found")
            return 0
        }
        val method = targetClass.declaredMethods.firstOrNull {
            it.name == methodName && it.parameterTypes.size == parameterCount
        }?.apply { isAccessible = true } ?: run {
            DebugLog.hookSkipped(TAG, "$className#$methodName/$parameterCount", "method not found")
            return 0
        }
        method.hook(hookId) {
            after { param ->
                HookFailurePolicy.open(TAG, "$hookId after", Unit) {
                    if (!isEnabled()) return@open
                    action(param.thisObject, param.args)
                }
            }
        }
        return 1
    }

    private fun forceHybridTypeface(target: Any?) {
        val view = target as? View ?: return
        if (isEnabled()) owners += view
        invokeTextViewGetter(target, "getTitleView")?.let { applyTypeface(it, titleTypeface, TITLE_WEIGHT) }
        invokeTextViewGetter(target, "getTextView")?.let { applyTypeface(it, bodyTypeface, BODY_WEIGHT) }
        invokeTextViewGetter(target, "getConversationSenderNameView")?.let { applyTypeface(it, bodyTypeface, BODY_WEIGHT) }
        // MIUI's summarization branch explicitly applies Typeface style=2 (italic) to content.
        view.invalidate()
    }

    private fun forceNativeWrapperTypeface(target: Any?) {
        if (target == null) return
        if (isEnabled()) owners += target
        setFieldTypeface(target, "mTitle", titleTypeface)
        setFieldTypeface(target, "mAltTitle", titleTypeface)
        setFieldTypeface(target, "mText", bodyTypeface)
        setFieldTypeface(target, "mBigtext", bodyTypeface)
        (readField(target, "mActions") as? ViewGroup)?.let {
            setTextTypefaces(it, actionTypeface)
        }
    }

    private fun forceMiuiWrapperTypeface(target: Any?) {
        if (target == null) return
        if (isEnabled()) owners += target
        setFieldTypeface(target, "mTitle", titleTypeface)
        setFieldTypeface(target, "mBigText", bodyTypeface)
        setFieldTypeface(target, "mText", bodyTypeface)
        setFieldTypeface(target, "mSubText", bodyTypeface)
        setFieldTypeface(target, "mTime", bodyTypeface)
        (readField(target, "mActionsContainer") as? ViewGroup)?.let {
            setTextTypefaces(it, actionTypeface)
        }
    }

    private fun invokeTextViewGetter(target: Any, name: String): TextView? =
        runCatching { HostAccess.requirePublicMethod(target.javaClass, name, accessible = false).invoke(target) as? TextView }.getOrNull()

    private fun setFieldTypeface(target: Any, name: String, typeface: Typeface) {
        (readField(target, name) as? TextView)?.let { applyTypeface(it, typeface, typeface.weight) }
    }

    private fun setTextTypefaces(view: View, typeface: Typeface) {
        if (view is TextView) {
            applyTypeface(view, typeface, typeface.weight)
        } else if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                setTextTypefaces(view.getChildAt(index), typeface)
            }
        }
    }

    private fun readField(target: Any, name: String): Any? {
        var type: Class<*>? = target.javaClass
        while (type != null) {
            val currentType = type
            val value = runCatching {
                HostAccess.requireDeclaredField(currentType, name, accessible = true).get(target)
            }.getOrNull()
            if (value != null) return value
            type = currentType.superclass
        }
        return null
    }

    private fun isEnabled(): Boolean =
        !retiring && settingNotificationFontWeight
}
