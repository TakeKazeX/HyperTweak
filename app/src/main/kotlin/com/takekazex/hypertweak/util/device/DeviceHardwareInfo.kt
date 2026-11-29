package com.takekazex.hypertweak.util.device

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.MediaDrm
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.text.format.Formatter
import android.view.Display
import android.view.WindowManager
import com.takekazex.hypertweak.R
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.hypot

/**
 * One foreground snapshot, grouped into the device page's tabs. No polling, device tables or
 * mutable global cache. Everything here is readable from the app's own SELinux domain; values that
 * need root are left as placeholders and filled by [withIdentity] from [HardwareIdentityReader].
 * The SoC commercial name is the only table lookup ([SocCommercialNames]); the system has no source.
 */
object DeviceHardwareInfo {
    data class Tab(val title: String, val sections: List<BatteryInfoReader.Section>)

    private fun line(path: String): String? = runCatching {
        File(path).bufferedReader().use { it.readLine()?.trim()?.takeIf(String::isNotEmpty) }
    }.getOrNull()

    private fun property(key: String): String? = runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
            .invoke(null, key)?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != "unknown" }
    }.getOrNull()

    private fun known(value: String?): String? = value?.trim()?.takeUnless { it.isEmpty() || it == Build.UNKNOWN }

    internal fun fileSystem(mounts: Sequence<String>, path: String): String? = mounts.mapNotNull {
        val parts = it.split(Regex("\\s+"))
        if (parts.size >= 3 && (path == parts[1] || path.startsWith(parts[1].trimEnd('/') + "/")))
            parts[1] to parts[2] else null
    }.maxByOrNull { it.first.length }?.second

    private fun ghz(khz: Long): String = String.format(Locale.US, "%.2f", khz / 1_000_000.0)

    /** `cpufreq/policyN` → "CPU0–5 · 0.38–3.63 GHz · walt". */
    internal fun cpuCluster(related: String?, minKhz: Long?, maxKhz: Long?, governor: String?): String? {
        val cpus = related?.trim()?.split(Regex("\\s+"))?.mapNotNull(String::toIntOrNull)?.sorted()
            ?.takeIf { it.isNotEmpty() } ?: return null
        val name = when {
            cpus.size == 1 -> "CPU${cpus[0]}"
            cpus.last() - cpus.first() + 1 == cpus.size -> "CPU${cpus.first()}–${cpus.last()}"
            else -> cpus.joinToString(",") { "CPU$it" }
        }
        val min = minKhz?.takeIf { it > 0 }
        val max = maxKhz?.takeIf { it > 0 }
        val freq = when {
            min != null && max != null && min < max -> "${ghz(min)}–${ghz(max)} GHz"
            max != null -> "${ghz(max)} GHz"
            else -> null
        }
        return listOfNotNull(name, freq, governor?.trim()?.takeIf(String::isNotEmpty)).joinToString(" · ")
    }

    /** `VK_MAKE_API_VERSION` packing used by `FEATURE_VULKAN_HARDWARE_VERSION`. */
    internal fun vulkanVersion(packed: Int): String? = packed.takeIf { it > 0 }
        ?.let { "${it ushr 22 and 0x7f}.${it ushr 12 and 0x3ff}.${it and 0xfff}" }

    /** `/proc/meminfo` → kB values by key. */
    internal fun memInfo(lines: Sequence<String>): Map<String, Long> = lines.mapNotNull { line ->
        val parts = line.split(':', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        val kb = parts[1].trim().removeSuffix("kB").trim().toLongOrNull() ?: return@mapNotNull null
        parts[0].trim() to kb
    }.toMap()

    private val WIDEVINE = UUID.fromString("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed")

    /** Widevine device ID (hex) and security level; one short-lived session, closed on return. */
    private fun widevine(): Pair<String?, String?> = runCatching {
        MediaDrm(WIDEVINE).use { drm ->
            val id = runCatching { drm.getPropertyByteArray(MediaDrm.PROPERTY_DEVICE_UNIQUE_ID) }.getOrNull()
                ?.takeIf { it.isNotEmpty() }?.joinToString("") { "%02x".format(it) }
            id to runCatching { drm.getPropertyString("securityLevel") }.getOrNull()
        }
    }.getOrDefault(null to null)

    internal fun withIdentity(context: Context, tabs: List<Tab>, identity: HardwareIdentityReader.Reading): List<Tab> {
        val labels = mapOf(
            R.string.device_lbl_panel to "panel", R.string.device_lbl_panel_vendor to "panel_vendor",
            R.string.device_lbl_flash_vendor to "flash_vendor", R.string.device_lbl_flash_model to "flash_model",
            R.string.device_lbl_flash_life to "flash_life", R.string.device_lbl_flash_spec to "flash_spec",
            R.string.device_lbl_memory_vendor to "dram_vendor", R.string.device_lbl_memory_type to "dram_type",
            R.string.device_lbl_memory_revision to "dram_revision",
            R.string.device_lbl_touch_vendor to "touch_vendor", R.string.device_lbl_touch_model to "touch_model",
            R.string.device_lbl_fp_vendor to "fp_vendor", R.string.device_lbl_fp_module to "fp_module",
            R.string.device_lbl_gpu_freq to "gpu_cur", R.string.device_lbl_gpu_range to "gpu_range",
            R.string.device_lbl_gpu_table to "gpu_table", R.string.device_lbl_ddr_max to "ddr_max",
            R.string.device_lbl_ddr_table to "ddr_table", R.string.device_lbl_zram_algo to "zram_algo",
            R.string.device_lbl_soc_machine to "soc_machine", R.string.device_lbl_soc_sku to "soc_sku",
            R.string.device_lbl_soc_revision to "soc_revision",
            R.string.device_lbl_serial to "serial", R.string.device_lbl_cpuid to "cpuid",
            R.string.device_lbl_chip_serial to "chip_serial", R.string.device_lbl_imei1 to "imei1",
            R.string.device_lbl_imei2 to "imei2", R.string.device_lbl_wifi_mac to "wifi_mac",
            R.string.device_lbl_wifi_factory_mac to "wifi_factory_mac", R.string.device_lbl_bt_mac to "bt_mac"
        ).mapKeys { context.getString(it.key) }
        return tabs.map { tab -> tab.copy(sections = tab.sections.map { section -> section.copy(rows = section.rows.map { row ->
            labels[row.label]?.let { key -> identity.values[key]?.let { value ->
                val shown = if (key == "panel_vendor" && value.endsWith(" (P11U)"))
                    context.getString(R.string.device_vendor_model_match_fmt, value.removeSuffix(" (P11U)")) else value
                row.copy(value = shown)
            } } ?: row
        }) }) }
    }

    // Identifiers are the point of this page; ANDROID_ID is the app-scoped value Android hands to us.
    @SuppressLint("HardwareIds")
    fun read(context: Context): List<Tab> {
        val unavailable = context.getString(R.string.battery_unavailable)
        fun row(label: Int, read: () -> String?) = BatteryInfoReader.Row(
            context.getString(label), runCatching(read).getOrNull()?.takeIf(String::isNotBlank) ?: unavailable
        )
        fun bytes(value: Long) = value.takeIf { it > 0 }?.let { Formatter.formatFileSize(context, it) }
        fun section(title: Int, vararg rows: BatteryInfoReader.Row) =
            BatteryInfoReader.Section(context.getString(title), rows.toList())
        fun tab(title: Int, vararg sections: BatteryInfoReader.Section) = Tab(context.getString(title), sections.toList())
        fun flag(value: Boolean?) = value?.let {
            context.getString(if (it) R.string.device_val_supported else R.string.device_val_unsupported)
        }
        val display = runCatching {
            context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        }.getOrNull()
        val activityManager = runCatching { context.getSystemService(ActivityManager::class.java) }.getOrNull()
        val memory = runCatching {
            ActivityManager.MemoryInfo().also { activityManager?.getMemoryInfo(it) }
        }.getOrNull()
        val memInfo = runCatching {
            File("/proc/meminfo").bufferedReader().use { memInfo(it.lineSequence()) }
        }.getOrDefault(emptyMap())
        val storage = runCatching { StatFs(Environment.getDataDirectory().absolutePath) }.getOrNull()
        val (widevineId, widevineLevel) = widevine()
        return listOf(
            tab(R.string.device_tab_system,
                section(R.string.device_sec_device,
                    row(R.string.device_lbl_market_name) { property("ro.product.marketname") ?: known(Build.MODEL) },
                    row(R.string.device_lbl_model) { known(Build.MODEL) },
                    row(R.string.device_lbl_codename) { known(Build.DEVICE) },
                    row(R.string.device_lbl_brand) {
                        listOfNotNull(known(Build.BRAND), known(Build.MANUFACTURER)).distinct().joinToString(" · ")
                    },
                    row(R.string.device_lbl_region) {
                        listOfNotNull(property("ro.miui.region"), property("ro.boot.hwc")).distinct().joinToString(" · ")
                    },
                    row(R.string.device_lbl_hw_version) {
                        listOfNotNull(property("ro.boot.hwversion"), property("ro.boot.hwlevel")).joinToString(" · ")
                    }),
                section(R.string.device_sec_software,
                    row(R.string.device_lbl_os_version) {
                        property("ro.mi.os.version.incremental") ?: known(Build.VERSION.INCREMENTAL)
                    },
                    row(R.string.device_lbl_android) { "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})" },
                    row(R.string.device_lbl_security_patch) { known(Build.VERSION.SECURITY_PATCH) },
                    row(R.string.device_lbl_vendor_patch) { property("ro.vendor.build.security_patch") },
                    row(R.string.device_lbl_build_id) { known(Build.DISPLAY) ?: known(Build.ID) },
                    row(R.string.device_lbl_build_date) {
                        Build.TIME.takeIf { it > 0 }?.let {
                            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT,
                                context.resources.configuration.locales[0]).format(Date(it))
                        }
                    },
                    row(R.string.device_lbl_build_type) { listOfNotNull(known(Build.TYPE), known(Build.TAGS)).joinToString(" · ") },
                    row(R.string.device_lbl_fingerprint) { known(Build.FINGERPRINT) },
                    row(R.string.device_lbl_kernel) { System.getProperty("os.version") },
                    row(R.string.device_lbl_baseband) {
                        known(Build.getRadioVersion())?.split(',')?.map(String::trim)?.distinct()?.joinToString("\n")
                    },
                    row(R.string.device_lbl_uptime) {
                        val minutes = SystemClock.elapsedRealtime() / 60_000
                        context.getString(R.string.device_uptime_fmt, minutes / 1440, minutes / 60 % 24, minutes % 60)
                    }),
                section(R.string.device_sec_boot,
                    row(R.string.device_lbl_verified_boot) { property("ro.boot.verifiedbootstate") },
                    row(R.string.device_lbl_bootloader) {
                        when (property("ro.boot.flash.locked")) {
                            "1" -> context.getString(R.string.device_val_locked)
                            "0" -> context.getString(R.string.device_val_unlocked)
                            else -> null
                        }
                    },
                    row(R.string.device_lbl_vbmeta) { property("ro.boot.vbmeta.device_state") },
                    row(R.string.device_lbl_slot) { property("ro.boot.slot_suffix")?.removePrefix("_")?.uppercase(Locale.ROOT) },
                    row(R.string.device_lbl_ab) { property("ro.build.ab_update")?.let { flag(it == "true") } },
                    row(R.string.device_lbl_treble) { property("ro.treble.enabled")?.let { flag(it == "true") } },
                    row(R.string.device_lbl_widevine_level) { widevineLevel }),
                section(R.string.device_sec_identifiers,
                    row(R.string.device_lbl_serial) { null },
                    row(R.string.device_lbl_imei1) { null },
                    row(R.string.device_lbl_imei2) { null },
                    row(R.string.device_lbl_wifi_factory_mac) { null },
                    row(R.string.device_lbl_wifi_mac) { null },
                    row(R.string.device_lbl_bt_mac) { null },
                    row(R.string.device_lbl_cpuid) { null },
                    row(R.string.device_lbl_chip_serial) { null },
                    row(R.string.device_lbl_android_id) {
                        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
                    },
                    row(R.string.device_lbl_widevine_id) { widevineId },
                    row(R.string.device_lbl_boot_id) { line("/proc/sys/kernel/random/boot_id") })),
            tab(R.string.device_tab_display,
                section(R.string.device_sec_display,
                    row(R.string.device_lbl_resolution) { display?.mode?.let { "${it.physicalWidth} × ${it.physicalHeight}" } },
                    row(R.string.device_lbl_physical_size) {
                        val metrics = context.resources.displayMetrics
                        display?.mode?.takeIf { metrics.xdpi > 0 && metrics.ydpi > 0 }?.let {
                            context.getString(R.string.device_inch_fmt,
                                hypot(it.physicalWidth / metrics.xdpi, it.physicalHeight / metrics.ydpi))
                        }
                    },
                    row(R.string.device_lbl_window) {
                        context.getSystemService(WindowManager::class.java)?.currentWindowMetrics?.bounds?.let { "${it.width()} × ${it.height()} px" }
                    },
                    row(R.string.device_lbl_density) { "${context.resources.displayMetrics.densityDpi} dpi" },
                    row(R.string.device_lbl_logical_width) { "${context.resources.configuration.screenWidthDp} dp" },
                    row(R.string.device_lbl_refresh) { display?.refreshRate?.let { String.format(Locale.US, "%.1f Hz", it) } },
                    row(R.string.device_lbl_modes) { display?.supportedModes?.map { it.refreshRate }?.distinct()?.sorted()
                        ?.takeIf { it.isNotEmpty() }?.joinToString(" / ") { String.format(Locale.US, "%.1f Hz", it) } },
                    row(R.string.device_lbl_wide_color) { flag(display?.isWideColorGamut) },
                    row(R.string.device_lbl_hdr) {
                        val types = display?.mode?.supportedHdrTypes
                        if (types != null && types.isEmpty()) context.getString(R.string.device_hdr_none)
                        else types?.joinToString(" / ") { when (it) {
                            1 -> "Dolby Vision"; 2 -> "HDR10"; 3 -> "HLG"; 4 -> "HDR10+"; else -> it.toString()
                        } }
                    },
                    row(R.string.device_lbl_hdr_luminance) {
                        display?.hdrCapabilities?.desiredMaxLuminance?.takeIf { it > 0 }
                            ?.let { String.format(Locale.US, "%.0f nits", it) }
                    },
                    row(R.string.device_lbl_panel_vendor) { null },
                    row(R.string.device_lbl_panel) { null },
                    row(R.string.device_lbl_brightness) {
                        Settings.System.getString(context.contentResolver, "screen_brightness_float")
                            ?: Settings.System.getString(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
                    }),
                section(R.string.device_sec_input,
                    row(R.string.device_lbl_touch_vendor) { null },
                    row(R.string.device_lbl_touch_model) { null },
                    row(R.string.device_lbl_fp_vendor) { null },
                    row(R.string.device_lbl_fp_module) { null })),
            tab(R.string.device_tab_storage,
                section(R.string.device_sec_memory,
                    row(R.string.device_lbl_total) { memory?.totalMem?.let(::bytes) },
                    row(R.string.device_lbl_available) { memory?.availMem?.let(::bytes) },
                    row(R.string.device_lbl_low_memory) { memory?.threshold?.let(::bytes) },
                    row(R.string.device_lbl_swap_total) { memInfo["SwapTotal"]?.let { bytes(it * 1024) } },
                    row(R.string.device_lbl_swap_free) { memInfo["SwapFree"]?.let { bytes(it * 1024) } },
                    row(R.string.device_lbl_zram_algo) { null },
                    row(R.string.device_lbl_heap) {
                        activityManager?.let { context.getString(R.string.device_heap_fmt, it.memoryClass, it.largeMemoryClass) }
                    },
                    row(R.string.device_lbl_memory_vendor) { null },
                    row(R.string.device_lbl_memory_type) { null },
                    row(R.string.device_lbl_memory_revision) { null },
                    row(R.string.device_lbl_ddr_max) { null },
                    row(R.string.device_lbl_ddr_table) { null }),
                section(R.string.device_sec_storage,
                    row(R.string.device_lbl_total) { storage?.totalBytes?.let(::bytes) },
                    row(R.string.device_lbl_available) { storage?.availableBytes?.let { Formatter.formatFileSize(context, it) } },
                    row(R.string.device_lbl_used) { storage?.let { Formatter.formatFileSize(context, it.totalBytes - it.freeBytes) } },
                    row(R.string.device_lbl_encryption) { property("ro.crypto.state") },
                    row(R.string.device_lbl_encryption_type) { property("ro.crypto.type") },
                    row(R.string.device_lbl_filesystem) {
                        File("/proc/mounts").bufferedReader().use { fileSystem(it.lineSequence(), "/data") }
                    },
                    row(R.string.device_lbl_flash_vendor) { null },
                    row(R.string.device_lbl_flash_model) { null },
                    row(R.string.device_lbl_flash_spec) { null },
                    row(R.string.device_lbl_flash_life) { null })),
            tab(R.string.device_tab_soc,
                section(R.string.device_sec_soc,
                    row(R.string.device_lbl_soc_name) { SocCommercialNames.of(known(Build.SOC_MODEL)) },
                    row(R.string.device_lbl_soc) { known(Build.SOC_MODEL) },
                    row(R.string.device_lbl_soc_vendor) { known(Build.SOC_MANUFACTURER) },
                    row(R.string.device_lbl_soc_family) { line("/sys/devices/soc0/family") },
                    row(R.string.device_lbl_soc_id) { line("/sys/devices/soc0/soc_id") },
                    row(R.string.device_lbl_soc_machine) { null },
                    row(R.string.device_lbl_soc_sku) { null },
                    row(R.string.device_lbl_soc_revision) { null },
                    row(R.string.device_lbl_platform) { property("ro.board.platform") },
                    row(R.string.device_lbl_abi) { Build.SUPPORTED_ABIS.takeIf { it.isNotEmpty() }?.joinToString(" / ") },
                    row(R.string.device_lbl_cpu_count) { Runtime.getRuntime().availableProcessors().toString() },
                    row(R.string.device_lbl_cpu) {
                        File("/sys/devices/system/cpu/cpufreq").listFiles()
                            ?.mapNotNull { node -> node.name.removePrefix("policy").toIntOrNull()?.let { it to node.path } }
                            ?.sortedBy { it.first }
                            ?.mapNotNull { (_, path) ->
                                cpuCluster(line("$path/related_cpus"), line("$path/cpuinfo_min_freq")?.toLongOrNull(),
                                    line("$path/cpuinfo_max_freq")?.toLongOrNull(), line("$path/scaling_governor"))
                            }?.takeIf { it.isNotEmpty() }?.joinToString("\n")
                    }),
                section(R.string.device_sec_gpu,
                    row(R.string.device_lbl_gpu) { line("/sys/class/kgsl/kgsl-3d0/gpu_model") },
                    row(R.string.device_lbl_gpu_range) { null },
                    row(R.string.device_lbl_gpu_freq) { null },
                    row(R.string.device_lbl_gpu_table) { null },
                    row(R.string.device_lbl_gles) { activityManager?.deviceConfigurationInfo?.glEsVersion },
                    row(R.string.device_lbl_vulkan) {
                        context.packageManager.systemAvailableFeatures
                            .firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }
                            ?.version?.let(::vulkanVersion)
                    }))
        )
    }
}
