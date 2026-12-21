package com.takekazex.hypertweak.hook.rules.securitycenter.battery

import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import com.takekazex.hypertweak.hook.base.dex.DexRuntime

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Message
import android.provider.Settings
import android.text.format.DateFormat
import androidx.core.text.BidiFormatter
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.CompatibleMethodResolver
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.hook.base.callMethodOrNull
import java.io.File
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the native battery-protection rows, explicitly fills temperature/cycle values, and adds
 * design/full-charge capacity rows.
 *
 * The refresh handler is resolved from the fragment's shape ([ChargeProtectHandlerContract]);
 * its obfuscated nested name moved between Security Center releases. The four
 * battery readers are resolved only from their stable DEX string keys. Cycle count uses the
 * sysfs and IMiCharge interfaces instead of version-specific obfuscated reader names.
 */
object MoreBatteryInfoHooker : StaticHooker() {
    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingSecurityCenterMoreBatteryInfo by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_SECURITY_CENTER_MORE_BATTERY_INFO, false)
    }
    private val settingBatteryHealthAlgorithm by hookSetting(PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_OFFICIAL) {
        Preferences.getInt(
            PlatformSettingsKeys.KEY_SECURITY_CENTER_BATTERY_HEALTH_ALGORITHM,
            PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_OFFICIAL,
        ).coerceIn(
            PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_OFFICIAL,
            PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_FCC,
        )
    }

    private const val TAG = "MoreBatteryInfo"
    private const val PACKAGE = "com.miui.securitycenter"
    private const val CHARGE_PROTECT_FRAGMENT =
        "com.miui.powercenter.nightcharge.ChargeProtectFragment"
    private const val MSG_REFRESH_BATTERY_INFO = 1
    private const val MSG_REFRESH_BATTERY_HEALTH = 2

    private const val BATTERY_INFO_CATEGORY = "preference_key_category_battery_info"
    private const val HEALTH_KEY = "reference_battery_health"
    private const val HEALTH_LOW_TIP_KEY = "reference_battery_health_low_tip"
    private const val OFFICIAL_UI_SOH_SETTING = "pc_sec_user0_ui_soh"
    private const val CURRENT_TEMP_KEY = "reference_current_temp"
    private const val TODAY_CHARGE_KEY = "reference_toady_charge_time"
    private const val CYCLE_COUNT_KEY = "reference_cycle_count"
    private const val PRODUCTION_DATE_KEY = "reference_production_date"
    private const val FIRST_USE_DATE_KEY = "reference_first_use_date"
    private const val DESIGN_CAPACITY_KEY = "reference_battery_design_capacity"
    private const val FULL_CAPACITY_KEY = "reference_battery_full_capacity"

    private const val BATTERY_PROPERTY_MANUFACTURING_DATE = 7
    private const val BATTERY_PROPERTY_FIRST_USAGE_DATE = 8
    private const val DATE_FORMAT = "yyyyMMdd"
    private const val EMPTY_VALUE = "--"

    private val KEEP_KEYS = setOf(
        HEALTH_KEY,
        CURRENT_TEMP_KEY,
        TODAY_CHARGE_KEY,
        CYCLE_COUNT_KEY,
        PRODUCTION_DATE_KEY,
        FIRST_USE_DATE_KEY,
        DESIGN_CAPACITY_KEY,
        FULL_CAPACITY_KEY
    )
    private val DESIGN_CAPACITY_PATHS = listOf(
        "/sys/class/power_supply/battery/charge_full_design",
        "/sys/class/power_supply/bms/charge_full_design"
    )
    private val FULL_CAPACITY_PATHS = listOf(
        "/sys/class/power_supply/battery/charge_full",
        "/sys/class/power_supply/bms/charge_full"
    )
    private val PRODUCTION_DATE_PATHS = listOf(
        "/sys/class/power_supply/battery/manufacturing_date",
        "/sys/class/power_supply/battery/production_date",
        "/sys/class/power_supply/bms/manufacturing_date"
    )
    private val FIRST_USE_DATE_PATHS = listOf(
        "/sys/class/power_supply/battery/first_usage_date",
        "/sys/class/power_supply/bms/first_usage_date"
    )
    private val TEMPERATURE_PATHS = listOf(
        "/sys/class/power_supply/battery/temp",
        "/sys/class/power_supply/bms/temp"
    )
    private val CYCLE_COUNT_PATHS = listOf(
        "/sys/class/power_supply/battery/cycle_count",
        "/sys/class/power_supply/bms/cycle_count"
    )
    private val SOH_FALLBACK_PATHS = listOf(
        "/sys/class/power_supply/battery/soh",
        "/sys/class/power_supply/mtk-gauge/soh",
        "/sys/class/power_supply/bms/soh"
    )
    private const val FG_MASTER = "/sys/class/xm_power/fg_master"
    private const val FG_SLAVE = "/sys/class/xm_power/fg_slave"
    private const val BATTERY_NUM_PATH = "/sys/class/xm_power/fuelgauge/strategy_fg/battery_num"

    private var batteryInfoCategory: Any? by generationState { null }
    private var healthPreference: Any? by generationState { null }
    private var healthTipPreference: Any? by generationState { null }
    private var nativeHealthText: CharSequence? by generationState { null }
    private var nativeHealthTipVisible: Boolean? by generationState { null }
    private var healthOverridden: Boolean by generationState { false }
    private var lastLoggedHealthSummary: String? by generationState { null }
    private var currentTemperaturePreference: Any? by generationState { null }
    private var cycleCountPreference: Any? by generationState { null }
    private var productionDatePreference: Any? by generationState { null }
    private var firstUseDatePreference: Any? by generationState { null }
    private var designCapacityPreference: Any? by generationState { null }
    private var fullCapacityPreference: Any? by generationState { null }
    private var batteryContext: Context? by generationState { null }

    override fun onPrepareHotReload() {
        restoreNativeHealthRow()
        clearCapturedPreferences()
    }

    fun refreshExistingPage() = HostAccess.onMain {
        if (settingBatteryHealthAlgorithm == PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_OFFICIAL) {
            restoreNativeHealthRow()
        } else {
            refreshHealthRow()
        }
        if (!isFeatureEnabled()) clearCapturedPreferences()
        if (hookParam.isMainProcess) com.takekazex.hypertweak.hook.rules.securitycenter.SecurityCenterPageRefresh.refreshBattery()
    }

    override fun recoverHotReloadHosts() = refreshExistingPage()

    /** Keep the inexpensive host lifecycle hooks early; prepare optional read targets in the background. */
    override val installPolicy: InstallPolicy = InstallPolicy.WHEN_ENABLED

    override fun isFeatureEnabled(): Boolean =
        settingSecurityCenterMoreBatteryInfo ||
            settingBatteryHealthAlgorithm != PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_OFFICIAL

    override fun onHook() {
        if (hookParam.packageName != PACKAGE) return
        if (!isFeatureEnabled()) {
            DebugLog.hookSkippedDebug(TAG, "more battery-protection information", "disabled")
            return
        }

        prepareDexTargets(name = MoreBatteryInfoFeature.id,
            resolve = { resolveReadMethods(hookParam.appInfo?.sourceDir) },
            install = { readMethods = it; refreshBatteryRows() })
        hookPreferenceRemoval()
        hookChargeProtectFragment()
        hookChargeProtectHandler()
        hookChargeProtectHealthUpdate()
    }

    private var readMethods by generationState { BatteryReadMethods() }

    private fun hookPreferenceRemoval() {
        val groupClass = "androidx.preference.PreferenceGroup".toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, "PreferenceGroup.removePreference", "class not found")
            return
        }
        val preferenceClass = "androidx.preference.Preference".toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, "PreferenceGroup.removePreference", "Preference class not found")
            return
        }
        val removePreference = groupClass.declaredMethods.singleOrNull { method ->
            method.name == "removePreference" &&
                method.parameterTypes.contentEquals(arrayOf(preferenceClass))
        } ?: run {
            DebugLog.hookSkipped(TAG, "PreferenceGroup.removePreference", "method not found")
            return
        }

        runCatching {
            removePreference.isAccessible = true
            deoptimize(removePreference)
            removePreference.hook("more_battery_info_keep_rows") {
                before { param ->
                    HookFailurePolicy.open(TAG, "removePreference.before", Unit) {
                        if (!settingSecurityCenterMoreBatteryInfo) return@open
                        val preference = param.args.getOrNull(0) ?: return@open
                        val key = preference.callMethodOrNull("getKey") as? String ?: return@open
                        if (key in KEEP_KEYS) param.result = false
                    }
                }
            }
        }.onFailure {
            DebugLog.hookFailed(TAG, removePreference.toGenericString(), it)
        }
    }

    private fun hookChargeProtectFragment() {
        val fragmentClass = CHARGE_PROTECT_FRAGMENT.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, CHARGE_PROTECT_FRAGMENT, "class not found")
            return
        }
        val onCreatePreferences = CompatibleMethodResolver.find(
            fragmentClass,
            "onCreatePreferences",
            parameterTypes = listOf(Bundle::class.java, String::class.java)
        ) ?: run {
            DebugLog.hookSkipped(TAG, "$CHARGE_PROTECT_FRAGMENT#onCreatePreferences", "method not found")
            return
        }

        runCatching {
            onCreatePreferences.hook("more_battery_info_capture") {
                after { param ->
                    HookFailurePolicy.open(TAG, "onCreatePreferences.after", Unit) {
                        capturePreferences(param.thisObject)
                        refreshBatteryRows()
                    }
                }
            }
        }.onFailure {
            DebugLog.hookFailed(TAG, onCreatePreferences.toGenericString(), it)
        }
    }

    private fun hookChargeProtectHandler() {
        val fragmentClass = CHARGE_PROTECT_FRAGMENT.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, CHARGE_PROTECT_FRAGMENT, "class not found")
            return
        }
        val handleMessage = ChargeProtectHandlerContract.resolve(fragmentClass) ?: run {
            DebugLog.hookSkipped(TAG, "$CHARGE_PROTECT_FRAGMENT handler#handleMessage", "no unique handler field")
            return
        }

        runCatching {
            handleMessage.hook("more_battery_info_refresh") {
                after { param ->
                    HookFailurePolicy.open(TAG, "handleMessage.after", Unit) {
                        val message = param.args.getOrNull(0) as? Message ?: return@open
                        when (message.what) {
                            MSG_REFRESH_BATTERY_INFO -> refreshBatteryRows()
                            MSG_REFRESH_BATTERY_HEALTH -> {
                                captureNativeHealthState()
                                refreshHealthRow()
                            }
                        }
                    }
                }
            }
        }.onFailure {
            DebugLog.hookFailed(TAG, handleMessage.toGenericString(), it)
        }
    }

    private fun hookChargeProtectHealthUpdate() {
        val fragmentClass = CHARGE_PROTECT_FRAGMENT.toClassOrNull() ?: return
        val updateHealth = fragmentClass.declaredMethods.singleOrNull { method ->
            !Modifier.isStatic(method.modifiers) &&
                !method.isSynthetic &&
                method.parameterCount == 0 &&
                method.returnType == Boolean::class.javaPrimitiveType
        } ?: run {
            DebugLog.hookSkipped(TAG, "$CHARGE_PROTECT_FRAGMENT health update", "no unique ()Z method")
            return
        }

        runCatching {
            updateHealth.isAccessible = true
            updateHealth.hook("more_battery_info_health_update") {
                after { param ->
                    HookFailurePolicy.open(TAG, "updateHealth.after", Unit) {
                        if (param.result != true) return@open
                        captureNativeHealthState()
                        refreshHealthRow()
                    }
                }
            }
        }.onFailure {
            DebugLog.hookFailed(TAG, updateHealth.toGenericString(), it)
        }
    }

    private fun capturePreferences(fragment: Any?) {
        if (fragment == null) {
            clearCapturedPreferences()
            return
        }
        batteryContext = fragment.callMethodOrNull("getContext") as? Context
        batteryInfoCategory = findPreference(fragment, BATTERY_INFO_CATEGORY)
        healthPreference = findPreference(fragment, HEALTH_KEY)
        healthTipPreference = findPreference(fragment, HEALTH_LOW_TIP_KEY)
        healthOverridden = false
        nativeHealthText = null
        nativeHealthTipVisible = null
        captureNativeHealthState()
        currentTemperaturePreference = findPreference(fragment, CURRENT_TEMP_KEY)
        cycleCountPreference = findPreference(fragment, CYCLE_COUNT_KEY)
        productionDatePreference = findPreference(fragment, PRODUCTION_DATE_KEY)
        firstUseDatePreference = findPreference(fragment, FIRST_USE_DATE_KEY)
        designCapacityPreference = findPreference(fragment, DESIGN_CAPACITY_KEY)
        fullCapacityPreference = findPreference(fragment, FULL_CAPACITY_KEY)
    }

    private fun findPreference(fragment: Any, key: String): Any? =
        fragment.callMethodOrNull("findPreference", key)

    private fun refreshBatteryRows() {
        val context = batteryContext ?: return
        if (settingSecurityCenterMoreBatteryInfo) {
            ensureDynamicPreferences(context)

            updateDatePreference(
                productionDatePreference,
                resolveBatteryDateText(context, readMethods.manufacturingDate, BATTERY_PROPERTY_MANUFACTURING_DATE, PRODUCTION_DATE_PATHS)
            )
            updateDatePreference(
                firstUseDatePreference,
                resolveBatteryDateText(context, readMethods.firstUsageDate, BATTERY_PROPERTY_FIRST_USAGE_DATE, FIRST_USE_DATE_PATHS)
            )
            updateValuePreference(
                currentTemperaturePreference,
                resolveBatteryTemperatureText(context) ?: EMPTY_VALUE
            )
            updateValuePreference(
                cycleCountPreference,
                resolveCycleCountText() ?: EMPTY_VALUE
            )
            setPreferenceText(
                designCapacityPreference,
                resolveCapacityText(readMethods.designCapacity, DESIGN_CAPACITY_PATHS)
            )
            setPreferenceText(
                fullCapacityPreference,
                resolveCapacityText(readMethods.fullCapacity, FULL_CAPACITY_PATHS)
            )
        }
        refreshHealthRow()
    }

    private fun captureNativeHealthState() {
        val text = healthPreference?.callMethodOrNull("getText") as? CharSequence
        if (!text.isNullOrBlank()) nativeHealthText = text
        val visible = healthTipPreference?.callMethodOrNull("isVisible") as? Boolean
        if (visible != null) nativeHealthTipVisible = visible
    }

    private fun refreshHealthRow() {
        val pref = healthPreference ?: return
        val algorithm = settingBatteryHealthAlgorithm
        if (algorithm == PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_OFFICIAL) {
            restoreNativeHealthRow()
            return
        }
        val percent = BatteryHealthPercentCalculator.calculate(algorithm, readHealthInputs(algorithm)) ?: run {
            restoreNativeHealthRow()
            return
        }
        if (!healthOverridden) captureNativeHealthState()
        pref.callMethodOrNull("setText", formatHealthPercent(percent))
        healthTipPreference?.callMethodOrNull("setVisible", percent < 80)
        healthOverridden = true
        val summary = "algorithm=$algorithm percent=$percent%"
        if (summary != lastLoggedHealthSummary) {
            lastLoggedHealthSummary = summary
            DebugLog.i(TAG, "applied battery health $summary")
        }
    }

    private fun restoreNativeHealthRow() {
        if (!healthOverridden) return
        val pref = healthPreference
        val officialValue = readOfficialUiSoh()
        val text = nativeHealthText ?: officialValue?.let(::formatHealthPercent)
        if (pref != null && text != null) pref.callMethodOrNull("setText", text)
        val tipVisible = nativeHealthTipVisible ?: officialValue?.let { it < 80 }
        if (tipVisible != null) healthTipPreference?.callMethodOrNull("setVisible", tipVisible)
        healthOverridden = false
        lastLoggedHealthSummary = null
    }

    private fun readOfficialUiSoh(): Int? {
        val context = batteryContext ?: return null
        return runCatching {
            Settings.Secure.getInt(context.contentResolver, OFFICIAL_UI_SOH_SETTING, -1)
        }.getOrNull()?.takeIf { it in 1..100 }
    }

    private fun formatHealthPercent(percent: Int): String =
        BidiFormatter.getInstance().unicodeWrap(
            NumberFormat.getPercentInstance().format(percent / 100.0)
        )

    private fun readHealthInputs(algorithm: Int): BatteryHealthPercentCalculator.Inputs {
        val dual = readFirstLine(BATTERY_NUM_PATH)?.trim() == "1"
        val fg1Soh = readSysfsInt("$FG_MASTER/soh")?.takeIf { it in 1..100 }
        val fg2Soh = if (dual) readSysfsInt("$FG_SLAVE/soh")?.takeIf { it in 1..100 } else null
        val fg1Design = readSysfsDouble("$FG_MASTER/design_capacity")
        val fg2Design = if (dual) readSysfsDouble("$FG_SLAVE/design_capacity") else null
        val fg1ChargerFull = readSysfsDouble("$FG_MASTER/charger_full")
        val fg2ChargerFull = if (dual) readSysfsDouble("$FG_SLAVE/charger_full") else null
        val chargeFull = FULL_CAPACITY_PATHS.asSequence().mapNotNull(::readSysfsDouble).firstOrNull()
            ?: readMethods.fullCapacity?.let(::invokeNumeric)
        val chargeFullDesign = DESIGN_CAPACITY_PATHS.asSequence().mapNotNull(::readSysfsDouble).firstOrNull()
            ?: readMethods.designCapacity?.let(::invokeNumeric)
        val batterySoh = if (algorithm == PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_RAW_SOH && fg1Soh == null) {
            resolveMiChargeSoh()
                ?: SOH_FALLBACK_PATHS.asSequence().mapNotNull(::readSysfsInt).firstOrNull { it in 1..100 }
        } else {
            null
        }
        return BatteryHealthPercentCalculator.Inputs(
            dual = dual,
            fg1Soh = fg1Soh,
            fg2Soh = fg2Soh,
            batterySoh = batterySoh,
            fg1Design = fg1Design,
            fg2Design = fg2Design,
            fg1ChargerFull = fg1ChargerFull,
            fg2ChargerFull = fg2ChargerFull,
            chargeFull = chargeFull,
            chargeFullDesign = chargeFullDesign,
        )
    }

    private fun invokeNumeric(method: Method): Double? = when (val value = invokeStatic(method)) {
        is Number -> value.toDouble()
        is String -> value.trim().toDoubleOrNull()
        else -> null
    }

    private fun readSysfsInt(path: String): Int? = readFirstLine(path)?.trim()?.toIntOrNull()

    private fun readSysfsDouble(path: String): Double? = readFirstLine(path)?.trim()?.toDoubleOrNull()

    private fun resolveMiChargeSoh(): Int? = runCatching {
        val miChargeClass = "miui.util.IMiCharge".toClassOrNull() ?: return@runCatching null
        val instance = HostAccess.requirePublicMethod(miChargeClass, "getInstance", accessible = false).invoke(null)
            ?: return@runCatching null
        HostAccess.requirePublicMethod(miChargeClass, "getBatterySoh", accessible = false).invoke(instance)
            ?.toString()?.trim()?.toIntOrNull()
    }.getOrNull()?.takeIf { it in 1..100 }

    private fun ensureDynamicPreferences(context: Context) {
        val category = batteryInfoCategory ?: return
        val nextOrder = resolveNextPreferenceOrder(category)
        if (designCapacityPreference == null) {
            designCapacityPreference = newTextPreference(
                category,
                context,
                DESIGN_CAPACITY_KEY,
                localizedTitle("设计容量", "Design capacity"),
                nextOrder
            )
        }
        if (fullCapacityPreference == null) {
            fullCapacityPreference = newTextPreference(
                category,
                context,
                FULL_CAPACITY_KEY,
                localizedTitle("满充容量", "Full-charge capacity"),
                nextOrder + 1
            )
        }
    }

    private fun newTextPreference(
        category: Any,
        context: Context,
        key: String,
        title: String,
        order: Int
    ): Any? {
        val preferenceClass = "miuix.preference.TextPreference".toClassOrNull() ?: return null
        val constructor = HostSelect.constructor(preferenceClass) { params(Context::class.java) } ?: return null
        return runCatching {
            constructor.isAccessible = true
            val preference = constructor.newInstance(context)
            preference.callMethodOrNull("setKey", key)
            preference.callMethodOrNull("setTitle", title)
            preference.callMethodOrNull("setClickable", false)
            preference.callMethodOrNull("setTouchAnimationEnable", false)
            preference.callMethodOrNull("setOrder", order)
            category.callMethodOrNull("addPreference", preference)
            preference
        }.onFailure {
            DebugLog.w(TAG, "failed to create dynamic preference $key", it)
        }.getOrNull()
    }

    private fun resolveNextPreferenceOrder(category: Any): Int {
        val count = category.callMethodOrNull("getPreferenceCount") as? Int ?: return 1000
        var maxOrder = Int.MIN_VALUE
        for (index in 0 until count) {
            val preference = category.callMethodOrNull("getPreference", index) ?: continue
            val order = preference.callMethodOrNull("getOrder") as? Int ?: continue
            maxOrder = maxOf(maxOrder, order)
        }
        return when {
            maxOrder == Int.MIN_VALUE -> count + 100
            maxOrder >= Int.MAX_VALUE - 2 -> Int.MAX_VALUE - 2
            else -> maxOrder + 1
        }
    }

    private fun resolveBatteryDateText(
        context: Context,
        officialMethod: Method?,
        fallbackProperty: Int,
        sysfsPaths: List<String>
    ): String? {
        val official = officialMethod?.let { invokeStatic(it)?.toString() }
        formatBatteryDate(official)?.let { return it }

        val manager = runCatching { context.getSystemService(BatteryManager::class.java) }.getOrNull()
        val seconds = runCatching { manager?.getLongProperty(fallbackProperty) ?: 0L }.getOrDefault(0L)
        if (seconds > 0) formatBatteryDate(secondsToDate(seconds))?.let { return it }

        return sysfsPaths.asSequence()
            .mapNotNull(::readFirstLine)
            .mapNotNull(::formatBatteryDate)
            .firstOrNull()
    }

    private fun formatBatteryDate(candidate: String?): String? {
        val value = candidate?.trim() ?: return null
        if (value.length != 8 || !value.all(Char::isDigit) || value == "00000000" || value == "99999999") {
            return null
        }
        return runCatching {
            val parser = SimpleDateFormat(DATE_FORMAT, Locale.US).apply { isLenient = false }
            val date = parser.parse(value) ?: return@runCatching null
            val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "yMMM")
            SimpleDateFormat(pattern, Locale.getDefault()).format(date)
        }.getOrNull()
    }

    private fun secondsToDate(seconds: Long): String? = runCatching {
        SimpleDateFormat(DATE_FORMAT, Locale.US).format(Date(seconds * 1000L))
    }.getOrNull()

    private fun resolveCapacityText(method: Method?, sysfsPaths: List<String>): String {
        val official = method?.let { invokeStatic(it) }?.let { value ->
            when (value) {
                is Number -> value.toLong()
                is String -> value.toLongOrNull()
                else -> null
            }
        }
        val raw = official ?: sysfsPaths.asSequence()
            .mapNotNull(::readFirstLine)
            .mapNotNull(String::toLongOrNull)
            .firstOrNull { it > 0 }
        if (raw == null || raw <= 0) return EMPTY_VALUE
        val milliampHours = if (raw > 100_000) raw / 1000 else raw
        return "$milliampHours mAh"
    }

    private fun invokeStatic(method: Method): Any? = runCatching {
        method.isAccessible = true
        method.invoke(null)
    }.getOrNull()

    private fun setPreferenceText(preference: Any?, text: String) {
        preference?.callMethodOrNull("setText", text)
    }

    private fun updateDatePreference(preference: Any?, text: String?) {
        if (preference == null) return
        preference.callMethodOrNull("setVisible", !text.isNullOrBlank())
        text?.let { setPreferenceText(preference, it) }
    }

    private fun updateValuePreference(preference: Any?, text: String) {
        if (preference == null) return
        preference.callMethodOrNull("setVisible", true)
        setPreferenceText(preference, text)
    }

    private fun resolveBatteryTemperatureText(context: Context): String? {
        val tenthsCelsius = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?.getIntExtra("temperature", Int.MIN_VALUE)
                ?.takeUnless { it == Int.MIN_VALUE }
        }.getOrNull()
        if (tenthsCelsius != null && tenthsCelsius != 0) {
            return formatTemperature(tenthsCelsius / 10.0)
        }

        return TEMPERATURE_PATHS.asSequence()
            .mapNotNull(::readFirstLine)
            .mapNotNull(String::toDoubleOrNull)
            .map { raw -> if (kotlin.math.abs(raw) >= 10_000) raw / 1000.0 else raw / 10.0 }
            .firstOrNull()
            ?.let(::formatTemperature)
    }

    private fun formatTemperature(celsius: Double): String =
        String.format(Locale.getDefault(), "%.1f °C", celsius)

    private fun resolveCycleCountText(): String? {
        val cycle = CYCLE_COUNT_PATHS.asSequence()
            .mapNotNull(::readFirstLine)
            .mapNotNull(String::toIntOrNull)
            .firstOrNull { it >= 0 }
            ?: resolveMiChargeCycleCount()
            ?: return null
        return if (Locale.getDefault().language == "zh") "$cycle 次" else "$cycle cycles"
    }

    private fun resolveMiChargeCycleCount(): Int? = runCatching {
        val miChargeClass = "miui.util.IMiCharge".toClassOrNull() ?: return@runCatching null
        val instance = HostAccess.requirePublicMethod(miChargeClass, "getInstance", accessible = false).invoke(null) ?: return@runCatching null
        HostAccess.requirePublicMethod(miChargeClass, "getBatteryCycleCount", accessible = false).invoke(instance)?.toString()?.toIntOrNull()
    }.getOrNull()?.takeIf { it >= 0 }

    private fun localizedTitle(chinese: String, english: String): String =
        if (Locale.getDefault().language == "zh") chinese else english

    private fun readFirstLine(path: String): String? = runCatching {
        val file = File(path)
        if (!file.exists()) null else file.bufferedReader().use { it.readLine() }
    }.getOrNull()

    /**
     * Cached resolution of the four battery read methods.
     *
     * Each is an independent zero-argument static method, so the whole set is four descriptors.
     * This scan used to run in every Security Center process on the main thread - five times per
     * boot, 431-1416 ms each, 4.7 s total (measured 2026-10-24).
     */
    private fun resolveReadMethods(apkPath: String?): BatteryReadMethods {
        val path = apkPath ?: return BatteryReadMethods()
        return DexRuntime.resolve(
            feature = MoreBatteryInfoFeature,
            apkPath = path,
            cacheDir = dexCacheDirectory,
            cacheEmpty = true,
            appInfo = hookParam.appInfo,
            compute = MoreBatteryInfoCache::descriptors,
            decode = { stored, _ -> MoreBatteryInfoCache.decode(stored, classLoader) },
        ) ?: BatteryReadMethods()
    }

    private fun clearCapturedPreferences() {
        batteryInfoCategory = null
        healthPreference = null
        healthTipPreference = null
        nativeHealthText = null
        nativeHealthTipVisible = null
        healthOverridden = false
        lastLoggedHealthSummary = null
        currentTemperaturePreference = null
        cycleCountPreference = null
        productionDatePreference = null
        firstUseDatePreference = null
        designCapacityPreference = null
        fullCapacityPreference = null
        batteryContext = null
    }

    internal data class BatteryReadMethods(
        val manufacturingDate: Method? = null,
        val firstUsageDate: Method? = null,
        val fullCapacity: Method? = null,
        val designCapacity: Method? = null
    )
}
