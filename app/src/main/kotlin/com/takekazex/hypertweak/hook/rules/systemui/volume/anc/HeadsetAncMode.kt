package com.takekazex.hypertweak.hook.rules.systemui.volume.anc

import android.content.res.Resources
import com.takekazex.hypertweak.presentation.icon.IconCatalog

/**
 * Noise-control modes in display order.
 *
 * [airCode] is the AirPods `air_anc` value, verified against MiLink
 * `ExtensionKt.getAirpodAncStateToAncState` and `AirPodsHeadsetStrategy.setAncStateBlock`.
 * [miLinkMode] is the `HeadsetInfo.mode` / `IProfile.updateHeadsetMode` value of MiLink's local
 * headset runtime (`AncBatteryController`: 0 off, 1 ANC, 2 transparency); it has no adaptive mode.
 */
internal enum class HeadsetAncMode(
    val airCode: String,
    val miLinkMode: Int?,
    val icon: IconCatalog,
) {
    ON("02", 1, IconCatalog.ANC_ON),
    TRANSPARENT("03", 2, IconCatalog.ANC_TRANSPARENT),
    OFF("01", 0, IconCatalog.ANC_OFF),
    ADAPTIVE("04", null, IconCatalog.ANC_ADAPTIVE);

    fun label(resources: Resources?): String {
        val locale = resources?.configuration?.locales?.get(0)
        val lang = locale?.language
        val country = locale?.country
        return when (lang) {
            "zh" -> when (country) {
                "TW", "HK", "MO" -> when (this) {
                    ON -> "降噪"
                    TRANSPARENT -> "通透"
                    OFF -> "關閉"
                    ADAPTIVE -> "自我調適"
                }
                else -> when (this) {
                    ON -> "降噪"
                    TRANSPARENT -> "通透"
                    OFF -> "关闭"
                    ADAPTIVE -> "自适应"
                }
            }
            else -> when (this) {
                ON -> "ANC"
                TRANSPARENT -> "Trans."
                OFF -> "Off"
                ADAPTIVE -> "Adapt."
            }
        }
    }

    fun contentDescription(resources: Resources?): String {
        val locale = resources?.configuration?.locales?.get(0)
        val lang = locale?.language
        val country = locale?.country
        return when (lang) {
            "zh" -> when (country) {
                "TW", "HK", "MO" -> when (this) {
                    ON -> "主動降噪"
                    TRANSPARENT -> "通透模式"
                    OFF -> "關閉"
                    ADAPTIVE -> "自我調適"
                }
                else -> when (this) {
                    ON -> "降噪"
                    TRANSPARENT -> "通透模式"
                    OFF -> "关闭"
                    ADAPTIVE -> "自适应"
                }
            }
            else -> when (this) {
                ON -> "Noise cancellation"
                TRANSPARENT -> "Transparency"
                OFF -> "Off"
                ADAPTIVE -> "Adaptive"
            }
        }
    }

    companion object {
        fun fromAirCode(code: String?): HeadsetAncMode? = when (code) {
            "01" -> OFF
            "02" -> ON
            "03" -> TRANSPARENT
            "04" -> ADAPTIVE
            else -> null
        }

        /** `-1` (`AncNotSupport`) and unknown values map to null. */
        fun fromMiLinkMode(mode: Int): HeadsetAncMode? = entries.firstOrNull { it.miLinkMode == mode }

        val MILINK_MODES: List<HeadsetAncMode> = entries.filter { it.miLinkMode != null }

        fun entryLabel(resources: Resources?): String {
            val locale = resources?.configuration?.locales?.get(0)
            return if (locale?.language == "zh") "耳机降噪模式" else "Headset noise control"
        }

        /**
         * Horizontal layout math for `MiuiVolumeDialogMotion.getShowX()`.
         * Both AppVolume and HeadsetAnc sit left of the right-aligned native column, so the
         * total shift needed is `max(appExtra, ancExtra)`. Subtracting only the excess beyond
         * `appExtra` makes the two hooks commutative.
         */
        fun additionalShowXOffset(ancRowWidth: Int, nativeWidth: Int, appStripWidth: Int): Int {
            val ancExtra = (ancRowWidth - nativeWidth).coerceAtLeast(0)
            return (ancExtra - appStripWidth.coerceAtLeast(0)).coerceAtLeast(0)
        }
    }
}
