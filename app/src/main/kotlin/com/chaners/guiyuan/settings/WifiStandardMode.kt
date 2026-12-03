package com.chaners.guiyuan.settings

import kotlinx.serialization.Serializable

@Serializable
internal enum class WifiStandardMode(val persistedValue: String) {
    OFF("off"),
    FOLLOW_SYSTEM("follow_system"),
    ALWAYS("always");

    companion object {
        fun fromPersisted(value: String?): WifiStandardMode =
            entries.firstOrNull { it.persistedValue == value } ?: OFF
    }
}
