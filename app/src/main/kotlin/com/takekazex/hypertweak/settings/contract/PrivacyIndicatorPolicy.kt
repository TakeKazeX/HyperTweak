package com.takekazex.hypertweak.settings.contract

internal object PrivacyIndicatorPolicy {
    const val MODE_DEFAULT = 0
    const val MODE_CONTROL_CENTER_ONLY = 1
    const val MODE_STATUS_BAR_ONLY = 2

    fun normalizeMode(value: Int): Int =
        if (value in MODE_DEFAULT..MODE_STATUS_BAR_ONLY) value else MODE_DEFAULT

    fun normalizeExcludedApps(values: Collection<String>): Set<String> =
        values.asSequence().map(String::trim).filter(String::isNotEmpty).toSet()

    fun isHookActive(mode: Int, excludedApps: Set<String>): Boolean =
        normalizeMode(mode) != MODE_DEFAULT || excludedApps.isNotEmpty()

    fun shouldSuppressControlCenter(mode: Int): Boolean =
        normalizeMode(mode) == MODE_STATUS_BAR_ONLY

    fun shouldSuppressStatusBar(
        mode: Int,
        excludedApps: Set<String>,
        activePackages: Set<String>,
    ): Boolean {
        if (normalizeMode(mode) == MODE_CONTROL_CENTER_ONLY) return true
        if (excludedApps.isEmpty() || activePackages.isEmpty()) return false
        return activePackages.all { it in excludedApps }
    }
}
