package com.chaners.guiyuan.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName



@Serializable
internal enum class ContentLayout(
    val persistedValue: String,
) {
    NETWORK_CENTER("network_center"),
    BATTERY_CENTER("battery_center"),
    MOBILE_CENTER("mobile_center");

    companion object {
        fun fromPersisted(value: String?): ContentLayout =
            entries.firstOrNull { it.persistedValue == value } ?: NETWORK_CENTER
    }
}

@Serializable
internal enum class SignalDotArrangement(val persistedValue: String) {
    // Keep the released enum wire values while using names that describe geometry.
    @SerialName("DEFAULT")
    CURVED("default"),
    @SerialName("DUO")
    HORIZONTAL("duo"),
    @SerialName("LEFT_RIGHT")
    BOTH_SIDES("left_right");

    companion object {
        fun fromPersisted(value: String?): SignalDotArrangement =
            entries.firstOrNull { it.persistedValue == value } ?: CURVED
    }
}

@Serializable
internal enum class BatteryColorPreset(
    val persistedValue: String,
) {
    RECOMMENDED("recommended"),
    HYPEROS("hyperos_native"),
    IOS_STYLE("ios_style");

    companion object {
        fun fromPersisted(value: String?): BatteryColorPreset =
            entries.firstOrNull { it.persistedValue == value } ?: HYPEROS
    }
}

@Serializable
internal enum class BatteryColorMode(
    val persistedValue: String,
) {
    PRESET("preset"),
    FOLLOW_SYSTEM("follow_system"),
    CUSTOM("custom");

    companion object {
        fun fromPersisted(value: String?): BatteryColorMode =
            entries.firstOrNull { it.persistedValue == value } ?: PRESET
    }
}

internal enum class BatteryColorSlot {
    NORMAL,
    POWER_SAVE,
    PERFORMANCE,
    SUPER_POWER_SAVE,
    CHARGING,
    LOW,
}

@Serializable
internal data class BatteryColorModes(
    val normal: BatteryColorMode = BatteryColorMode.PRESET,
    val powerSave: BatteryColorMode = BatteryColorMode.PRESET,
    val performance: BatteryColorMode = BatteryColorMode.PRESET,
    val superPowerSave: BatteryColorMode = BatteryColorMode.PRESET,
    val charging: BatteryColorMode = BatteryColorMode.PRESET,
    val low: BatteryColorMode = BatteryColorMode.PRESET,
) {
    fun modeFor(slot: BatteryColorSlot): BatteryColorMode =
        when (slot) {
            BatteryColorSlot.NORMAL -> normal
            BatteryColorSlot.POWER_SAVE -> powerSave
            BatteryColorSlot.PERFORMANCE -> performance
            BatteryColorSlot.SUPER_POWER_SAVE -> superPowerSave
            BatteryColorSlot.CHARGING -> charging
            BatteryColorSlot.LOW -> low
        }

    fun withMode(
        slot: BatteryColorSlot,
        mode: BatteryColorMode,
    ): BatteryColorModes =
        when (slot) {
            BatteryColorSlot.NORMAL -> copy(normal = mode)
            BatteryColorSlot.POWER_SAVE -> copy(powerSave = mode)
            BatteryColorSlot.PERFORMANCE -> copy(performance = mode)
            BatteryColorSlot.SUPER_POWER_SAVE -> copy(superPowerSave = mode)
            BatteryColorSlot.CHARGING -> copy(charging = mode)
            BatteryColorSlot.LOW -> copy(low = mode)
        }
}

@Serializable
internal data class BatteryColorOverrides(
    val normal: Int? = null,
    val powerSave: Int? = null,
    val performance: Int? = null,
    val superPowerSave: Int? = null,
    val charging: Int? = null,
    val low: Int? = null,
) {
    fun colorFor(slot: BatteryColorSlot): Int? =
        when (slot) {
            BatteryColorSlot.NORMAL -> normal
            BatteryColorSlot.POWER_SAVE -> powerSave
            BatteryColorSlot.PERFORMANCE -> performance
            BatteryColorSlot.SUPER_POWER_SAVE -> superPowerSave
            BatteryColorSlot.CHARGING -> charging
            BatteryColorSlot.LOW -> low
        }

    fun withColor(
        slot: BatteryColorSlot,
        color: Int?,
    ): BatteryColorOverrides {
        val opaque = color?.opaqueArgb()
        return when (slot) {
            BatteryColorSlot.NORMAL -> copy(normal = opaque)
            BatteryColorSlot.POWER_SAVE -> copy(powerSave = opaque)
            BatteryColorSlot.PERFORMANCE -> copy(performance = opaque)
            BatteryColorSlot.SUPER_POWER_SAVE -> copy(superPowerSave = opaque)
            BatteryColorSlot.CHARGING -> copy(charging = opaque)
            BatteryColorSlot.LOW -> copy(low = opaque)
        }
    }

    fun normalized(): BatteryColorOverrides =
        copy(
            normal = normal?.opaqueArgb(),
            powerSave = powerSave?.opaqueArgb(),
            performance = performance?.opaqueArgb(),
            superPowerSave = superPowerSave?.opaqueArgb(),
            charging = charging?.opaqueArgb(),
            low = low?.opaqueArgb(),
        )
}

internal object RecommendedBatteryPalette {
    val POWER_SAVE = 0xFFD5A623.toInt()
    val PERFORMANCE = 0xFF4A7FC1.toInt()
    val SUPER_POWER_SAVE = 0xFFD8752C.toInt()
    val CHARGING = 0xFF3FA760.toInt()
    val LOW = 0xFFD64A4A.toInt()

    fun colorFor(slot: BatteryColorSlot): Int? =
        when (slot) {
            BatteryColorSlot.NORMAL -> null
            BatteryColorSlot.POWER_SAVE -> POWER_SAVE
            BatteryColorSlot.PERFORMANCE -> PERFORMANCE
            BatteryColorSlot.SUPER_POWER_SAVE -> SUPER_POWER_SAVE
            BatteryColorSlot.CHARGING -> CHARGING
            BatteryColorSlot.LOW -> LOW
        }
}

internal object HyperOsBatteryPalette {
    // Verified against pinned SystemUI 17.03.260226.r resources/fields.
    val POWER_SAVE = 0xFFFF9F05.toInt()
    val PERFORMANCE = 0xFF3482FF.toInt()
    val SUPER_POWER_SAVE = POWER_SAVE
    val CHARGING = 0xFF1DCD3A.toInt()
    val LOW = 0xFFFA382E.toInt()

    fun colorFor(slot: BatteryColorSlot): Int? =
        when (slot) {
            BatteryColorSlot.NORMAL -> null
            BatteryColorSlot.POWER_SAVE -> POWER_SAVE
            BatteryColorSlot.PERFORMANCE -> PERFORMANCE
            BatteryColorSlot.SUPER_POWER_SAVE -> SUPER_POWER_SAVE
            BatteryColorSlot.CHARGING -> CHARGING
            BatteryColorSlot.LOW -> LOW
        }
}

internal object IosStyleBatteryPalette {
    val POWER_SAVE = 0xFFFFCC00.toInt()
    val PERFORMANCE = 0xFF007AFF.toInt()
    val SUPER_POWER_SAVE = 0xFFFF9500.toInt()
    val CHARGING = 0xFF34C759.toInt()
    val LOW = 0xFFFF3B30.toInt()

    fun colorFor(slot: BatteryColorSlot): Int? =
        when (slot) {
            BatteryColorSlot.NORMAL -> null
            BatteryColorSlot.POWER_SAVE -> POWER_SAVE
            BatteryColorSlot.PERFORMANCE -> PERFORMANCE
            BatteryColorSlot.SUPER_POWER_SAVE -> SUPER_POWER_SAVE
            BatteryColorSlot.CHARGING -> CHARGING
            BatteryColorSlot.LOW -> LOW
        }
}

@Serializable
internal data class VisualCfg(
    val layout: ContentLayout = ContentLayout.NETWORK_CENTER,
    val dualSignal: Boolean = false,
    // Keep the V1 backup field name readable after the source-model rename.
    @SerialName("dualDotStyle")
    val dualRowDotArrangement: SignalDotArrangement = SignalDotArrangement.BOTH_SIDES,
    @SerialName("leftRightShowActivity")
    val bothSidesShowActivity: Boolean = true,
    @SerialName("leftRightHideIdleActivity")
    val bothSidesHideIdleActivity: Boolean = false,
    @SerialName("leftRightBottomCharging")
    val bothSidesBottomCharging: Boolean = false,
    @SerialName("leftRightBottomInfoScale") // B1750 backup field stays readable.
    val bothSidesActivityScale: Float = BOTH_SIDES_BOTTOM_INFO_SCALE_DEFAULT,
    @SerialName("leftRightActivityOffsetY")
    val bothSidesActivityOffsetY: Float = NETWORK_TOP_OFFSET_DEFAULT,
    @SerialName("leftRightChargingOffsetY")
    val bothSidesChargingOffsetY: Float = NETWORK_TOP_OFFSET_DEFAULT,
    // New field; older backup booleans are translated before decoding.
    @SerialName("singleRowDotStyle")
    val singleRowDotArrangement: SignalDotArrangement = SignalDotArrangement.CURVED,
    @SerialName("horizontalFixedOpening") // Keep the V1 backup field stable.
    val fixedLowerOpening: Boolean = false,
    val mobileTypeBottomOffsetY: Float = mobileTypeBottomOffsetDefault(layout),
    val mobileFollowsBatteryColor: Boolean = false,
    val centerFollowsBatteryColor: Boolean = false,
    val showTopReadout: Boolean = topReadoutDefault(layout),
    val topTextFollowsBatteryColor: Boolean = true,
    @SerialName("showTopChargingIcon") // Preserve V1 backup field identity.
    val showChargingIcon: Boolean = true,
    val topChargingIconOnLeft: Boolean = false,
    val topChargingIconFollowsBatteryColor: Boolean = true,
    val fillFollowsRetract: Boolean = true,
    val ccTintTransition: Boolean = true,
    val topTextScale: Float = BATTERY_TOP_TEXT_SCALE_DEFAULT,
    val topTextWeight: Int = BATTERY_TOP_TEXT_WEIGHT_DEFAULT,
    val topOffsetY: Float = topOffsetYDefault(layout),
    val wifiOffsetY: Float = NETWORK_TOP_OFFSET_DEFAULT,
    val mobileTypeOffsetY: Float = NETWORK_TOP_OFFSET_DEFAULT,
    @SerialName("dualDefaultOffsetY") // Backward-compatible V1 backup field.
    val curvedSignalDotOffsetY: Float = NETWORK_TOP_OFFSET_DEFAULT,
    @SerialName("dualDuoOffsetY") // Backward-compatible V1 backup field.
    val horizontalSignalDotOffsetY: Float = NETWORK_TOP_OFFSET_DEFAULT,
    // Deprecated B1750 setting retained for backup compatibility; two-sided dots are fixed.
    @SerialName("leftRightSignalDotOffsetY")
    val bothSidesSignalDotOffsetY: Float = NETWORK_TOP_OFFSET_DEFAULT,
    val topChargingIconScale: Float =
        BATTERY_TOP_CHARGING_ICON_SCALE_DEFAULT,
    val combinedScale: Float = COMBINED_SCALE_DEFAULT,
    val outerWeightScale: Float = OUTER_WEIGHT_SCALE_DEFAULT,
    val wifiScale: Float = WIFI_SIZE_SCALE_DEFAULT,
    val wifiWeight: Int = WIFI_WEIGHT_DEFAULT,
    val airplaneScale: Float = AIRPLANE_SIZE_SCALE_DEFAULT,
    val airplaneWeight: Int = AIRPLANE_WEIGHT_DEFAULT,
    val noSimScale: Float = NO_SIM_SIZE_SCALE_DEFAULT,
    val mobileTypeScale: Float = mobileTypeScaleDefault(layout),
    val mobileTypeWeight: Int = MOBILE_TYPE_WEIGHT_DEFAULT,
    val typography: FontSelection = FontSelection(),
    val wifiStandardMode: WifiStandardMode = WifiStandardMode.OFF,
    val wifiStandardScale: Float = WIFI_STANDARD_SIZE_SCALE_DEFAULT,
    val wifiStandardWeight: Int = WIFI_STANDARD_WEIGHT_DEFAULT,
    val vpnNetworkColor: Int? = null,
    val vpnNetworkLastColor: Int? = null,
    val batteryColorPreset: BatteryColorPreset =
        BatteryColorPreset.HYPEROS,
    val batteryColorModes: BatteryColorModes =
        BatteryColorModes(),
    val batteryColorOverrides: BatteryColorOverrides =
        BatteryColorOverrides(),
) {
    val centeredMobileSignal: Boolean
        get() = layout == ContentLayout.MOBILE_CENTER


    // Only the outside/bottom dots use these saved choices.
    // Signal-strength-centered dots remain horizontal in the renderer.
    val dualRowDotOffsetY: Float
        get() = when (dualRowDotArrangement) {
            SignalDotArrangement.HORIZONTAL -> horizontalSignalDotOffsetY
            SignalDotArrangement.BOTH_SIDES -> NETWORK_TOP_OFFSET_DEFAULT
            SignalDotArrangement.CURVED -> curvedSignalDotOffsetY
        }

    val singleRowDotOffsetY: Float
        get() = if (singleRowDotArrangement == SignalDotArrangement.HORIZONTAL) horizontalSignalDotOffsetY else curvedSignalDotOffsetY

    // The settings slider follows the selected SIM-mode profile; drawing
    // instead resolves the offset from the actual rendered row count.
    val activeSignalDotOffsetY: Float
        get() = if (dualSignal) dualRowDotOffsetY else singleRowDotOffsetY

    // A fixed two-sided arrangement keeps the movable single-row preference for later use.
    val storedSignalDotOffsetY: Float
        get() = movableSignalDotOffset(
            dualSignal, dualRowDotArrangement, singleRowDotArrangement,
            curvedSignalDotOffsetY, horizontalSignalDotOffsetY,
        )
}

internal fun movableSignalDotOffset(
    dual: Boolean,
    dualStyle: SignalDotArrangement,
    singleStyle: SignalDotArrangement,
    curved: Float,
    horizontal: Float,
): Float {
    val style = if (dual && dualStyle != SignalDotArrangement.BOTH_SIDES) dualStyle else singleStyle
    return if (style == SignalDotArrangement.HORIZONTAL) horizontal else curved
}

internal fun Float.finiteIn(min: Float, max: Float, fallback: Float): Float =
    takeIf(Float::isFinite)?.coerceIn(min, max) ?: fallback

internal fun Float.normalizedNetworkOffset(): Float =
    finiteIn(NETWORK_TOP_OFFSET_MIN, NETWORK_TOP_OFFSET_MAX, NETWORK_TOP_OFFSET_DEFAULT)

internal fun VisualCfg.normalized(): VisualCfg =
    normalizedReadoutAndNetwork()
        .normalizedSignalsAndBattery()
        .normalizedSymbolDimensions()

private fun VisualCfg.normalizedReadoutAndNetwork(): VisualCfg =
    copy(
        singleRowDotArrangement = singleRowDotArrangement.takeUnless {
            it == SignalDotArrangement.BOTH_SIDES
        } ?: SignalDotArrangement.CURVED,
        topTextScale =
            topTextScale.finiteIn(
                BATTERY_TOP_TEXT_SCALE_MIN,
                BATTERY_TOP_TEXT_SCALE_MAX,
                BATTERY_TOP_TEXT_SCALE_DEFAULT,
            ),
        topTextWeight =
            topTextWeight.coerceIn(
                BATTERY_TOP_TEXT_WEIGHT_MIN,
                BATTERY_TOP_TEXT_WEIGHT_MAX,
            ),
        topOffsetY =
            topOffsetY.finiteIn(
                BATTERY_TOP_VERTICAL_OFFSET_MIN,
                BATTERY_TOP_VERTICAL_OFFSET_MAX,
                topOffsetYDefault(layout),
            ),
        wifiOffsetY = wifiOffsetY.normalizedNetworkOffset(),
        mobileTypeOffsetY = mobileTypeOffsetY.normalizedNetworkOffset(),
        curvedSignalDotOffsetY = curvedSignalDotOffsetY.normalizedNetworkOffset(),
        mobileTypeBottomOffsetY =
            mobileTypeBottomOffsetY.finiteIn(
                NETWORK_TOP_OFFSET_MIN,
                NETWORK_TOP_OFFSET_MAX,
                mobileTypeBottomOffsetDefault(layout),
            ),
        horizontalSignalDotOffsetY = horizontalSignalDotOffsetY.normalizedNetworkOffset(),
    )

private fun VisualCfg.normalizedSignalsAndBattery(): VisualCfg =
    copy(
        bothSidesSignalDotOffsetY = bothSidesSignalDotOffsetY.normalizedNetworkOffset(),
        bothSidesActivityScale =
            bothSidesActivityScale.finiteIn(
                BOTH_SIDES_BOTTOM_INFO_SCALE_MIN,
                BOTH_SIDES_BOTTOM_INFO_SCALE_MAX,
                BOTH_SIDES_BOTTOM_INFO_SCALE_DEFAULT,
            ),
        bothSidesActivityOffsetY = bothSidesActivityOffsetY.normalizedNetworkOffset(),
        bothSidesChargingOffsetY = bothSidesChargingOffsetY.normalizedNetworkOffset(),
        topChargingIconScale =
            topChargingIconScale.finiteIn(
                BATTERY_TOP_CHARGING_ICON_SCALE_MIN,
                BATTERY_TOP_CHARGING_ICON_SCALE_MAX,
                BATTERY_TOP_CHARGING_ICON_SCALE_DEFAULT,
            ),
        combinedScale =
            combinedScale.finiteIn(
                COMBINED_SCALE_MIN,
                COMBINED_SCALE_MAX,
                COMBINED_SCALE_DEFAULT,
            ),
        outerWeightScale =
            outerWeightScale.finiteIn(
                OUTER_WEIGHT_SCALE_MIN,
                OUTER_WEIGHT_SCALE_MAX,
                OUTER_WEIGHT_SCALE_DEFAULT,
            ),
    )

private fun VisualCfg.normalizedSymbolDimensions(): VisualCfg =
    copy(
        wifiScale = wifiScale.finiteIn(
                WIFI_SIZE_SCALE_MIN,
                WIFI_SIZE_SCALE_MAX,
                WIFI_SIZE_SCALE_DEFAULT,
            ),
        wifiWeight = wifiWeight.coerceIn(WIFI_WEIGHT_MIN, WIFI_WEIGHT_MAX),
        wifiStandardWeight = wifiStandardWeight.coerceIn(0, 1000),
        wifiStandardScale = wifiStandardScale.finiteIn(
            WIFI_STANDARD_SIZE_SCALE_MIN, WIFI_STANDARD_SIZE_SCALE_MAX, WIFI_STANDARD_SIZE_SCALE_DEFAULT,
        ),
        airplaneScale =
            airplaneScale.finiteIn(
                AIRPLANE_SIZE_SCALE_MIN,
                AIRPLANE_SIZE_SCALE_MAX,
                AIRPLANE_SIZE_SCALE_DEFAULT,
            ),
        airplaneWeight = airplaneWeight.coerceIn(AIRPLANE_WEIGHT_MIN, AIRPLANE_WEIGHT_MAX),
        noSimScale =
            noSimScale.finiteIn(
                NO_SIM_SIZE_SCALE_MIN,
                NO_SIM_SIZE_SCALE_MAX,
                NO_SIM_SIZE_SCALE_DEFAULT,
            ),
        mobileTypeScale =
            mobileTypeScale.finiteIn(
                MOBILE_TYPE_SIZE_SCALE_MIN,
                MOBILE_TYPE_SIZE_SCALE_MAX,
                mobileTypeScaleDefault(layout),
            ),
        mobileTypeWeight =
            mobileTypeWeight.coerceIn(MOBILE_TYPE_WEIGHT_MIN, MOBILE_TYPE_WEIGHT_MAX),
        batteryColorOverrides = batteryColorOverrides.normalized(),
        vpnNetworkColor = vpnNetworkColor?.opaqueArgb(),
        vpnNetworkLastColor = vpnNetworkLastColor?.opaqueArgb()?.takeIf { vpnNetworkColor == null },
    )
