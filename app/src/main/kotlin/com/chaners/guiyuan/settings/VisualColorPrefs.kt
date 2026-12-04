package com.chaners.guiyuan.settings

import android.content.SharedPreferences

internal fun SharedPreferences.Editor.putBatteryColors(settings: VisualCfg): SharedPreferences.Editor =
    putString(BATTERY_COLOR_PRESET_KEY, settings.batteryColorPreset.persistedValue)
        .applyBatteryColorModes(settings.batteryColorModes)
        .applyBatteryColorOverrides(settings.batteryColorOverrides)

private fun SharedPreferences.Editor.applyBatteryColorOverrides(
    overrides: BatteryColorOverrides,
): SharedPreferences.Editor {
    BatteryColorSlot.entries.forEach { slot ->
        val key = batteryColorOverrideKey(slot)
        val color = overrides.colorFor(slot)
        if (color == null) remove(key)
        else putInt(key, color or 0xFF000000.toInt())
    }
    return this
}

private fun SharedPreferences.Editor.applyBatteryColorModes(
    modes: BatteryColorModes,
): SharedPreferences.Editor {
    BatteryColorSlot.entries.forEach { slot ->
        putString(batteryColorModeKey(slot), modes.modeFor(slot).persistedValue)
    }
    return this
}

/** The active nullable color stays the runtime contract. Remember a fixed color only while inactive. */
internal fun SharedPreferences.Editor.putVpnNetworkColors(
    color: Int?,
    remembered: Int?,
): SharedPreferences.Editor =
    putOptionalOpaqueColor(VPN_NETWORK_COLOR_KEY, color)
        .putOptionalOpaqueColor(VPN_NETWORK_LAST_COLOR_KEY, remembered.takeIf { color == null })

internal fun SharedPreferences.writeVpnNetworkColor(color: Int?) {
    val remembered = if (color == null) {
        optionalColor(VPN_NETWORK_COLOR_KEY) ?: optionalColor(VPN_NETWORK_LAST_COLOR_KEY)
    } else null
    edit().putVpnNetworkColors(color, remembered).apply()
}

private fun SharedPreferences.Editor.putOptionalOpaqueColor(
    key: String,
    color: Int?,
): SharedPreferences.Editor =
    if (color == null) remove(key) else putInt(key, color.opaqueArgb())
