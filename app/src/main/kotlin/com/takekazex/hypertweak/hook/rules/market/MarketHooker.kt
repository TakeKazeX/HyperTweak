package com.takekazex.hypertweak.hook.rules.market

import android.app.Activity
import android.content.Intent
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.dex.DexFeature
import com.takekazex.hypertweak.hook.base.dex.DexRuntime
import com.takekazex.hypertweak.hook.base.dex.MethodDescriptorCodec
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.MarketSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Executable

private object MarketFeature : DexFeature {
    override val id = "market.purification"
    override val schema = 9
}

object MarketHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    private val defaultPage by hookSetting(MarketSettingsKeys.DEFAULT_PAGE_HOME) {
        Preferences.getInt(MarketSettingsKeys.KEY_MARKET_DEFAULT_PAGE, MarketSettingsKeys.DEFAULT_PAGE_HOME)
            .coerceIn(MarketSettingsKeys.DEFAULT_PAGE_HOME, MarketSettingsKeys.DEFAULT_PAGE_UPDATE)
    }
    override fun isFeatureEnabled() = enabled.isNotEmpty() || defaultPage != MarketSettingsKeys.DEFAULT_PAGE_HOME

    private val views = generationMainResource(MarketViews()) { it.restore() }
    private val main = generationMainHandler()

    fun refreshViews() {
        if (!generationRetired) main.post { views.refresh(enabled) }
    }

    private val enabled by hookSetting(emptySet<String>()) {
        MarketSettingsKeys.booleanKeys.filterTo(linkedSetOf()) { Preferences.getBoolean(it, false) }
    }
    override fun onHook() {
        if (hookParam.processName != MarketSettingsKeys.PACKAGE) return
        val apk = hookParam.appInfo?.sourceDir ?: return
        val cached = resolve(apk, true)
        if (cached != null) install(cached)
        else prepareDexTargets(name = MarketFeature.id, resolve = { resolve(apk, false) }, install = ::install)
    }

    private fun resolve(apk: String, cacheOnly: Boolean): Map<String, String>? = DexRuntime.resolve(
        feature = MarketFeature, apkPath = apk, cacheDir = dexCacheDirectory, cacheOnly = cacheOnly,
        compute = { MarketResolver(DexRuntime.operands(apk)).resolve() },
        decode = { values, _ -> values.takeIf { map -> map.values.all { descriptor ->
            if ("-><init>(" in descriptor) MethodDescriptorCodec.constructor(descriptor, classLoader) != null
            else MethodDescriptorCodec.method(descriptor, classLoader) != null
        } } })

    private fun install(values: Map<String, String>) {
        val deoptimized = mutableSetOf<Executable>()
        MarketTargets.all.filterNot { it.tabFilter }.forEach { target ->
            HookFailurePolicy.open("Market", target.descriptor, Unit) {
                val descriptor = values["target:${target.descriptor}"]
                if (descriptor == null) {
                    DebugLog.hookSkipped("Market", target.descriptor, "missing or changed APK contract")
                    return@open
                }
                val method = requireNotNull(MethodDescriptorCodec.method(descriptor, classLoader))
                val callers = values.filterKeys { it.startsWith("caller:$descriptor:") }.values.map { caller ->
                    requireNotNull(if ("-><init>(" in caller) MethodDescriptorCodec.constructor(caller, classLoader)
                        else MethodDescriptorCodec.method(caller, classLoader))
                }
                check((callers + method).all { it in deoptimized || deoptimize(it).also { ok -> if (ok) deoptimized.add(it) } }) {
                    "Market caller deoptimization failed: $descriptor"
                }
                val presentation = descriptor == MarketTargets.HOT_WORDS || descriptor == MarketTargets.SECURITY_CARD
                method.hook("market_${target.key}_${method.name}") {
                    if (target.key == MarketSettingsKeys.KEY_MARKET_DEFAULT_PAGE && descriptor == MarketTargets.INIT_TAB) before { param ->
                        if (defaultPage == MarketSettingsKeys.DEFAULT_PAGE_MINE && !generationRetired) {
                            HookFailurePolicy.open("Market", "default mine tab", Unit) {
                                val wrapper = param.thisObject
                                val savedState = HostAccess.requireInheritedField(wrapper.javaClass, "mSavedInstanceState").get(wrapper)
                                if (savedState != null) return@open
                                val requestedTabField = HostAccess.requireInheritedField(wrapper.javaClass, "mRequestedTab")
                                if (requestedTabField.getInt(wrapper) != -1) return@open
                                val activity = HostAccess.requireInheritedField(wrapper.javaClass, "mActivity").get(wrapper) as? Activity ?: return@open
                                if (!isNormalLaunchIntent(activity.intent)) return@open
                                val pageConfigClass = classLoader.loadClass("com.xiaomi.market.model.PageConfig")
                                val pageConfig = HostAccess.publicMethod(pageConfigClass, "get", accessible = true)?.invoke(null) ?: return@open
                                val getTabIndex = HostAccess.publicMethod(pageConfigClass, "getTabIndexFromTag", String::class.java, accessible = true) ?: return@open
                                val index = ((getTabIndex.invoke(pageConfig, "native_market_mine") as? Int) ?: -1)
                                    .takeIf { it >= 0 }
                                    ?: ((getTabIndex.invoke(pageConfig, "mine") as? Int) ?: -1)
                                if (index >= 0) {
                                    requestedTabField.setInt(wrapper, index)
                                    DebugLog.d("Market", "default page set to mine tab index=$index")
                                }
                            }
                        }
                    } else if (target.key == MarketSettingsKeys.KEY_MARKET_DEFAULT_PAGE && descriptor == MarketTargets.MAIN_ON_CREATE) after { param ->
                        if (defaultPage == MarketSettingsKeys.DEFAULT_PAGE_UPDATE && param.throwable == null && !generationRetired) {
                            HookFailurePolicy.open("Market", "default update page", Unit) {
                                if (param.args.getOrNull(0) != null) return@open
                                val activity = param.thisObject as? Activity ?: return@open
                                if (activity.isFinishing || activity.isDestroyed) return@open
                                if (!isNormalLaunchIntent(activity.intent)) return@open
                                val update = classLoader.loadClass("com.xiaomi.market.ui.UpdateListActivity")
                                activity.startActivity(Intent(activity, update))
                                DebugLog.d("Market", "default page launched UpdateListActivity")
                            }
                        }
                    } else if (descriptor == MarketTargets.FEED) after { param ->
                        if (target.key in enabled && param.throwable == null && !generationRetired) {
                            HookFailurePolicy.open("Market", "home feed", Unit) {
                                (param.result as? List<*>)?.let { list ->
                                    views.home.rememberFeed(param.thisObject)
                                    param.result = MarketHome.filter(list) { HostAccess.invoke(it, "getComponentType") as? String }
                                }
                            }
                        }
                    } else if (descriptor == MarketTargets.SEARCH_RESULT) after { param ->
                        if (target.key in enabled && param.throwable == null && !generationRetired) {
                            HookFailurePolicy.open("Market", "search result promotions", Unit) {
                                (param.result as? List<*>)?.let { param.result = MarketSearch.filter(it) }
                            }
                        }
                    } else if (descriptor == MarketTargets.SEARCH_GUIDE) after { param ->
                        if (target.key in enabled && param.throwable == null && !generationRetired &&
                            param.thisObject.javaClass.name == MarketTargets.SEARCH_GUIDE_FRAGMENT
                        ) {
                            HookFailurePolicy.open("Market", "search guide promotions", Unit) {
                                (param.result as? List<*>)?.let { param.result = MarketSearch.filterGuide(it) }
                            }
                        }
                    } else if (descriptor == MarketTargets.SEARCH_WORDS) after { param ->
                        if (target.key in enabled && param.throwable == null && !generationRetired) param.result = null
                    } else if (descriptor == MarketTargets.WEB_PAGE) after { param ->
                        if (target.key in enabled && param.throwable == null) {
                            HookFailurePolicy.open("Market", "software banner", Unit) {
                                (param.args[0] as? android.webkit.WebView)?.let { views.home.style(it, true) }
                            }
                        }
                    } else if (descriptor == MarketTargets.THEME) before { param ->
                        if (target.key in enabled && !generationRetired) {
                            HookFailurePolicy.open("Market", "vertical app theme", Unit) {
                                if (HostAccess.invoke(param.thisObject, "getComponentType") == "verticalApps") param.result = false
                            }
                        }
                    } else if (presentation) after { param ->
                        if (param.throwable == null) {
                            HookFailurePolicy.open("Market", descriptor, Unit) {
                                (param.thisObject as? android.view.View)?.let { views.apply(it, enabled, rebound = true) }
                            }
                        }
                    } else if (target.requestMap) after { param ->
                        if (target.key in enabled && param.throwable == null) {
                            HookFailurePolicy.open("Market", "suggestion request", Unit) {
                                MarketTargets.withoutSuggestionAds(param.result)?.let { param.result = it }
                            }
                        }
                    } else before { param ->
                        if (target.key in enabled) param.result = target.value
                    }
                }
                if (presentation) main.post { views.register(descriptor, method.declaringClass) }
                if (descriptor == MarketTargets.FEED || descriptor == MarketTargets.WEB_PAGE) {
                    main.post { views.home.register(descriptor, method.declaringClass) }
                }
            }
        }
        installTabFilter(values, deoptimized)
        refreshViews()
        DebugLog.hookRegistered("Market", "purification boundaries ready process=${hookParam.processName}")
    }

    private fun isNormalLaunchIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        if (intent.action != Intent.ACTION_MAIN || !intent.hasCategory(Intent.CATEGORY_LAUNCHER)) return false
        if (intent.data != null) return false
        return intent.getStringExtra("tag").isNullOrEmpty() && !intent.hasExtra("extra_tab")
    }

    /**
     * The store builds both the bottom bar and its pages from `PageConfig.tabs`, so the shared tab
     * parser is filtered once for every enabled tab switch. Removing entries here also fixes the
     * host's derived flags, default tab and back target; the host hides the bar when one tab remains.
     */
    private fun installTabFilter(values: Map<String, String>, deoptimized: MutableSet<Executable>) {
        HookFailurePolicy.open("Market", MarketTargets.TAB_ARRAY, Unit) {
            val descriptor = values["target:${MarketTargets.TAB_ARRAY}"]
            if (descriptor == null) {
                DebugLog.hookSkipped("Market", MarketTargets.TAB_ARRAY, "missing or changed APK contract")
                return@open
            }
            val method = requireNotNull(MethodDescriptorCodec.method(descriptor, classLoader))
            check(method in deoptimized || deoptimize(method).also { ok -> if (ok) deoptimized.add(method) }) {
                "Market tab deoptimization failed: $descriptor"
            }
            val tagOf = requireNotNull(
                runCatching {
                    classLoader.loadClass("com.xiaomi.market.model.TabInfo").getMethod("getTag")
                }.getOrNull()
            ) { "Market tab tag contract missing" }
            val subTabs = values["homeTabs"]?.let { MethodDescriptorCodec.method(it, classLoader) }
            method.hook("market_tab_filter") {
                after { param ->
                    if (param.throwable != null) return@after
                    val keys = MarketTabFilter.enabledKeys(enabled)
                    val home = MarketSettingsKeys.KEY_MARKET_HOME in enabled && subTabs != null
                    if (keys.isEmpty() && !home) return@after
                    if (!MarketTabGuard.allowsFiltering(classLoader)) return@after
                    HookFailurePolicy.open("Market", "tab filter", Unit) {
                        (param.result as? MutableList<*>)?.let { tabs ->
                            MarketTabFilter.applyTo(tabs, keys) { tab -> tagOf.invoke(tab) as? String }
                            if (home) MarketTabFilter.removeHomePromotions(tabs, { subTabs.invoke(it) as? MutableList<*> }) {
                                tagOf.invoke(it) as? String
                            }
                        }
                    }
                }
            }
        }
    }
}
