package com.chaners.guiyuan.xposed.network

import com.chaners.guiyuan.settings.WifiStandardMode

// Zero is an authoritative native suppression result. Null means no evidence.
internal data class WifiStandardState(
    val system: Int? = null,
    val raw: Int? = null,
    val style: WifiStandardTextStyle? = null,
) {
    // Zero is evidence of native suppression, not an absent observation.
    val hasNumberAndPlacementEvidence: Boolean
        get() = style?.placement != null && (system != null || raw != null)

    fun displayed(mode: WifiStandardMode): Int? =
        when (mode) {
            WifiStandardMode.OFF -> null
            WifiStandardMode.FOLLOW_SYSTEM -> system
            WifiStandardMode.ALWAYS -> raw ?: system
        }?.takeIf { it in 4..7 }

    companion object {
        fun nativeValue(value: Any?): Int? =
            (value as? Int)?.takeIf { it == 0 || it in 4..7 }
    }
}
