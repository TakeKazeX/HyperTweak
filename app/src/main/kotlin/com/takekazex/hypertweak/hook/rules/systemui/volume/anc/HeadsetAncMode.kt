package com.takekazex.hypertweak.hook.rules.systemui.volume.anc

import android.content.res.Resources
import com.takekazex.hypertweak.presentation.icon.IconCatalog

/**
 * AirPods `air_anc` modes in display order, verified against MiLink
 * `ExtensionKt.getAirpodAncStateToAncState` and `AirPodsHeadsetStrategy.setAncStateBlock`.
 */
internal enum class HeadsetAncMode(
    val airCode: String,
    val icon: IconCatalog,
) {
    ON("02", IconCatalog.ANC_ON),
    TRANSPARENT("03", IconCatalog.ANC_TRANSPARENT),
    OFF("01", IconCatalog.ANC_OFF),
    ADAPTIVE("04", IconCatalog.ANC_ADAPTIVE);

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
