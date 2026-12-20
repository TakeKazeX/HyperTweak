package com.takekazex.hypertweak.hook.rules.settings

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.os.Bundle
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.rules.shared.AirPodsAdaptiveIconDrawable
import com.takekazex.hypertweak.hook.rules.shared.AirPodsScope
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap

object BluetoothPluginHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingDisableSpatialAudio || settingForceAdaptiveAnc

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingDisableSpatialAudio by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_DISABLE_SPATIAL_AUDIO, false)
    }
    private val settingForceAdaptiveAnc by hookSetting(false) { Preferences.getBoolean(PlatformSettingsKeys.KEY_FORCE_ADAPTIVE_ANC, false) }

    private const val TAG = "HyperTweak"
    private const val SETTINGS_PACKAGE = "com.android.settings"
    private const val ANC_CONTROLLER_CLASS = "plugin.settings.java.airpods.AncController"

    override fun onHook() {
        Log.d(TAG, "BluetoothPluginHooker: onHook()")

        val prefClass = "androidx.preference.Preference".toClassOrNull()
        if (prefClass != null) {
            hookPreferenceClass(prefClass)
        } else {
            val legacyPrefClass = "android.preference.Preference".toClassOrNull()
            if (legacyPrefClass != null) {
                hookPreferenceClass(legacyPrefClass)
            } else {
                Log.e(TAG, "BluetoothPluginHooker: Neither androidx nor legacy Preference class found")
            }
        }

        if (hookParam.packageName == SETTINGS_PACKAGE) {
            installSettingsAncControllerHooks()
        }
    }

    private fun installSettingsAncControllerHooks() {
        val hookedClasses = Collections.synchronizedSet(
            Collections.newSetFromMap(WeakHashMap<Class<*>, Boolean>())
        )
        val trackedControllers = Collections.synchronizedMap(WeakHashMap<Any, CharSequence>())

        generationCleanup {
            val snapshot = synchronized(trackedControllers) { trackedControllers.entries.toList() }
            if (snapshot.isEmpty()) return@generationCleanup
            val restore = Runnable {
                for ((controller, originalText) in snapshot) {
                    restoreAncController(controller, originalText)
                }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                restore.run()
            } else {
                generationMainHandler().post(restore)
            }
        }

        fun tryHookFromLoader(loader: ClassLoader?) {
            if (loader == null) return
            val ancClass = runCatching {
                Class.forName(ANC_CONTROLLER_CLASS, false, loader)
            }.getOrNull() ?: return
            if (!hookedClasses.add(ancClass)) return
            hookAncController(ancClass, trackedControllers)
        }

        tryHookFromLoader(classLoader)

        val callActivityOnCreate = HostSelect.method(Instrumentation::class.java) {
            name("callActivityOnCreate")
            params(Activity::class.java, Bundle::class.java)
        }
        callActivityOnCreate?.hook {
            before { param ->
                val activity = param.args.getOrNull(0) as? Activity ?: return@before
                if (activity.javaClass.name == AirPodsScope.SETTINGS_JAVA_ACTIVITY) {
                    tryHookFromLoader(activity.javaClass.classLoader)
                }
            }
        }
    }

    private fun hookAncController(
        ancClass: Class<*>,
        trackedControllers: MutableMap<Any, CharSequence>,
    ) {
        val initView = HostSelect.method(ancClass) {
            name("initView")
            params(View::class.java)
        }
        val updateView = HostSelect.method(ancClass) {
            name("updateView")
            params(Context::class.java, Int::class.javaPrimitiveType!!)
        }
        val toCommandCode = HostSelect.method(ancClass) {
            name("toCommandCode")
            params(Int::class.javaPrimitiveType!!)
        }
        val toAncCode = HostSelect.method(ancClass) {
            name("toAncCode")
            params(String::class.java)
        }
        if (updateView == null || toCommandCode == null || toAncCode == null) {
            Log.w(TAG, "BluetoothPluginHooker: AncController contract incomplete in ${ancClass.name}")
            return
        }

        initView?.hook {
            after { param ->
                runCatching {
                    val controller = param.thisObject
                    val mode = readIntField(controller, "mCurrentAnc") ?: 0
                    syncAncControllerUi(controller, mode, trackedControllers)
                }.onFailure { t -> Log.e(TAG, "AncController.initView hook failed", t) }
            }
        }

        updateView.hook {
            after { param ->
                runCatching {
                    val controller = param.thisObject
                    val mode = (param.args.getOrNull(1) as? Number)?.toInt() ?: return@runCatching
                    syncAncControllerUi(controller, mode, trackedControllers)
                }.onFailure { t -> Log.e(TAG, "AncController.updateView hook failed", t) }
            }
        }

        toCommandCode.hook {
            after { param ->
                runCatching {
                    val controller = param.thisObject
                    val mode = (param.args.getOrNull(0) as? Number)?.toInt() ?: return@runCatching
                    val original = param.result as? String
                    val replacement = AirPodsScope.settingsCommandCode(
                        mode = mode,
                        original = original,
                        forceAdaptiveAnc = forceAdaptiveEnabled(),
                        isAirPods = isControllerAirPods(controller),
                    )
                    if (replacement != original) param.result = replacement
                }.onFailure { t -> Log.e(TAG, "AncController.toCommandCode hook failed", t) }
            }
        }

        toAncCode.hook {
            after { param ->
                runCatching {
                    val controller = param.thisObject
                    val code = param.args.getOrNull(0) as? String ?: return@runCatching
                    val original = (param.result as? Number)?.toInt() ?: 0
                    val replacement = AirPodsScope.settingsAncCode(
                        code = code,
                        original = original,
                        forceAdaptiveAnc = forceAdaptiveEnabled(),
                        isAirPods = isControllerAirPods(controller),
                    )
                    if (replacement != original) param.result = replacement
                }.onFailure { t -> Log.e(TAG, "AncController.toAncCode hook failed", t) }
            }
        }

        Log.i(TAG, "BluetoothPluginHooker: hooked $ANC_CONTROLLER_CLASS")
    }

    private fun syncAncControllerUi(
        controller: Any,
        mode: Int,
        trackedControllers: MutableMap<Any, CharSequence>,
    ) {
        if (!isControllerAirPods(controller)) return
        val activity = readField(controller, "mActivity") as? Context ?: return
        val offText = readField(controller, "mAncOffText") as? TextView
        val offImage = readField(controller, "mAncOffImage") as? ImageView
        val adaptiveLabel = AirPodsScope.adaptiveAncLabel(activity.resources)

        if (offText != null && !trackedControllers.containsKey(controller)) {
            val current = offText.text
            if (current != null && current.toString() != adaptiveLabel) {
                trackedControllers[controller] = current
            }
        }

        if (forceAdaptiveEnabled()) {
            offText?.text = adaptiveLabel
            if (offImage != null) {
                val selected = mode == AirPodsScope.SETTINGS_ANC_OFF
                val nightMode = AirPodsAdaptiveIconDrawable.isNightMode(activity)
                offImage.setImageDrawable(AirPodsAdaptiveIconDrawable(selected, nightMode))
            }
        } else {
            val originalText = trackedControllers[controller]
            if (originalText != null && offText != null && offText.text?.toString() != originalText.toString()) {
                offText.text = originalText
            }
        }
    }

    private fun restoreAncController(controller: Any, originalText: CharSequence) {
        runCatching {
            val offText = readField(controller, "mAncOffText") as? TextView
            offText?.text = originalText
            val activity = readField(controller, "mActivity") as? Context ?: return@runCatching
            val mode = readIntField(controller, "mCurrentAnc") ?: 0
            HostAccess.requireDeclaredMethod(
                controller.javaClass,
                "updateView",
                Context::class.java,
                Int::class.javaPrimitiveType!!,
                accessible = true,
            ).invoke(controller, activity, mode)
        }.onFailure { t -> Log.e(TAG, "AncController restore failed", t) }
    }

    private fun isControllerAirPods(controller: Any): Boolean {
        val activity = readField(controller, "mActivity") ?: return false
        return AirPodsScope.isSettingsActivityAirPods(activity)
    }

    private fun readField(target: Any, name: String): Any? = runCatching {
        HostAccess.requireDeclaredField(target.javaClass, name, accessible = true).get(target)
    }.getOrNull()

    private fun readIntField(target: Any, name: String): Int? =
        (readField(target, name) as? Number)?.toInt()

    private fun hookPreferenceClass(prefClass: Class<*>) {
        val callChangeListener = HostSelect.method(prefClass) { name("callChangeListener"); paramCount(1) }
        if (callChangeListener == null) {
            Log.e(TAG, "BluetoothPluginHooker: callChangeListener not found")
            return
        }

        Log.d(TAG, "BluetoothPluginHooker: Hooking ${prefClass.simpleName}.callChangeListener")
        callChangeListener.hook {
            before { param ->
                runCatching {
                    val pref = param.thisObject
                    val key = runCatching {
                        HostAccess.requirePublicMethod(pref.javaClass, "getKey", accessible = false).invoke(pref) as? String
                    }.getOrNull()

                    if (key == null) return@before
                    val isSpatial = key.contains("spatial", ignoreCase = true) ||
                        key.contains("空间") ||
                        key.contains("3d_audio", ignoreCase = true) ||
                        key.contains("head_tracking", ignoreCase = true)

                    if (!isSpatial) return@before
                    if (!AirPodsScope.isAirPodsPreferenceScope(pref, *param.args)) return@before

                    val newValue = param.args[0]
                    if (newValue == true && disableSpatialEnabled()) {
                        Log.d(TAG, "BluetoothPluginHooker: Blocking spatial audio enable (key=$key)")
                        param.result = false
                    }
                }.onFailure { t ->
                    Log.e(TAG, "BluetoothPluginHooker: Error in callChangeListener hook", t)
                }
            }
        }

        // Bluetooth settings may be supplied by a dynamically loaded plugin. Hook the
        // shared PreferenceGroup boundary so entries are removed after construction,
        // regardless of which fragment/plugin created them.
        val groupClass = (
            if (prefClass.name.startsWith("androidx.")) "androidx.preference.PreferenceGroup"
            else "android.preference.PreferenceGroup"
        ).toClassOrNull()
        groupClass?.declaredMethods?.filter {
            it.name == "addPreference" && it.parameterTypes.size == 1
        }?.forEach { add ->
            add.hook {
                after { param -> runCatching {
                    val child = param.args.firstOrNull() ?: return@runCatching
                    val key = invokeString(child, "getKey")
                    val title = invokeString(child, "getTitle")
                    val summary = invokeString(child, "getSummary")
                    if (!isSpatial(key, title, summary)) return@runCatching
                    // `addPreference` fires for every preference in the whole Bluetooth app, so run
                    // the AirPods object-graph traversal exclusively on spatial keyword matches.
                    if (disableSpatialEnabled() &&
                        AirPodsScope.isAirPodsPreferenceScope(child, param.thisObject, *param.args)
                    ) {
                        invokeBoolean(param.thisObject, "removePreference", child)
                        Log.d(TAG, "BluetoothPluginHooker: removed spatial preference key=$key title=$title")
                    }
                }.onFailure { t -> Log.e(TAG, "PreferenceGroup hook failed", t) } }
            }
        }
    }

    private fun isSpatial(key: String?, title: String?, summary: String?): Boolean {
        val text = listOf(key, title, summary).filterNotNull().joinToString(" ")
        return text.contains("spatial", true) || text.contains("head_tracking", true) ||
            text.contains("head tracking", true) || text.contains("空间音频") ||
            text.contains("头部跟踪") || text.contains("3d_audio", true) ||
            text.contains("3D 沉浸感") || text.contains("空间感")
    }

    private fun invokeString(target: Any, method: String): String? = runCatching {
        resolveMethod(target.javaClass, method, 0)?.invoke(target)?.toString()
    }.getOrNull()

    private fun invokeBoolean(target: Any, method: String, arg: Any) {
        resolveMethod(target.javaClass, method, 1)?.invoke(target, arg)
    }

    // addPreference fires for every preference added anywhere in Settings, so cache the
    // per-class method resolution instead of scanning javaClass.methods on each call.

    private fun resolveMethod(cls: Class<*>, name: String, argCount: Int): Method? =
        HostAccess.cached(cls, "public-first:$name/$argCount", java.lang.reflect.Method::class.java) {
            cls.methods.firstOrNull { it.name == name && it.parameterTypes.size == argCount }
        }

    private fun disableSpatialEnabled() =
        settingDisableSpatialAudio

    private fun forceAdaptiveEnabled() =
        settingForceAdaptiveAnc
}
