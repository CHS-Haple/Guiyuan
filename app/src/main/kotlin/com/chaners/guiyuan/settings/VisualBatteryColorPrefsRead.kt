package com.chaners.guiyuan.settings

import android.content.SharedPreferences

// Global battery colours share one store across visual layout and SIM profiles.
internal fun SharedPreferences.readBatteryColorPreset(): BatteryColorPreset =
    BatteryColorPreset.fromPersisted(
        getString(
            BATTERY_COLOR_PRESET_KEY,
            BatteryColorPreset.HYPEROS.persistedValue,
        ),
    )

internal fun SharedPreferences.readBatteryColorModes(): BatteryColorModes =
    BatteryColorModes(
        normal = batteryColorMode(BatteryColorSlot.NORMAL),
        powerSave = batteryColorMode(BatteryColorSlot.POWER_SAVE),
        performance = batteryColorMode(BatteryColorSlot.PERFORMANCE),
        superPowerSave = batteryColorMode(BatteryColorSlot.SUPER_POWER_SAVE),
        charging = batteryColorMode(BatteryColorSlot.CHARGING),
        low = batteryColorMode(BatteryColorSlot.LOW),
    )

internal fun SharedPreferences.readBatteryColorOverrides(): BatteryColorOverrides =
    BatteryColorOverrides(
        normal = optionalColor(batteryColorOverrideKey(BatteryColorSlot.NORMAL)),
        powerSave = optionalColor(batteryColorOverrideKey(BatteryColorSlot.POWER_SAVE)),
        performance = optionalColor(batteryColorOverrideKey(BatteryColorSlot.PERFORMANCE)),
        superPowerSave = optionalColor(batteryColorOverrideKey(BatteryColorSlot.SUPER_POWER_SAVE)),
        charging = optionalColor(batteryColorOverrideKey(BatteryColorSlot.CHARGING)),
        low = optionalColor(batteryColorOverrideKey(BatteryColorSlot.LOW)),
    )

private fun SharedPreferences.batteryColorMode(slot: BatteryColorSlot): BatteryColorMode =
    batteryColorModeFromPersisted(
        persistedMode = getString(batteryColorModeKey(slot), null),
        hasStoredColor = contains(batteryColorOverrideKey(slot)),
    )

internal fun SharedPreferences.optionalColor(key: String): Int? =
    if (contains(key)) {
        getInt(key, 0) or 0xFF000000.toInt()
    } else {
        null
    }
