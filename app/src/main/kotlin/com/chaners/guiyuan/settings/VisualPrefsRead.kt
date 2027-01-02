package com.chaners.guiyuan.settings

import android.content.SharedPreferences

internal fun SharedPreferences.readVisualCfg(
    dual: Boolean = dualSignalEnabled(),
    layoutOverride: ContentLayout? = null,
): VisualCfg {
    val layout = layoutOverride ?: readLayout()
    // SystemUI may read an old remote snapshot before the app migrates its profile bank.
    val legacyDualBank = usesLegacyVisualBank(dual, layout)
    val storedTopOffset = profileFloat(layout, BATTERY_TOP_OFFSET_Y_KEY, Float.NaN, legacyDualBank)
        .takeUnless(Float::isNaN)
    // Old battery-centered profiles shared the top offset before the dedicated sliders existed.
    val legacyOffset = storedTopOffset?.takeIf { layout == ContentLayout.BATTERY_CENTER }?.let(::topOffsetYUi)
    val topOffset = storedTopOffset ?: topOffsetYDefault(layout)
    return readNetworkProfileVisualCfg(dual, layout, legacyDualBank, legacyOffset)
        .let { readBatteryProfileVisualCfg(it, layout, legacyDualBank, topOffset) }
        .let { readSharedVisualCfg(it) }
        .normalized()
}

// Layout-scoped network fields retain their retired dual-bank fallback.
private fun SharedPreferences.readNetworkProfileVisualCfg(
    dual: Boolean,
    layout: ContentLayout,
    legacyDualBank: Boolean,
    legacyOffset: Float?,
): VisualCfg {
    fun flag(key: String, default: Boolean) = profileBoolean(layout, key, default, legacyDualBank)
    fun size(key: String, default: Float) = profileFloat(layout, key, default, legacyDualBank)
    fun weight(key: String, default: Int) = profileInt(layout, key, default, legacyDualBank)
    val dualStyle = readDualDotStyle(dual, layout, legacyDualBank)
    val singleStyle = readSingleDotStyle(layout, legacyDualBank, dualStyle)
    val dotOffset = readSignalDotOffset(dual, layout, legacyDualBank, dualStyle, singleStyle)
    return VisualCfg(
        layout = layout,
        dualSignal = dual,
        dualRowDotArrangement = dualStyle,
        singleRowDotArrangement = singleStyle,
        bothSidesShowActivity = flag(BOTH_SIDES_ACTIVITY_KEY, true),
        bothSidesHideIdleActivity = flag(BOTH_SIDES_HIDE_IDLE_ACTIVITY_KEY, false),
        bothSidesBottomCharging = flag(BOTH_SIDES_CHARGING_KEY, false),
        bothSidesActivityScale = size(BOTH_SIDES_ACTIVITY_SCALE_KEY, BOTH_SIDES_INFO_SCALE_DEFAULT),
        bothSidesActivityOffsetY = size(BOTH_SIDES_ACTIVITY_OFFSET_Y_KEY, NETWORK_TOP_OFFSET_DEFAULT),
        bothSidesChargingOffsetY = size(BOTH_SIDES_CHARGING_OFFSET_Y_KEY, NETWORK_TOP_OFFSET_DEFAULT),
        fixedLowerOpening = flag(LOWER_FIXED_OPENING_KEY, false),
        mobileTypeBottomOffsetY = size(MOBILE_TYPE_BOTTOM_OFFSET_Y_KEY, mobileTypeBottomOffsetDefault(layout)),
        wifiOffsetY = size(WIFI_VERTICAL_OFFSET_KEY, legacyOffset ?: NETWORK_TOP_OFFSET_DEFAULT),
        mobileTypeOffsetY = size(MOBILE_TYPE_VERTICAL_OFFSET_KEY, legacyOffset ?: mobileTypeOffsetDefault(layout)),
        curvedSignalDotOffsetY = dotOffset,
        horizontalSignalDotOffsetY = dotOffset,
        bothSidesSignalDotOffsetY = size(BOTH_SIDES_SIGNAL_DOT_OFFSET_Y_KEY, NETWORK_TOP_OFFSET_DEFAULT),
        combinedScale = size(COMBINED_SCALE_KEY, COMBINED_SCALE_DEFAULT),
        outerWeightScale = size(OUTER_WEIGHT_SCALE_KEY, OUTER_WEIGHT_SCALE_DEFAULT),
        wifiScale = size(WIFI_SIZE_SCALE_KEY, WIFI_SIZE_SCALE_DEFAULT),
        wifiWeight = weight(WIFI_WEIGHT_KEY, WIFI_WEIGHT_DEFAULT),
        airplaneScale = size(AIRPLANE_SIZE_SCALE_KEY, AIRPLANE_SIZE_SCALE_DEFAULT),
        airplaneWeight = weight(AIRPLANE_WEIGHT_KEY, AIRPLANE_WEIGHT_DEFAULT),
        noSimScale = size(NO_SIM_SIZE_SCALE_KEY, NO_SIM_SIZE_SCALE_DEFAULT),
        mobileTypeScale = size(MOBILE_TYPE_SIZE_SCALE_KEY, mobileTypeScaleDefault(layout)),
        mobileTypeWeight = weight(MOBILE_TYPE_WEIGHT_KEY, MOBILE_TYPE_WEIGHT_DEFAULT),
    )
}

// Battery display options use the same layout bank, not shared SIM/global keys.
private fun SharedPreferences.readBatteryProfileVisualCfg(
    profile: VisualCfg,
    layout: ContentLayout,
    legacyDualBank: Boolean,
    topOffset: Float,
): VisualCfg {
    fun flag(key: String, default: Boolean) = profileBoolean(layout, key, default, legacyDualBank)
    fun size(key: String, default: Float) = profileFloat(layout, key, default, legacyDualBank)
    fun weight(key: String, default: Int) = profileInt(layout, key, default, legacyDualBank)
    return profile.copy(
        mobileFollowsBatteryColor = flag(MOBILE_FOLLOWS_BATTERY_COLOR_KEY, false),
        centerFollowsBatteryColor = flag(CENTER_FOLLOWS_BATTERY_COLOR_KEY, false),
        showTopReadout = flag(BATTERY_TOP_READOUT_ENABLED_KEY, topReadoutDefault(layout)),
        topTextFollowsBatteryColor = flag(TOP_TEXT_USE_BATTERY_COLOR_KEY, true),
        showChargingIcon = flag(TOP_CHARGE_ICON_ENABLED_KEY, true),
        topChargingIconOnLeft = flag(TOP_CHARGE_ICON_ON_LEFT_KEY, false),
        topChargingIconFollowsBatteryColor = flag(TOP_CHARGE_ICON_USE_BATTERY_COLOR_KEY, true),
        topTextScale = size(BATTERY_TOP_TEXT_SCALE_KEY, TOP_TEXT_SCALE_DEFAULT),
        topTextWeight = weight(BATTERY_TOP_TEXT_WEIGHT_KEY, TOP_TEXT_WEIGHT_DEFAULT),
        topOffsetY = topOffset,
        topChargingIconScale = size(TOP_CHARGE_ICON_SCALE_KEY, TOP_CHARGE_ICON_SCALE_DEFAULT),
    )
}

// Shared options must not silently become layout- or SIM-specific.
private fun SharedPreferences.readSharedVisualCfg(profile: VisualCfg): VisualCfg =
    profile.copy(
        fillFollowsRetract = getBoolean(BATTERY_FILL_FOLLOWS_RETRACT_KEY, true),
        ccTintTransition = getBoolean(CC_TINT_TRANSITION_KEY, true),
        wifiStandardMode = WifiStandardMode.fromPersisted(getString(WIFI_STANDARD_MODE_KEY, null)),
        wifiStandardScale = getFloat(WIFI_STANDARD_SIZE_SCALE_KEY, WIFI_STANDARD_SCALE_DEFAULT),
        wifiStandardWeight = getInt(WIFI_STANDARD_WEIGHT_KEY, WIFI_STANDARD_WEIGHT_DEFAULT),
        vpnNetworkColor = optionalColor(VPN_NETWORK_COLOR_KEY),
        vpnNetworkLastColor = optionalColor(VPN_NETWORK_LAST_COLOR_KEY),
        typography = FontSelection(
            FontFamilyChoice.fromStored(getString(FONT_FAMILY_KEY, null)),
            FontWeightMode.fromStored(getString(FONT_WEIGHT_MODE_KEY, null)),
        ),
        batteryColorPreset = readBatteryColorPreset(),
        batteryColorModes = readBatteryColorModes(),
        batteryColorOverrides = readBatteryColorOverrides(),
    )

// The canonical setting is shared by curved/horizontal and both SIM modes.
internal fun SharedPreferences.readSignalDotOffset(
    dual: Boolean,
    layout: ContentLayout,
    legacyDualBank: Boolean,
    dualStyle: SignalDotArrangement,
    singleStyle: SignalDotArrangement,
): Float {
    // Read the released style-specific fields only until the one-time migration.
    val oldCurved = profileFloat(layout, CURVED_SIGNAL_DOT_OFFSET_Y_KEY, NETWORK_TOP_OFFSET_DEFAULT, legacyDualBank)
    val oldHorizontal = profileFloat(layout, HORIZONTAL_SIGNAL_DOT_OFFSET_Y_KEY, NETWORK_TOP_OFFSET_DEFAULT, legacyDualBank)
    val legacyOffset = movableSignalDotOffset(dual, dualStyle, singleStyle, oldCurved, oldHorizontal)
    return profileFloat(layout, MOBILE_SIGNAL_DOT_OFFSET_Y_KEY, legacyOffset, legacyDualBank)
}

private fun SharedPreferences.usesLegacyVisualBank(
    dual: Boolean,
    layout: ContentLayout,
): Boolean =
    dual &&
        getInt(SHARED_LAYOUT_VISUAL_SCHEMA_KEY, 0) < 1 &&
        // The local v4 style migration may leave a temporary old dual bank.
        getInt(DOT_ARRANGEMENT_SCHEMA_KEY, 0) < 4 &&
        getBoolean(DUAL_PROFILES_INITIALIZED_KEY, false) &&
        PROFILE_VISUAL_BASE_KEYS.any { key ->
            contains(visualModeKey(true, visualProfileKey(layout, key)))
        }

private fun SharedPreferences.readDualDotStyle(
    dual: Boolean,
    layout: ContentLayout,
    legacyDualBank: Boolean,
): SignalDotArrangement =
    (
        profileString(layout, DUAL_ROW_DOT_ARRANGEMENT_KEY, null, legacyDualBank)
            ?: getString(visualModeKey(dual, LEGACY_DUAL_DOT_STYLE_KEY), null)
        )?.let(SignalDotArrangement::fromPersisted)
        ?: SignalDotArrangement.BOTH_SIDES

private fun SharedPreferences.readSingleDotStyle(
    layout: ContentLayout,
    legacyDualBank: Boolean,
    dualStyle: SignalDotArrangement,
): SignalDotArrangement =
    profileString(layout, SINGLE_ROW_DOT_STYLE_KEY, null, legacyDualBank)
        ?.let(SignalDotArrangement::fromPersisted)
        ?: if (profileBoolean(layout, LEGACY_HORIZONTAL_LOWER_SINGLE_ROW_KEY, false, legacyDualBank) &&
            dualStyle == SignalDotArrangement.HORIZONTAL) {
            SignalDotArrangement.HORIZONTAL
        } else {
            SignalDotArrangement.CURVED
        }
