package com.takekazex.hypertweak.hook.rules.systemui.notification

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.settings.contract.NotificationHeaderModel

import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.util.ignoreFailure
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import com.takekazex.hypertweak.util.platform.ResourceLookup

/** Appends Xiaomi Weather provider data to the date in the OS4 notification header. */
object NotificationHeaderWeatherHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingNotificationHeaderWeatherEnabled

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingNotificationHeaderWeatherEnabled by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_HEADER_WEATHER_ENABLED, false)
    }
    private val settingNotificationHeaderWeatherType by hookSetting(NotificationHeaderModel.WEATHER_CONDITION) {
        Preferences.getInt(SystemUiSettingsKeys.KEY_NOTIFICATION_HEADER_WEATHER_TYPE, NotificationHeaderModel.WEATHER_CONDITION)
    }
    private val settingNotificationHeaderWeatherSecondType by hookSetting(NotificationHeaderModel.WEATHER_NONE) {
        Preferences.getInt(SystemUiSettingsKeys.KEY_NOTIFICATION_HEADER_WEATHER_SECOND_TYPE, NotificationHeaderModel.WEATHER_NONE)
    }

    init {
        hostRecovery(HostRecoveryPhase.HEADER_DECORATIONS) {
            recoverExistingHeaders(it.headers)
        }
    }

    private const val TAG = "NotificationHeaderWeather"
    private const val HEADER_CLASS = "com.android.systemui.qs.MiuiNotificationHeaderView"
    private const val CLOCK_CLASS = "com.android.systemui.statusbar.views.MiuiClock"
    private const val FETCHER_CLASS = "com.miui.clock.utils.WeatherFetcherController"
    private const val CALLBACK_CLASS = "com.miui.clock.utils.WeatherFetcherController\$Callback"
    private const val CARRIER_LAYOUT_CLASS = "com.android.systemui.controlcenter.shade.MiuiCarrierTextLayout"
    private const val SUCCESS_REFRESH_MS = 30 * 60 * 1000L
    private const val FAILURE_RETRY_MS = 5 * 60 * 1000L

    private data class DateLayoutState(
        val maxWidth: Int,
        val maxLines: Int,
        val ellipsize: TextUtils.TruncateAt?
    )

    private data class HeaderState(
        val date: TextView,
        val carrier: View?,
        val listener: View.OnLayoutChangeListener
    )

    private val main = Handler(Looper.getMainLooper())
    private val headers = generationMainResource(WeakHashMap<ViewGroup, HeaderState>()) { it.clear() }
    private val baseTexts = generationMainResource(WeakHashMap<TextView, String>()) { it.clear() }
    private val dateLayouts = generationMainResource(WeakHashMap<TextView, DateLayoutState>()) { it.clear() }
    private val stateLock = Any()

    private var weatherType by generationState { NotificationHeaderModel.WEATHER_CONDITION }
    private var secondWeatherType by generationState { NotificationHeaderModel.WEATHER_NONE }
    private var weatherSnapshot: NotificationHeaderModel.WeatherSnapshot? by generationState { null }
    private var lastSuccessElapsed by generationState { Long.MIN_VALUE }
    private var lastAttemptElapsed by generationState { Long.MIN_VALUE }
    private var fetchInFlight by generationState { false }

    private var fetcher: Any? by generationState { null }
    private var fetchMethod: Method? by generationState { null }
    private var callbackProxy: Any? by generationState { null }
    private var updateTimeMethod: Method? by generationState { null }

    private var enabled by generationState { false }
    @Volatile
    private var retiring = false
    init { generationCleanup { retiring = true } }

    override fun saveHotReloadState(): Any = HostAccess.onMain {
        val weather = weatherSnapshot
        listOf(headers.keys.toList(), weather?.let {
            listOf(it.region, it.condition, it.temperature, it.rainProbability)
        }, lastSuccessElapsed)
    }

    override fun restoreHotReloadState(state: Any?) {
        val saved = state as? List<*> ?: return
        HostAccess.onMain {
            if (!enabled) return@onMain
            (saved.getOrNull(1) as? List<*>)?.let { weather ->
                weatherSnapshot = NotificationHeaderModel.WeatherSnapshot(
                    weather.getOrNull(0) as? String, weather.getOrNull(1) as? String,
                    weather.getOrNull(2) as? Int, weather.getOrNull(3) as? String)
                lastSuccessElapsed = saved.getOrNull(2) as? Long ?: Long.MIN_VALUE
            }
            recoverExistingHeaders((saved.getOrNull(0) as? List<*>)?.filterIsInstance<ViewGroup>().orEmpty())
        }
    }

    internal fun recoverExistingHeaders(roots: List<ViewGroup>) {
        if (!enabled || retiring) return
        roots.forEach(::registerHeader)
        DebugLog.i(TAG, "hot reload weather hosts=${headers.size} cached=${weatherSnapshot != null}")
    }

    override fun onPrepareHotReload() {
        retiring = true
        main.removeCallbacksAndMessages(null)
        val restore = {
            ignoreFailure { fetcher?.javaClass?.methods?.firstOrNull {
                it.name == "reset" && it.parameterCount == 0
            }?.invoke(fetcher) }
            headers.forEach { (root, state) -> root.removeOnLayoutChangeListener(state.listener) }
            baseTexts.forEach { (view, base) -> if (view.isAttachedToWindow) view.text = base }
            dateLayouts.forEach { (view, state) ->
                view.maxWidth = state.maxWidth
                view.maxLines = state.maxLines
                view.ellipsize = state.ellipsize
            }
            headers.clear()
            baseTexts.clear()
            dateLayouts.clear()
            fetcher = null
            fetchMethod = null
            callbackProxy = null
            updateTimeMethod = null
            weatherSnapshot = null
            fetchInFlight = false
            lastSuccessElapsed = Long.MIN_VALUE
            lastAttemptElapsed = Long.MIN_VALUE
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            restore()
        } else {
            val latch = CountDownLatch(1)
            main.post { try { restore() } finally { latch.countDown() } }
            check(latch.await(5, TimeUnit.SECONDS)) { "weather header cleanup timed out" }
        }

        weatherType = NotificationHeaderModel.WEATHER_CONDITION
        secondWeatherType = NotificationHeaderModel.WEATHER_NONE
    }

    /**
     * Accepted-snapshot refresh for the weather suffix.
     *
     * Disabling restores every header's native date text, the layout limits the module set and the
     * fetcher's own state; enabling binds the living headers and fetches once. The hooks stay
     * installed for the process generation, exactly like a fresh install, so this needs no restart.
     */
    fun refreshSettings() {
        val nextEnabled = settingNotificationHeaderWeatherEnabled
        val nextType = NotificationHeaderModel.normalizeWeatherType(
            settingNotificationHeaderWeatherType
        )
        val nextSecondType = NotificationHeaderModel.normalizeOptionalWeatherType(
            settingNotificationHeaderWeatherSecondType
        )
        val changed = nextEnabled != enabled || nextType != weatherType || nextSecondType != secondWeatherType
        if (!changed) return
        retiring = false
        enabled = nextEnabled
        weatherType = nextType
        secondWeatherType = nextSecondType
        HostAccess.onMain {
            if (enabled) {
                (headers.keys.toList() + com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationHeaderRegistry.headerRoots()).distinct()
                    .filter { it.isAttachedToWindow }.forEach(::registerHeader)
                headers.values.toList().forEach { state -> render(state.date); requestWeather(state.date) }
            } else if (changed) {
                releaseWeather()
            }
        }
        DebugLog.i(TAG, "settings applied enabled=$enabled first=$weatherType second=$secondWeatherType")
    }

    /** Releases the weather suffix and the state this module owns without retiring the hooks. */
    private fun releaseWeather() {
        ignoreFailure { fetcher?.javaClass?.methods?.firstOrNull {
            it.name == "reset" && it.parameterCount == 0
        }?.invoke(fetcher) }
        headers.forEach { (root, state) -> root.removeOnLayoutChangeListener(state.listener) }
        baseTexts.forEach { (view, base) -> if (view.isAttachedToWindow) view.text = base }
        dateLayouts.forEach { (view, state) ->
            view.maxWidth = state.maxWidth
            view.maxLines = state.maxLines
            view.ellipsize = state.ellipsize
        }
        headers.clear()
        baseTexts.clear()
        dateLayouts.clear()
        weatherSnapshot = null
        fetchInFlight = false
        lastSuccessElapsed = Long.MIN_VALUE
        lastAttemptElapsed = Long.MIN_VALUE
    }

    override fun onHook() {
        retiring = false
        enabled = settingNotificationHeaderWeatherEnabled
        weatherType = NotificationHeaderModel.normalizeWeatherType(
            settingNotificationHeaderWeatherType
        )
        secondWeatherType = NotificationHeaderModel.normalizeOptionalWeatherType(
            settingNotificationHeaderWeatherSecondType
        )
        // Install for the generation even while disabled: an accepted change reaches the living
        // header through refreshSettings instead of requiring a SystemUI restart.

        val headerClass = HEADER_CLASS.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, HEADER_CLASS, "class not found")
            return
        }
        val clockClass = CLOCK_CLASS.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, CLOCK_CLASS, "class not found")
            return
        }
        updateTimeMethod = HostSelect.method(clockClass) { name("updateTime"); noParams() }

        var hookCount = 0
        listOf("onFinishInflate", "onAttachedToWindow").forEach { name ->
            headerClass.declaredMethods.filter { it.name == name && it.parameterCount == 0 }
                .forEach { method ->
                    deoptimize(method)
                    method.hook {
                        after { param ->
                            HookFailurePolicy.open(TAG, name, Unit) {
                                (param.thisObject as? ViewGroup)?.let(::registerHeader)
                            }
                        }
                    }
                    hookCount++
                }
        }
        updateTimeMethod?.let { method ->
            deoptimize(method)
            method.hook {
                after { param ->
                    HookFailurePolicy.open(TAG, "updateTime", Unit) {
                        val date = param.thisObject as? TextView ?: return@open
                        synchronized(stateLock) {
                            if (!baseTexts.containsKey(date)) return@open
                            baseTexts[date] = date.text?.toString().orEmpty()
                        }
                        render(date)
                        requestWeather(date)
                    }
                }
            }
            hookCount++
        }

        if (hookCount == 0) {
            DebugLog.hookSkipped(TAG, "notification header weather hooks", "no hook methods found")
            return
        }
        if (!enabled) {
            DebugLog.hookRegistered(TAG, "date weather hooks installed; weather disabled")
            return
        }
        prepareFetcher()
        DebugLog.hookRegistered(
            TAG,
            "date weather enabled first=$weatherType second=$secondWeatherType refresh=${SUCCESS_REFRESH_MS / 60_000}min"
        )
    }

    private fun registerHeader(root: ViewGroup) {
        if (retiring || !enabled || headers.containsKey(root)) return
        com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationHeaderRegistry.noteHeaderRoot(root)
        val date = (read(root, "mDateView") as? TextView)
            ?: root.findViewById(id(root, "date_time"))
            ?: return
        // A retained header can still contain the previous generation's suffix. Capture
        // a fresh native date rather than appending weather to weather.
        updateTimeMethod?.takeIf { it.declaringClass.isInstance(date) }?.invoke(date)
        val carrier = (read(root, "mCarrierContainer") as? View)
            ?: root.findViewById(id(root, "carrier_container"))
        val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            HookFailurePolicy.open(TAG, "date bounds", Unit) {
                if (!retiring) updateDateBounds(root, date, carrier)
            }
        }
        headers[root] = HeaderState(date, carrier, listener)
        synchronized(stateLock) { baseTexts.putIfAbsent(date, date.text?.toString().orEmpty()) }
        dateLayouts.putIfAbsent(
            date,
            DateLayoutState(date.maxWidth, date.maxLines, date.ellipsize)
        )
        date.maxLines = 1
        date.ellipsize = TextUtils.TruncateAt.END
        root.addOnLayoutChangeListener(listener)
        main.post {
            if (retiring || !enabled) return@post
            HookFailurePolicy.open(TAG, "initial weather", Unit) {
                updateDateBounds(root, date, carrier)
                render(date)
                requestWeather(date)
            }
        }
    }

    private fun updateDateBounds(root: ViewGroup, date: TextView, carrier: View?) {
        if (root.width <= 0) return
        val spacing = (8f * root.resources.displayMetrics.density).toInt()
        val carrierWidth = carrier?.let(::carrierContentWidth) ?: 0
        val reserved = if (carrierWidth > 0) carrierWidth + spacing else 0
        val dateMargins = date.layoutParams as? ViewGroup.MarginLayoutParams
        val horizontalMargins = (dateMargins?.marginStart ?: 0) + (dateMargins?.marginEnd ?: 0)
        val available = root.width - root.paddingStart - root.paddingEnd - horizontalMargins - reserved
        if (available > 0 && date.maxWidth != available) date.maxWidth = available
    }

    /**
     * MiuiCarrierTextLayout measures itself with EXACTLY its remaining ConstraintLayout width in
     * the notification header. Using carrier.measuredWidth shrinks date.maxWidth by spacing on
     * every layout pass, collapsing the date view to an ellipsis. Sum visible content instead.
     */
    private fun carrierContentWidth(carrier: View): Int {
        if (carrier.visibility != View.VISIBLE) return 0
        if (carrier.javaClass.name == CARRIER_LAYOUT_CLASS && carrier is ViewGroup) {
            return visibleChildrenWidth(carrier)
        }
        if (carrier is ViewGroup) {
            for (index in 0 until carrier.childCount) {
                val child = carrier.getChildAt(index)
                if (child.visibility == View.VISIBLE &&
                    child.javaClass.name == CARRIER_LAYOUT_CLASS &&
                    child is ViewGroup
                ) {
                    return visibleChildrenWidth(child) + carrier.paddingStart + carrier.paddingEnd
                }
            }
        }
        return carrier.measuredWidth
    }

    private fun visibleChildrenWidth(group: ViewGroup): Int {
        var total = group.paddingStart + group.paddingEnd
        for (index in 0 until group.childCount) {
            val child = group.getChildAt(index)
            if (child.visibility != View.VISIBLE) continue
            val lp = child.layoutParams as? ViewGroup.MarginLayoutParams
            total += child.measuredWidth + (lp?.marginStart ?: 0) + (lp?.marginEnd ?: 0)
        }
        return total
    }

    private fun render(date: TextView) {
        if (retiring || !enabled) return
        val base = synchronized(stateLock) { baseTexts[date] } ?: return
        val locale = date.resources.configuration.locales[0] ?: Locale.getDefault()
        val rainLabel = if (locale.language == Locale.CHINESE.language) "降雨" else "Rain "
        date.text = NotificationHeaderModel.formatDateWeather(
            baseDate = base,
            weather = weatherSnapshot,
            firstType = weatherType,
            secondType = secondWeatherType,
            rainLabel = rainLabel
        )
    }

    private fun prepareFetcher(): Boolean {
        if (fetcher != null && fetchMethod != null && callbackProxy != null) return true
        return runCatching {
            val fetcherClass = FETCHER_CLASS.toClassOrNull() ?: return false
            val callbackClass = CALLBACK_CLASS.toClassOrNull() ?: return false
            val controller = fetcherClass.getDeclaredConstructor().apply { isAccessible = true }
                .newInstance()
            val method = HostSelect.method(fetcherClass) {
                name("fetchWeatherData")
                params(null, null, callbackClass)
            } ?: return false
            val callback = Proxy.newProxyInstance(
                callbackClass.classLoader ?: classLoader,
                arrayOf(callbackClass)
            ) { proxy, invoked, args ->
                when (invoked.name) {
                    "updateWeatherInfo" -> {
                        onWeatherResult(args?.getOrNull(0))
                        null
                    }
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args?.getOrNull(0)
                    "toString" -> "HyperTweakNotificationHeaderWeatherCallback"
                    else -> null
                }
            }
            fetcher = controller
            fetchMethod = method
            callbackProxy = callback
            true
        }.onFailure {
            DebugLog.w(TAG, "failed to prepare Xiaomi weather fetcher", it)
        }.getOrDefault(false)
    }

    private fun requestWeather(date: TextView) {
        if (retiring || !enabled) return
        val now = SystemClock.elapsedRealtime()
        synchronized(stateLock) {
            if (fetchInFlight) return
            val freshness = if (weatherSnapshot == null) FAILURE_RETRY_MS else SUCCESS_REFRESH_MS
            val anchor = if (weatherSnapshot == null) lastAttemptElapsed else lastSuccessElapsed
            if (anchor != Long.MIN_VALUE && now - anchor < freshness) return
            fetchInFlight = true
            lastAttemptElapsed = now
        }
        if (!prepareFetcher()) {
            synchronized(stateLock) { fetchInFlight = false }
            return
        }
        runCatching {
            fetchMethod?.invoke(fetcher, date.context, false, callbackProxy)
        }.onFailure {
            synchronized(stateLock) { fetchInFlight = false }
            DebugLog.w(TAG, "weather request failed", it)
        }
    }

    private fun onWeatherResult(bean: Any?) {
        if (retiring || !enabled) return
        main.post {
            if (retiring || !enabled) return@post
            HookFailurePolicy.open(TAG, "weather callback", Unit) {
                val snapshot = bean?.let(::extractSnapshot)
                synchronized(stateLock) {
                    fetchInFlight = false
                    if (snapshot != null) {
                        weatherSnapshot = snapshot
                        lastSuccessElapsed = SystemClock.elapsedRealtime()
                    }
                }
                if (snapshot == null) return@open
                val liveDates = synchronized(stateLock) { baseTexts.keys.toList() }
                liveDates.filter(View::isAttachedToWindow).forEach(::render)
            }
        }
    }

    private fun extractSnapshot(bean: Any): NotificationHeaderModel.WeatherSnapshot? {
        val region = call(bean, "getCityName") as? String
        val condition = call(bean, "getDescription") as? String
        val validTemperature = call(bean, "getTemperatureValid") as? Boolean ?: false
        val temperature = if (validTemperature) (call(bean, "getTemperature") as? Number)?.toInt() else null
        val rain = call(bean, "getRainProbability") as? String
        if (region.isNullOrBlank() && condition.isNullOrBlank() && temperature == null &&
            (rain.isNullOrBlank() || rain == "--")
        ) return null
        return NotificationHeaderModel.WeatherSnapshot(region, condition, temperature, rain)
    }

    private fun call(owner: Any, name: String): Any? = runCatching {
        owner.javaClass.methods.firstOrNull { it.name == name && it.parameterCount == 0 }
            ?.invoke(owner)
    }.getOrNull()

    private fun id(view: View, name: String): Int =
        ResourceLookup.identifier(view.resources, name, "id", "com.android.systemui")

    private fun read(owner: Any, name: String): Any? = field(owner.javaClass, name)?.get(owner)

    private fun field(type: Class<*>, name: String): Field? = HostAccess.field(type, name)
}
