package com.chaners.guiyuan.xposed.network

internal sealed interface SignalStrength {
    data object Unknown : SignalStrength
    data object Unavailable : SignalStrength

    data class Level(
        val value: Int,
    ) : SignalStrength

    val logToken: String
        get() = when (this) {
            Unknown -> "unknown"
            Unavailable -> "unavailable"
            is Level -> "level=" + value
        }
}

internal object SysUiSignalParser {
    private val mobileLevelPattern = Regex("^stat_sys_signal_([0-4])$")
    private val wifiLevelPattern = Regex("^stat_sys_(?:slave_)?wifi_signal_([0-3])$")
    private val hotspotWifiLevelPattern =
        Regex("^stat_sys_hotspot_signal_([0-3])$")
    private val wifiFamilyLevelPattern =
        Regex("(?:^|_)([0-3])(?:$|_)")
    private const val WIFI_PREFIX = "stat_sys_wifi_signal_"
    private const val HOTSPOT_PREFIX = "stat_sys_hotspot_signal_"
    private const val SLAVE_PREFIX = "stat_sys_slave_wifi_signal_"
    // Native MLO and simultaneous Wi-Fi use the same slave (+) artwork family.
    private val wifiStandardPrefixes = listOf(WIFI_PREFIX, SLAVE_PREFIX)
    private val wifiResourcePrefixes = wifiStandardPrefixes + HOTSPOT_PREFIX

    fun mobile(resourceName: String?): SignalStrength {
        val entry = resourceEntry(resourceName) ?: return SignalStrength.Unknown
        if (entry == "stat_sys_signal_null") {
            return SignalStrength.Unavailable
        }

        val level = mobileLevelPattern.matchEntire(entry)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?: return SignalStrength.Unknown
        return SignalStrength.Level(level)
    }

    fun wifi(resourceName: String?): SignalStrength {
        val entry = resourceEntry(resourceName) ?: return SignalStrength.Unknown
        val prefix =
            wifiResourcePrefixes.firstOrNull(entry::startsWith)
                ?: return SignalStrength.Unknown

        // The suffix pattern also covers the exact single-digit native names.
        val level = wifiFamilyLevelPattern
            .find(entry.removePrefix(prefix))
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?: return SignalStrength.Unknown
        return SignalStrength.Level(level)
    }

    fun isWifiFamilyResource(resourceName: String?): Boolean {
        val entry = resourceEntry(resourceName) ?: return false
        return wifiResourcePrefixes.any(entry::startsWith)
    }

    fun isHotspotWifiResource(resourceName: String?): Boolean {
        val entry = resourceEntry(resourceName) ?: return false
        return entry.startsWith(HOTSPOT_PREFIX)
    }

    fun supportsWifiStandard(resourceName: String?): Boolean {
        val entry = resourceEntry(resourceName) ?: return false
        return wifiStandardPrefixes.any(entry::startsWith)
    }

    // Existing presentation hint from the selected native artwork, not a
    // reachability measurement. OS4 uses the same full icons without Internet.
    fun wifiInternetValidated(resourceName: String?): Boolean? {
        val entry = resourceEntry(resourceName) ?: return null
        if (
            wifiLevelPattern.matches(entry) ||
            hotspotWifiLevelPattern.matches(entry)
        ) {
            return true
        }
        if (wifiResourcePrefixes.none(entry::startsWith)) {
            return null
        }

        val normalized = entry.lowercase()
        return when {
            normalized.contains("unavailable") -> false
            normalized.contains("no_internet") -> false
            normalized.contains("nointernet") -> false
            normalized.contains("no_network") -> false
            else -> null
        }
    }

    private fun resourceEntry(resourceName: String?): String? {
        if (resourceName.isNullOrBlank()) {
            return null
        }
        return resourceName.substringAfterLast('/').takeIf { it.isNotBlank() }
    }
}
