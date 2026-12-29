package com.takekazex.hypertweak.hook.rules.systemui.lockscreen

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.preferences.FingerprintPrefs
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.HostAccess
import android.graphics.Canvas
import android.graphics.PorterDuff
import android.view.View
import android.view.ViewParent
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.logging.DebugLog
import org.luckypray.dexkit.query.enums.StringMatchType
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

// Published on settings acceptance; hook callbacks perform no storage reads.
private val settingHideFingerprintAodEnabled by hookSetting(false) { FingerprintPrefs.hideFingerprintAodEnabled() }
private val settingHideFingerprintLockscreenEnabled by hookSetting(false) { FingerprintPrefs.hideFingerprintLockscreenEnabled() }
private val settingHideFingerprintAppAuthEnabled by hookSetting(false) { FingerprintPrefs.hideFingerprintAppAuthEnabled() }

internal fun prepareHideFingerprintIconSettings() { settingHideFingerprintAodEnabled }

/**
 * Hides only the fingerprint visuals. The GXZW view remains present so the touch window and the
 * fingerprint recognition callbacks continue to work.
 */
object HideFingerprintIcon : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingHideFingerprintAodEnabled || settingHideFingerprintLockscreenEnabled || settingHideFingerprintAppAuthEnabled

    private enum class Surface {
        AOD,
        LOCKSCREEN,
        APP_AUTH
    }

    private data class StateFields(
        val dozing: Field?,
        val keyguardAuthen: Field?
    )

    private var hideAodEnabled by generationState { false }

    private var hideLockscreenEnabled by generationState { false }

    private var hideAppAuthEnabled by generationState { false }

    private var iconDozingField: Field? by generationState { null }
    private var iconKeyguardAuthenField: Field? by generationState { null }
    private var setHighlightTransparentMethod: Method? by generationState { null }

    /** The animation view is drawn on every frame, so cache the parent-state reflection lookup. */
    private val animationStateFields = generationResource(ConcurrentHashMap<Class<*>, StateFields>()) { it.clear() }
    private val reportedClears = generationResource(ConcurrentHashMap.newKeySet<Surface>()) { it.clear() }

    /**
     * Accepted-snapshot refresh. The draw hooks read these switches on every frame anyway; the
     * cached copies exist because [onHook] used to skip installation when all three were off.
     * Refreshing them here makes the first enable in a running SystemUI behave exactly like a
     * fresh install, without recreating the hooked methods.
     */
    fun refreshSettings() {
        val aod = settingHideFingerprintAodEnabled
        val lockscreen = settingHideFingerprintLockscreenEnabled
        val appAuth = settingHideFingerprintAppAuthEnabled
        if (aod == hideAodEnabled && lockscreen == hideLockscreenEnabled && appAuth == hideAppAuthEnabled) return
        hideAodEnabled = aod
        hideLockscreenEnabled = lockscreen
        hideAppAuthEnabled = appAuth
        reportedClears.clear()
        DebugLog.i("HideFingerprint", "settings applied aod=" + aod + " lockscreen=" + lockscreen +
            " appAuth=" + appAuth + " installed=" + isHooked)
    }

    private data class ResolvedFingerprintViews(
        val animationView: Class<*>?,
        val iconView: Class<*>?,
    )

    override fun onHook() {
        prepareHideFingerprintIconSettings()
        hideAodEnabled = settingHideFingerprintAodEnabled
        hideLockscreenEnabled = settingHideFingerprintLockscreenEnabled
        hideAppAuthEnabled = settingHideFingerprintAppAuthEnabled
        // The hooks install even with every surface off (RuntimeSettingsGroups.KEYGUARD owns these
        // keys): the three switches are read per draw, and an accepted change reaches this cached
        // copy through refreshSettings. Skipping the install here would make the first enable in a
        // running SystemUI need a restart.

        prepareCachedDexTargets(
            name = "hide_fingerprint",
            resolve = {
                val clzAnimationView = resolveAppClass(
                    "com.miui.keyguard.biometrics.fod.MiuiGxzwAnimationView",
                    mapOf("MiuiGxzwAnimationView" to { bridge ->
                        bridge.findClass {
                            searchPackages("com.miui.keyguard.biometrics.fod")
                            matcher { className("MiuiGxzwAnimationView", StringMatchType.EndsWith) }
                        }.singleOrNull()?.name
                    })
                )
                val clzIconView = resolveAppClass(
                    "com.miui.keyguard.biometrics.fod.MiuiGxzwIconView",
                    mapOf("MiuiGxzwIconView" to { bridge ->
                        bridge.findClass {
                            searchPackages("com.miui.keyguard.biometrics.fod")
                            matcher { className("MiuiGxzwIconView", StringMatchType.EndsWith) }
                        }.singleOrNull()?.name
                    })
                )
                if (clzAnimationView == null && clzIconView == null) null
                else ResolvedFingerprintViews(clzAnimationView, clzIconView)
            },
            install = ::install
        )
    }

    private fun install(resolved: ResolvedFingerprintViews) {
        val clzAnimationView = resolved.animationView
        if (clzAnimationView == null) {
            DebugLog.hookSkipped(
                "HideFingerprint",
                "MiuiGxzwAnimationView",
                "class not found"
            )
        }

        val onDraw = clzAnimationView?.let { HostSelect.method(it) {
            name("onDraw")
            params(Canvas::class.java)
        } }
        if (onDraw == null) {
            DebugLog.hookSkipped(
                "HideFingerprint",
                "MiuiGxzwAnimationView#onDraw(Canvas)",
                "method not found"
            )
        }
        onDraw?.hook {
            after { param ->
                val canvas = param.args.getOrNull(0) as? Canvas ?: return@after
                val view = param.thisObject as? View ?: return@after
                val surface = surfaceForAnimationView(view) ?: return@after
                if (!shouldHide(surface)) return@after

                runCatching {
                    // MiuiGxzwAnimationView has already drawn mBitmap/mBackgroundBitmap here.
                    // CLEAR is the same operation used by the vendor when it removes the surface,
                    // and unlike an Android color resource it cannot fail bitmap decoding.
                    canvas.drawColor(0, PorterDuff.Mode.CLEAR)
                    if (reportedClears.add(surface)) {
                        DebugLog.i("HideFingerprint", "cleared fingerprint animation surface=$surface")
                    }
                }.onFailure {
                    DebugLog.w("HideFingerprint", "failed to clear fingerprint surface=$surface", it)
                }
            }
        }

        val clzIconView = resolved.iconView
        if (clzIconView == null) {
            DebugLog.hookSkipped("HideFingerprint", "MiuiGxzwIconView", "class not found")
        }

        // The touch/highlight indicator is a separate WindowManager window ("gxzw_icon").
        iconDozingField = clzIconView?.let { findField(it, "mDozing") }
        iconKeyguardAuthenField = clzIconView?.let { findField(it, "mKeyguardAuthen") }
        setHighlightTransparentMethod = clzIconView?.let { HostSelect.method(it) {
            name("setHightlightTransparen")
            noParams()
        } }
        if (setHighlightTransparentMethod == null) {
            DebugLog.hookSkipped(
                "HideFingerprint",
                "MiuiGxzwIconView#setHightlightTransparen()",
                "method not found"
            )
        }

        listOf(
            clzIconView?.let { HostSelect.method(it) {
                name("onKeyguardAuthen")
                params(Boolean::class.javaPrimitiveType!!)
            } } to "MiuiGxzwIconView#onKeyguardAuthen(boolean)",
            clzIconView?.let { HostSelect.method(it) {
                name("setGxzwIconOpaque")
                noParams()
            } } to "MiuiGxzwIconView#setGxzwIconOpaque()",
            clzIconView?.let { HostSelect.method(it) {
                name("onTouchDown")
                noParams()
            } } to "MiuiGxzwIconView#onTouchDown()",
            clzIconView?.let { HostSelect.method(it) {
                name("show")
                params(Boolean::class.javaPrimitiveType!!)
            } } to "MiuiGxzwIconView#show(boolean)"
        ).forEach { (method, target) ->
            if (method == null) {
                DebugLog.hookSkipped("HideFingerprint", target, "method not found")
            } else {
                method.hook {
                    after { param -> hideSelectedHighlight(param.thisObject) }
                }
            }
        }
    }

    private fun shouldHide(surface: Surface): Boolean = when (surface) {
        Surface.AOD -> hideAodEnabled
        // On the bouncer fingerprint page the icon is the only content.
        Surface.LOCKSCREEN -> hideLockscreenEnabled && !BouncerFingerprintHooker.showsFingerprintPage()
        Surface.APP_AUTH -> hideAppAuthEnabled
    }

    private fun surfaceForIcon(icon: Any): Surface? {
        val dozing = readBoolean(icon, iconDozingField)
        val keyguardAuthen = readBoolean(icon, iconKeyguardAuthenField)
        if (dozing == null || keyguardAuthen == null) return null
        return surfaceFromState(dozing, keyguardAuthen)
    }

    /** Reads the live owner state so unlock/relock and AOD transitions cannot use stale hints. */
    private fun surfaceForAnimationView(view: View): Surface? {
        var dozing: Boolean? = null
        var keyguardAuthen: Boolean? = null
        var parent: ViewParent? = view.parent
        while (parent != null) {
            val fields = animationStateFields.computeIfAbsent(parent.javaClass) { clazz ->
                StateFields(
                    dozing = findField(clazz, "mDozing"),
                    keyguardAuthen = findField(clazz, "mKeyguardAuthen")
                )
            }
            if (dozing == null) dozing = readBoolean(parent, fields.dozing)
            if (keyguardAuthen == null) keyguardAuthen = readBoolean(parent, fields.keyguardAuthen)
            if (dozing != null && keyguardAuthen != null) break
            parent = parent.parent
        }
        if (dozing == null || keyguardAuthen == null) return null
        return surfaceFromState(dozing, keyguardAuthen)
    }

    private fun surfaceFromState(dozing: Boolean, keyguardAuthen: Boolean): Surface = when {
        dozing -> Surface.AOD
        keyguardAuthen -> Surface.LOCKSCREEN
        else -> Surface.APP_AUTH
    }

    /** Hides only the visual halo window; the icon view remains present to receive sensor input. */
    private fun hideSelectedHighlight(icon: Any) {
        val surface = surfaceForIcon(icon) ?: return
        if (!shouldHide(surface)) return
        val method = setHighlightTransparentMethod ?: return
        runCatching { method.invoke(icon) }
            .onFailure { DebugLog.w("HideFingerprint", "failed to hide selected fingerprint halo", it) }
    }

    private fun readBoolean(instance: Any, field: Field?): Boolean? {
        return field?.let { runCatching { it.get(instance) as? Boolean }.getOrNull() }
    }

    private fun findField(clazz: Class<*>, name: String): Field? {
        var current: Class<*>? = clazz
        while (current != null) {
            val field = runCatching { HostAccess.requireDeclaredField(current, name, accessible = true) }.getOrNull()
            if (field != null) {
                return field
            }
            current = current.superclass
        }
        return null
    }
}
