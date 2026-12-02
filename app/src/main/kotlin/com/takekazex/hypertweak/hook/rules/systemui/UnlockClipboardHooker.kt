package com.takekazex.hypertweak.hook.rules.systemui

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import android.content.ClipboardManager
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.CompatibleMethodResolver
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.platform.StaticFieldWriter
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Restores AOSP's clipboard overlay editor.
 *
 * `ClipboardListener.onPrimaryClipChanged` gates the whole overlay on
 * `sCtsTestPkgList.contains(getPrimaryClipSource())`, and on this baseline that list is
 * `Arrays.asList("com.android.cts.verifier")` — so the AOSP editor only ever appears under CTS.
 * Adding the app that owns the current clip makes the check pass for real copies.
 *
 * The list is rebuilt as `original + currentSource` rather than accumulated, so it stays at two
 * entries instead of growing by one for every app that has ever copied. `sCtsTestPkgList` is read
 * from exactly one place in SystemUI, so nothing else observes the substitution.
 *
 * HyperOS keeps showing its own editor as well; both appear.
 */
object UnlockClipboardHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingAospClipboardEditor

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingAospClipboardEditor by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_AOSP_CLIPBOARD_EDITOR, false)
    }

    private const val TAG = "UnlockClipboard"

    private const val CLIPBOARD_LISTENER = "com.android.systemui.clipboardoverlay.ClipboardListener"

    /** `mClipboardManager` on baselines before the per-user split. */
    private val CLIPBOARD_MANAGER_FIELDS = listOf("mClipboardManagerForUser", "mClipboardManager")

    private val enabled get() = settingAospClipboardEditor

    private var ctsTestPkgListField: Field? by generationState { null }
    private var originalCtsTestPkgList: List<*>? by generationState { null }
    private var primaryClipSourceMethod: Method? by generationState { null }

    override fun onPrepareHotReload() {
        restoreOriginalList()
    }

    fun refreshSettings() {
        HostAccess.onMain { if (!enabled) restoreOriginalList() }
    }

    override fun onHook() {

        val listener = CLIPBOARD_LISTENER.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, CLIPBOARD_LISTENER, "class not found")
            return
        }

        val field = runCatching {
            HostAccess.requireDeclaredField(listener, "sCtsTestPkgList", accessible = true)
        }.getOrNull() ?: run {
            DebugLog.hookSkipped(TAG, "$CLIPBOARD_LISTENER#sCtsTestPkgList", "field not found")
            return
        }
        ctsTestPkgListField = field
        originalCtsTestPkgList = runCatching { field.get(null) as? List<*> }.getOrNull() ?: emptyList<String>()

        val method = CompatibleMethodResolver.find(listener, "onPrimaryClipChanged") ?: run {
            DebugLog.hookSkipped(TAG, "$CLIPBOARD_LISTENER#onPrimaryClipChanged()", "method not found")
            return
        }

        runCatching {
            method.hook {
                before { param ->
                    HookFailurePolicy.open(TAG, "onPrimaryClipChanged", Unit) {
                        allowCurrentClipSource(param.thisObject)
                    }
                }
            }
        }.onFailure {
            DebugLog.hookFailed(TAG, "$CLIPBOARD_LISTENER#onPrimaryClipChanged()", it)
        }
    }

    private fun allowCurrentClipSource(listenerInstance: Any?) {
        if (!enabled || listenerInstance == null) return
        val field = ctsTestPkgListField ?: return
        val original = originalCtsTestPkgList ?: return

        val clipboardManager = CLIPBOARD_MANAGER_FIELDS.firstNotNullOfOrNull { name ->
            runCatching {
                HostAccess.requireDeclaredField(listenerInstance.javaClass, name, accessible = true)
                    .get(listenerInstance) as? ClipboardManager
            }.getOrNull()
        } ?: return

        // getPrimaryClipSource() is @hide.
        val sourceMethod = primaryClipSourceMethod ?: runCatching {
            HostAccess.requirePublicMethod(ClipboardManager::class.java, "getPrimaryClipSource", accessible = true)
        }.getOrNull()?.also { primaryClipSourceMethod = it } ?: return

        val source = runCatching { sourceMethod.invoke(clipboardManager) as? String }.getOrNull() ?: return
        if (source in original) return

        // sCtsTestPkgList is static final; ART on OS4 rejects the reflective write, so
        // StaticFieldWriter falls back to Unsafe.
        StaticFieldWriter.set(field, original + source)
    }

    private fun restoreOriginalList() {
        val field = ctsTestPkgListField ?: return
        val original = originalCtsTestPkgList ?: return
        runCatching { StaticFieldWriter.set(field, original) }
            .onFailure { DebugLog.w(TAG, "failed to restore sCtsTestPkgList", it) }
    }
}
