package com.takekazex.hypertweak.settings.contract

/**
 * Status-bar notification icon level. The stored value is the lowest channel importance whose
 * icon stays in the status bar; [NATIVE] leaves the host's classification untouched.
 *
 * HyperOS's Chinese UI names importance one step higher than AOSP:
 * 4 = 紧急 (AOSP High), 3 = 高 (Default), 2 = 中 (Low), 1 = 低 (Min).
 *
 * - Native HyperOS shows every level: its RankingCoordinator sectioners are stubbed, so the
 *   model's `isSilent` never depends on importance.
 * - AOSP always hides Min, and hides Low too when "hide silent notifications" is on.
 */
internal object NotificationIconLevel {
    const val NATIVE = 0
    /** AOSP default: hide importance 1 (HyperOS 低). */
    const val HIDE_MIN = 2
    /** AOSP with "hide silent notifications": hide importance 1-2 (HyperOS 低 / 中). */
    const val HIDE_LOW = 3
    /** Only importance 4 (HyperOS 紧急). */
    const val HIGH_ONLY = 4

    /** Dropdown order. */
    val OPTIONS = listOf(NATIVE, HIDE_MIN, HIDE_LOW, HIGH_ONLY)

    /** The old two-mode value `1` ("AOSP: hide Low and below") under the same key. */
    private const val LEGACY_AOSP = 1

    fun normalize(stored: Int): Int = when (stored) {
        in OPTIONS -> stored
        LEGACY_AOSP -> HIDE_LOW
        else -> NATIVE
    }

    /** Status-bar silence for [importance] at [level]; null keeps the host's own value. */
    fun silent(importance: Int, level: Int): Boolean? =
        if (level == NATIVE || importance !in 0..5) null else importance < level
}
