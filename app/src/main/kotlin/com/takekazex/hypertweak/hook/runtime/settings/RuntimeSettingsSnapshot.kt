package com.takekazex.hypertweak.hook.runtime.settings

import com.takekazex.hypertweak.hook.nativebridge.NativeRuleStateSnapshot
import com.takekazex.hypertweak.settings.contract.BottomCornerActions
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsGroups

/** Complete committed registered settings subset; omitted keys mean defaults, not cached remote values. */
internal data class RuntimeSettingsSnapshot(val revision: Long, val values: Map<String, Any>,
    val groups: Set<String> = RuntimeSettingsGroups.affected(null)) {
    companion object {
        fun owns(key: String): Boolean = RuntimeSettingsGroups.owns(key)
        fun read(revision: Long, source: Map<String, *>, groups: Set<String> = RuntimeSettingsGroups.affected(null)): RuntimeSettingsSnapshot? {
            if (revision <= 0 || groups.isEmpty() || !RuntimeSettingsGroups.affected(null).containsAll(groups)) return null
            val values = LinkedHashMap<String, Any>()
            var size = 0
            for ((key, raw) in source) {
                if (RuntimeSettingsGroups.owners(key).none(groups::contains)) continue
                if (key in RuntimeSettingsGroups.strictBooleanKeys && raw !is Boolean) return null
                val value = when (raw) {
                    is Boolean, is Int, is Long -> raw
                    is Float -> raw.takeIf { it.isFinite() } ?: return null
                    is String -> raw.takeIf { it.length <= 131072 } ?: return null
                    is Set<*> -> raw.takeIf { it.size <= 1024 && it.all { v -> v is String } }
                        ?.map { it as String }?.toSet() ?: return null
                    else -> return null
                }
                size += key.length + value.toString().length
                if (values.size >= 512 || size > 262144) return null
                values[key] = value
            }
            if (RuntimeSettingsGroups.SCREENSHOT in groups &&
                com.takekazex.hypertweak.settings.contract.ScreenshotSettingsSnapshot.read(revision, values) == null) return null
            if (RuntimeSettingsGroups.NATIVE in groups && NativeRuleStateSnapshot.read { values } == null) return null
            if (RuntimeSettingsGroups.BACK in groups && BackGestureSettingsSnapshot.read(values) == null) return null
            val bottomCorners = values[PlatformSettingsKeys.KEY_BOTTOM_CORNER_ACTIONS]
            if (bottomCorners != null && (bottomCorners !is Int || !BottomCornerActions.valid(bottomCorners))) return null
            for (key in listOf(PlatformSettingsKeys.KEY_BOTTOM_CORNER_LEFT_ACTION, PlatformSettingsKeys.KEY_BOTTOM_CORNER_RIGHT_ACTION)) {
                val spec = values[key]
                if (spec != null && (spec !is String || !BottomCornerActions.validSpec(spec))) return null
            }
            val powerAction = values[PlatformSettingsKeys.KEY_POWER_BUTTON_ACTION]
            if (powerAction != null && (powerAction !is Int || powerAction !in 0..3)) return null
            val wifiEntryPos = values[PlatformSettingsKeys.KEY_WIFI_SAVED_NETWORKS_ENTRY_POSITION]
            if (wifiEntryPos != null && (wifiEntryPos !is Int || wifiEntryPos !in 0..2)) return null
            val moduleEntryPos = values[PlatformSettingsKeys.KEY_SHOW_IN_SETTINGS_POSITION]
            if (moduleEntryPos != null && (moduleEntryPos !is Int || moduleEntryPos !in 0..1)) return null
            val cameraKeys = com.takekazex.hypertweak.settings.contract.CameraSettingsKeys
            if (cameraKeys.stringKeys.any { values[it]?.let { value -> value !is String } == true }) return null
            val imeStyle = values[PlatformSettingsKeys.KEY_AOSP_IME_RAISE_STYLE]
            if (imeStyle != null && (imeStyle !is Int || imeStyle !in 0..1)) return null
            val imePackages = values[PlatformSettingsKeys.KEY_AOSP_IME_PACKAGES]
            if (imePackages != null && imePackages !is Set<*>) return null
            for (key in listOf(PlatformSettingsKeys.KEY_AOSP_IME_NAV_BAR_START, PlatformSettingsKeys.KEY_AOSP_IME_NAV_BAR_END)) {
                val button = values[key]
                if (button != null && button !is String) return null
            }
            val predictionLimit = values[PlatformSettingsKeys.KEY_SECURITY_CENTER_DOCK_PREDICT_LIMIT]
            if (predictionLimit != null && (predictionLimit !is Int || predictionLimit !in 0..15)) return null
            for (key in listOf(PlatformSettingsKeys.KEY_SECURITY_CENTER_LOW_BATTERY_MODE,
                PlatformSettingsKeys.KEY_SECURITY_CENTER_PERMISSION_WARNING_MODE,
                PlatformSettingsKeys.KEY_SECURITY_CENTER_ANTI_PEEPING_MODE,
                PlatformSettingsKeys.KEY_SECURITY_CENTER_SIDEBAR_MODE)) {
                val mode = values[key]
                if (mode != null && (mode !is Int || mode !in 0..2)) return null
            }
            return RuntimeSettingsSnapshot(revision, values.toMap(), groups.toSet())
        }
    }
    fun mutate(key: String, value: Any, revision: Long): RuntimeSettingsSnapshot? =
        if (RuntimeSettingsGroups.owners(key).none(groups::contains) || revision <= this.revision) null else read(revision, values + (key to value), groups)
}

internal class RuntimeSettingsLedger {
    @Volatile private var snapshot: RuntimeSettingsSnapshot? = null
    fun owns(key: String): Boolean = snapshot?.groups?.let { groups -> RuntimeSettingsGroups.owners(key).any(groups::contains) } == true
    fun latest(): RuntimeSettingsSnapshot? = snapshot
    fun value(key: String): Any? = snapshot?.values?.get(key)
    fun changedGroups(next: RuntimeSettingsSnapshot): Set<String> = snapshot?.let {
        RuntimeSettingsGroups.changed(it.values, next.values) + (next.groups - it.groups)
    } ?: next.groups

    /**
     * The committed keys whose values actually changed (including removals). Empty means a
     * full application: new scopes can own default/absent keys that have no value diff.
     */
    fun changedKeys(next: RuntimeSettingsSnapshot): Set<String> = snapshot?.let { previous ->
        if ((next.groups - previous.groups).isNotEmpty()) return emptySet()
        val keys = LinkedHashSet<String>()
        for (key in previous.values.keys + next.values.keys) {
            if (key == "prefs_epoch" || key == PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION) continue
            if (previous.values[key] != next.values[key]) keys += key
        }
        keys
    } ?: emptySet()
    @Synchronized fun accept(next: RuntimeSettingsSnapshot): Boolean {
        if (snapshot?.revision?.let { next.revision <= it } == true) return false
        snapshot = next
        return true
    }
    fun save(): Array<Any>? = snapshot?.let { arrayOf(it.revision, HashMap(it.values), ArrayList(it.groups)) }
    fun restore(saved: Any?) {
        val data = saved as? Array<*> ?: return
        val revision = data.getOrNull(0) as? Long ?: return
        val raw = data.getOrNull(1) as? Map<*, *> ?: return
        if (raw.keys.any { it !is String }) return
        val saved = if (data.size == 2) setOf(RuntimeSettingsGroups.ICONS, RuntimeSettingsGroups.ISLANDS)
            else (data.getOrNull(2) as? List<*>)?.takeIf { it.all { value -> value is String } }?.filterIsInstance<String>()?.toSet() ?: return
        // An older generation may carry a group this build retired; its keys have no owner here.
        val groups = saved intersect RuntimeSettingsGroups.affected(null)
        @Suppress("UNCHECKED_CAST") // Keys were verified as String immediately above.
        RuntimeSettingsSnapshot.read(revision, raw as Map<String, *>, groups)?.let(::accept)
    }
}
