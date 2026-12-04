package com.chaners.guiyuan.settings

import android.content.SharedPreferences

internal fun SharedPreferences.Editor.putVisualCfg(
    settings: VisualCfg,
): SharedPreferences.Editor {
    val normalized = settings.normalized()
    return putNormalizedVisualLayout(normalized).putSharedVisuals(normalized, normalized.layout)
        .remove(LEGACY_FONT_WEIGHT_TEST_MODE_KEY)
}

// Only layout-owned fields: both backup restore and remote mirroring use these encoders.
internal fun SharedPreferences.Editor.putNormalizedVisualLayout(cfg: VisualCfg): SharedPreferences.Editor =
    putSignalVisuals(cfg)
        .putBatteryReadoutVisuals(cfg)
        .putSymbolDimensions(cfg)

// Publish the active selection and shared colors once per editor transaction.
internal fun SharedPreferences.Editor.putSharedVisuals(
    cfg: VisualCfg,
    activeLayout: ContentLayout,
): SharedPreferences.Editor =
    putBoolean(DUAL_SIGNAL_ENABLED_KEY, cfg.dualSignal)
        .putString(CONTENT_LAYOUT_KEY, activeLayout.persistedValue)
        .putBoolean(BATTERY_FILL_FOLLOWS_RETRACT_ENDPOINT_KEY, cfg.fillFollowsRetract)
        .putBoolean(CONTROL_CENTER_TINT_TRANSITION_ENABLED_KEY, cfg.ccTintTransition)
        .putString(FONT_FAMILY_KEY, cfg.typography.family.name)
        .putString(FONT_WEIGHT_MODE_KEY, cfg.typography.mode.name)
        .putString(WIFI_STANDARD_MODE_KEY, cfg.wifiStandardMode.persistedValue)
        .putFloat(WIFI_STANDARD_SIZE_SCALE_KEY, cfg.wifiStandardScale)
        .putInt(WIFI_STANDARD_WEIGHT_KEY, cfg.wifiStandardWeight)
        .apply { cfg.vpnNetworkColor?.let { putInt(VPN_NETWORK_COLOR_KEY, it.opaqueArgb()) } ?: remove(VPN_NETWORK_COLOR_KEY) }
        .putBatteryColors(cfg)
        .putCurrentVisualSchema()

// Publish the schema with the values so stale dual banks cannot win later.
internal fun SharedPreferences.Editor.putCurrentVisualSchema(): SharedPreferences.Editor =
    putBoolean(DUAL_PROFILES_INITIALIZED_KEY, true)
        .putInt(SIGNAL_DOT_ARRANGEMENT_SCHEMA_KEY, 4)
        .putInt(SHARED_LAYOUT_VISUAL_SCHEMA_KEY, 1)
        .putInt(MOBILE_SIGNAL_DOT_OFFSET_SCHEMA_KEY, 1)

private fun SharedPreferences.Editor.putSignalVisuals(cfg: VisualCfg): SharedPreferences.Editor {
    val layout = cfg.layout
    return putString(
        visualProfileKey(layout, DUAL_ROW_DOT_ARRANGEMENT_KEY),
        cfg.dualRowDotArrangement.persistedValue,
    ).putString(
        visualProfileKey(layout, SINGLE_ROW_DOT_STYLE_KEY),
        cfg.singleRowDotArrangement.persistedValue,
    ).putBoolean(
        visualProfileKey(layout, BOTH_SIDES_ACTIVITY_KEY),
        cfg.bothSidesShowActivity,
    ).putBoolean(
        visualProfileKey(layout, BOTH_SIDES_HIDE_IDLE_ACTIVITY_KEY),
        cfg.bothSidesHideIdleActivity,
    ).putBoolean(
        visualProfileKey(layout, BOTH_SIDES_CHARGING_KEY),
        cfg.bothSidesBottomCharging,
    ).putFloat(
        visualProfileKey(layout, BOTH_SIDES_ACTIVITY_SCALE_KEY),
        cfg.bothSidesActivityScale,
    ).putFloat(
        visualProfileKey(layout, BOTH_SIDES_ACTIVITY_OFFSET_Y_KEY),
        cfg.bothSidesActivityOffsetY,
    ).putFloat(
        visualProfileKey(layout, BOTH_SIDES_CHARGING_OFFSET_Y_KEY),
        cfg.bothSidesChargingOffsetY,
    ).putBoolean(
        visualProfileKey(layout, LOWER_FIXED_OPENING_KEY),
        cfg.fixedLowerOpening,
    ).putFloat(
        visualProfileKey(layout, MOBILE_TYPE_BOTTOM_OFFSET_Y_KEY),
        cfg.mobileTypeBottomOffsetY,
    ).putBoolean(
        visualProfileKey(layout, MOBILE_FOLLOWS_BATTERY_COLOR_KEY),
        cfg.mobileFollowsBatteryColor,
    ).putBoolean(
        visualProfileKey(layout, CENTER_FOLLOWS_BATTERY_COLOR_KEY),
        cfg.centerFollowsBatteryColor,
    )
}

private fun SharedPreferences.Editor.putBatteryReadoutVisuals(cfg: VisualCfg): SharedPreferences.Editor {
    val layout = cfg.layout
    return putBoolean(
        visualProfileKey(layout, BATTERY_TOP_READOUT_ENABLED_KEY),
        cfg.showTopReadout,
    ).putBoolean(
        visualProfileKey(layout, BATTERY_TOP_TEXT_FOLLOWS_BATTERY_COLOR_KEY),
        cfg.topTextFollowsBatteryColor,
    ).putBoolean(
        visualProfileKey(layout, BATTERY_TOP_CHARGING_ICON_ENABLED_KEY),
        cfg.showChargingIcon,
    ).putBoolean(
        visualProfileKey(layout, BATTERY_TOP_CHARGING_ICON_ON_LEFT_KEY),
        cfg.topChargingIconOnLeft,
    ).putBoolean(
        visualProfileKey(layout, BATTERY_TOP_CHARGING_ICON_FOLLOWS_BATTERY_COLOR_KEY),
        cfg.topChargingIconFollowsBatteryColor,
    ).putFloat(
        visualProfileKey(layout, BATTERY_TOP_TEXT_SCALE_KEY),
        cfg.topTextScale,
    ).putInt(
        visualProfileKey(layout, BATTERY_TOP_TEXT_WEIGHT_KEY),
        cfg.topTextWeight,
    ).putFloat(
        visualProfileKey(layout, BATTERY_TOP_VERTICAL_OFFSET_KEY),
        cfg.topOffsetY,
    ).putFloat(
        visualProfileKey(layout, WIFI_VERTICAL_OFFSET_KEY),
        cfg.wifiOffsetY,
    ).putFloat(
        visualProfileKey(layout, MOBILE_TYPE_VERTICAL_OFFSET_KEY),
        cfg.mobileTypeOffsetY,
    ).putFloat(
        visualProfileKey(layout, MOBILE_SIGNAL_DOT_OFFSET_Y_KEY),
        // Released backups may contain distinct values; retain their selected style.
        cfg.storedSignalDotOffsetY,
    ).remove(visualProfileKey(layout, CURVED_SIGNAL_DOT_OFFSET_Y_KEY))
        .remove(visualProfileKey(layout, HORIZONTAL_SIGNAL_DOT_OFFSET_Y_KEY))
        .putFloat(
        visualProfileKey(layout, BOTH_SIDES_SIGNAL_DOT_OFFSET_Y_KEY),
        cfg.bothSidesSignalDotOffsetY,
    ).putFloat(
        visualProfileKey(layout, BATTERY_TOP_CHARGING_ICON_SCALE_KEY),
        cfg.topChargingIconScale,
    )
}

private fun SharedPreferences.Editor.putSymbolDimensions(cfg: VisualCfg): SharedPreferences.Editor {
    val layout = cfg.layout
    return putFloat(
        visualProfileKey(layout, COMBINED_SCALE_KEY),
        cfg.combinedScale,
    ).putFloat(
        visualProfileKey(layout, OUTER_WEIGHT_SCALE_KEY),
        cfg.outerWeightScale,
    ).putFloat(
        visualProfileKey(layout, WIFI_SIZE_SCALE_KEY),
        cfg.wifiScale,
    ).putInt(
        visualProfileKey(layout, WIFI_WEIGHT_KEY),
        cfg.wifiWeight,
    ).putFloat(
        visualProfileKey(layout, AIRPLANE_SIZE_SCALE_KEY),
        cfg.airplaneScale,
    ).putInt(
        visualProfileKey(layout, AIRPLANE_WEIGHT_KEY),
        cfg.airplaneWeight,
    ).putFloat(
        visualProfileKey(layout, NO_SIM_SIZE_SCALE_KEY),
        cfg.noSimScale,
    ).putFloat(
        visualProfileKey(layout, MOBILE_TYPE_SIZE_SCALE_KEY),
        cfg.mobileTypeScale,
    ).putInt(
        visualProfileKey(layout, MOBILE_TYPE_WEIGHT_KEY),
        cfg.mobileTypeWeight,
    )
}
