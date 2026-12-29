package com.chaners.guiyuan.ui.screens

import androidx.annotation.StringRes
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.AIRPLANE_SIZE_SCALE_DEFAULT
import com.chaners.guiyuan.settings.AIRPLANE_SIZE_SCALE_MAX
import com.chaners.guiyuan.settings.AIRPLANE_SIZE_SCALE_MIN
import com.chaners.guiyuan.settings.AIRPLANE_WEIGHT_DEFAULT
import com.chaners.guiyuan.settings.AIRPLANE_WEIGHT_MAX
import com.chaners.guiyuan.settings.AIRPLANE_WEIGHT_MIN
import com.chaners.guiyuan.settings.BATTERY_TOP_OFFSET_UI_MAX
import com.chaners.guiyuan.settings.BATTERY_TOP_OFFSET_UI_MIN
import com.chaners.guiyuan.settings.BATTERY_TOP_TEXT_UI_SCALE_DEFAULT
import com.chaners.guiyuan.settings.BOTH_SIDES_INFO_SCALE_DEFAULT
import com.chaners.guiyuan.settings.BOTH_SIDES_INFO_SCALE_MAX
import com.chaners.guiyuan.settings.BOTH_SIDES_INFO_SCALE_MIN
import com.chaners.guiyuan.settings.COMBINED_SCALE_DEFAULT
import com.chaners.guiyuan.settings.COMBINED_SCALE_MAX
import com.chaners.guiyuan.settings.COMBINED_SCALE_MIN
import com.chaners.guiyuan.settings.ContentLayout
import com.chaners.guiyuan.settings.LOW_BATTERY_THRESHOLD_DEFAULT
import com.chaners.guiyuan.settings.LOW_BATTERY_THRESHOLD_MAX
import com.chaners.guiyuan.settings.LOW_BATTERY_THRESHOLD_MIN
import com.chaners.guiyuan.settings.MOBILE_TYPE_SIZE_SCALE_MAX
import com.chaners.guiyuan.settings.MOBILE_TYPE_SIZE_SCALE_MIN
import com.chaners.guiyuan.settings.NETWORK_TOP_OFFSET_MAX
import com.chaners.guiyuan.settings.NETWORK_TOP_OFFSET_MIN
import com.chaners.guiyuan.settings.NO_SIM_SIZE_SCALE_DEFAULT
import com.chaners.guiyuan.settings.NO_SIM_SIZE_SCALE_MAX
import com.chaners.guiyuan.settings.NO_SIM_SIZE_SCALE_MIN
import com.chaners.guiyuan.settings.OUTER_WEIGHT_SCALE_DEFAULT
import com.chaners.guiyuan.settings.OUTER_WEIGHT_SCALE_MAX
import com.chaners.guiyuan.settings.OUTER_WEIGHT_SCALE_MIN
import com.chaners.guiyuan.settings.SignalDotArrangement
import com.chaners.guiyuan.settings.TOP_CHARGE_ICON_UI_SCALE_DEFAULT
import com.chaners.guiyuan.settings.TOP_CHARGE_ICON_UI_SCALE_MAX
import com.chaners.guiyuan.settings.TOP_CHARGE_ICON_UI_SCALE_MIN
import com.chaners.guiyuan.settings.TOP_TEXT_UI_SCALE_MAX
import com.chaners.guiyuan.settings.TOP_TEXT_UI_SCALE_MIN
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.WIFI_SIZE_SCALE_DEFAULT
import com.chaners.guiyuan.settings.WIFI_SIZE_SCALE_MAX
import com.chaners.guiyuan.settings.WIFI_SIZE_SCALE_MIN
import com.chaners.guiyuan.settings.WIFI_STANDARD_SCALE_DEFAULT
import com.chaners.guiyuan.settings.WIFI_STANDARD_SIZE_SCALE_MAX
import com.chaners.guiyuan.settings.WIFI_STANDARD_SIZE_SCALE_MIN
import com.chaners.guiyuan.settings.WIFI_WEIGHT_DEFAULT
import com.chaners.guiyuan.settings.WIFI_WEIGHT_MAX
import com.chaners.guiyuan.settings.WIFI_WEIGHT_MIN
import com.chaners.guiyuan.settings.WifiStandardMode
import com.chaners.guiyuan.settings.mobileTypeScaleDefault
import com.chaners.guiyuan.settings.topChargingIconUiScale
import com.chaners.guiyuan.settings.topOffsetYUi
import com.chaners.guiyuan.settings.topTextUiScale
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.SliderDefaults

/** A stable setting identity, not a lazy row index or a localized title. */
internal enum class FeatureNumber(
    @StringRes val titleRes: Int,
    private val settingBinding: FeatureSettingsData.() -> FeatureNumberSpec,
) {
    COMBINED_SIZE(R.string.combined_size, {
        setting(
            visual.combinedScale, ratioRange(COMBINED_SCALE_MIN..COMBINED_SCALE_MAX, 7, COMBINED_SCALE_DEFAULT),
            write = visualRepo::setCombinedScale,
        )
    }),
    OUTER_WEIGHT(R.string.outer_weight, {
        setting(
            visual.outerWeightScale, ratioRange(OUTER_WEIGHT_SCALE_MIN..OUTER_WEIGHT_SCALE_MAX, 11, OUTER_WEIGHT_SCALE_DEFAULT),
            write = visualRepo::setOuterWeightScale,
        )
    }),
    WIFI_OFFSET(R.string.wifi_vertical_offset, {
        setting(visual.wifiOffsetY, offsetRange, visual.layout == ContentLayout.BATTERY_CENTER, visualRepo::setWifiOffsetY)
    }),
    MOBILE_OFFSET(R.string.mobile_type_vertical_offset, {
        setting(
            visual.mobileTypeOffsetY, offsetRange, visual.layout == ContentLayout.BATTERY_CENTER,
            visualRepo::setMobileTypeOffsetY,
        )
    }),
    TOP_INFO_OFFSET(R.string.top_info_vertical_offset, {
        setting(
            topOffsetYUi(visual.topOffsetY),
            offsetRange.copy(valueRange = BATTERY_TOP_OFFSET_UI_MIN..BATTERY_TOP_OFFSET_UI_MAX),
            visual.layout != ContentLayout.BATTERY_CENTER, visualRepo::setTopOffsetY,
        )
    }),
    MOBILE_BOTTOM_OFFSET(R.string.mobile_type_bottom_offset, {
        setting(
            visual.mobileTypeBottomOffsetY, offsetRange, visual.centeredMobileSignal, visualRepo::setMobileTypeBottomOffsetY,
        )
    }),
    SIGNAL_DOT_OFFSET(R.string.mobile_signal_dot_vertical_offset, {
        setting(
            visual.activeSignalDotOffsetY, offsetRange, visual.numericArrangement != SignalDotArrangement.BOTH_SIDES,
            visualRepo::setSignalDotOffsetY,
        )
    }),
    BOTH_SIDES_ACTIVITY_SIZE(R.string.both_sides_activity_size, {
        setting(
            visual.bothSidesActivityScale,
            ratioRange(BOTH_SIDES_INFO_SCALE_MIN..BOTH_SIDES_INFO_SCALE_MAX, 9, BOTH_SIDES_INFO_SCALE_DEFAULT),
            visual.numericBothSides && visual.bothSidesShowActivity, visualRepo::setBothSidesActivityScale,
        )
    }),
    BOTH_SIDES_ACTIVITY_OFFSET(R.string.both_sides_activity_vertical_offset, {
        setting(
            visual.bothSidesActivityOffsetY, offsetRange, visual.numericBothSides && visual.bothSidesShowActivity,
            visualRepo::setBothSidesActivityOffsetY,
        )
    }),
    BOTH_SIDES_CHARGING_OFFSET(R.string.both_sides_charging_vertical_offset, {
        setting(
            visual.bothSidesChargingOffsetY, offsetRange,
            visual.numericBothSides && visual.bothSidesBottomCharging && visual.showChargingIcon, visualRepo::setBothSidesChargingOffsetY,
        )
    }),
    LOW_BATTERY(R.string.low_battery_threshold, {
        setting(
            feature.lowBatteryThreshold.toFloat(),
            NumericSliderRange(
                valueRange = LOW_BATTERY_THRESHOLD_MIN.toFloat()..LOW_BATTERY_THRESHOLD_MAX.toFloat(),
                unit = NumericSliderUnit.PERCENT,
                steps = LOW_BATTERY_THRESHOLD_MAX - LOW_BATTERY_THRESHOLD_MIN - 1,
                keyPoints = listOf(LOW_BATTERY_THRESHOLD_DEFAULT.toFloat()),
                magnetThreshold = 0f,
                hapticEffect = SliderDefaults.SliderHapticEffect.Step,
            ),
        ) { featureRepo.setLowBatteryThreshold(it.roundToInt()) }
    }),
    TOP_TEXT_SIZE(R.string.battery_top_text_size, {
        setting(
            topTextUiScale(visual.topTextScale),
            ratioRange(TOP_TEXT_UI_SCALE_MIN..TOP_TEXT_UI_SCALE_MAX, 23, BATTERY_TOP_TEXT_UI_SCALE_DEFAULT),
            visual.showTopReadout, visualRepo::setTopTextScale,
        )
    }),
    TOP_CHARGING_SIZE(R.string.battery_top_charging_icon_size, {
        setting(
            topChargingIconUiScale(visual.topChargingIconScale),
            ratioRange(TOP_CHARGE_ICON_UI_SCALE_MIN..TOP_CHARGE_ICON_UI_SCALE_MAX, 23, TOP_CHARGE_ICON_UI_SCALE_DEFAULT),
            visual.showChargingIcon, visualRepo::setTopChargingIconScale,
        )
    }),
    WIFI_SIZE(R.string.wifi_size, {
        setting(
            visual.wifiScale, ratioRange(WIFI_SIZE_SCALE_MIN..WIFI_SIZE_SCALE_MAX, 16, WIFI_SIZE_SCALE_DEFAULT),
            write = visualRepo::setWifiScale,
        )
    }),
    WIFI_WEIGHT(R.string.wifi_weight, {
        setting(
            visual.wifiWeight.toFloat(), weightRange(WIFI_WEIGHT_MIN..WIFI_WEIGHT_MAX, WIFI_WEIGHT_DEFAULT),
        ) { visualRepo.setWifiWeight(it.roundToInt()) }
    }),
    WIFI_STANDARD_SIZE(R.string.wifi_standard_size, {
        setting(
            visual.wifiStandardScale,
            ratioRange(WIFI_STANDARD_SIZE_SCALE_MIN..WIFI_STANDARD_SIZE_SCALE_MAX, 16, WIFI_STANDARD_SCALE_DEFAULT),
            visual.wifiStandardMode != WifiStandardMode.OFF, visualRepo::setWifiStandardScale,
        )
    }),
    AIRPLANE_SIZE(R.string.airplane_size, {
        setting(
            visual.airplaneScale, ratioRange(AIRPLANE_SIZE_SCALE_MIN..AIRPLANE_SIZE_SCALE_MAX, 16, AIRPLANE_SIZE_SCALE_DEFAULT),
            write = visualRepo::setAirplaneScale,
        )
    }),
    AIRPLANE_WEIGHT(R.string.airplane_weight, {
        setting(
            visual.airplaneWeight.toFloat(), weightRange(AIRPLANE_WEIGHT_MIN..AIRPLANE_WEIGHT_MAX, AIRPLANE_WEIGHT_DEFAULT),
        ) { visualRepo.setAirplaneWeight(it.roundToInt()) }
    }),
    NO_SIM_SIZE(R.string.no_sim_size, {
        setting(
            visual.noSimScale, ratioRange(NO_SIM_SIZE_SCALE_MIN..NO_SIM_SIZE_SCALE_MAX, 16, NO_SIM_SIZE_SCALE_DEFAULT),
            write = visualRepo::setNoSimScale,
        )
    }),
    MOBILE_TYPE_SIZE(R.string.mobile_type_size, {
        setting(
            visual.mobileTypeScale,
            ratioRange(MOBILE_TYPE_SIZE_SCALE_MIN..MOBILE_TYPE_SIZE_SCALE_MAX, 16, mobileTypeScaleDefault(visual.layout)),
            write = visualRepo::setMobileTypeScale,
        )
    });

    fun bind(settings: FeatureSettingsData): FeatureNumberSpec = settingBinding(settings)

    fun ownerKey(visual: VisualCfg): String = when (this) {
        LOW_BATTERY, WIFI_STANDARD_SIZE -> ""
        // One persisted offset per layout; switching SIM mode changes the editing context.
        SIGNAL_DOT_OFFSET -> "${visual.layout.persistedValue}:${visual.dualSignal}"
        else -> visual.layout.persistedValue
    }
}

internal data class FeatureNumberSpec(
    val value: Float,
    val range: NumericSliderRange,
    val enabled: Boolean,
    val write: (Float) -> Unit,
)

private val offsetRange = NumericSliderRange(
    valueRange = NETWORK_TOP_OFFSET_MIN..NETWORK_TOP_OFFSET_MAX,
    unit = NumericSliderUnit.INTEGER,
    steps = 19,
    keyPoints = listOf(0f),
    magnetThreshold = 0.035f,
    hapticEffect = SliderDefaults.SliderHapticEffect.Step,
)

private fun ratioRange(range: ClosedFloatingPointRange<Float>, steps: Int, default: Float) = NumericSliderRange(
    valueRange = range,
    unit = NumericSliderUnit.RATIO,
    steps = steps,
    keyPoints = listOf(default),
    magnetThreshold = 0.035f,
    hapticEffect = SliderDefaults.SliderHapticEffect.Step,
)

private fun weightRange(range: IntRange, default: Int) = NumericSliderRange(
    valueRange = range.first.toFloat()..range.last.toFloat(),
    unit = NumericSliderUnit.PERCENT,
    steps = 13,
    keyPoints = listOf(default.toFloat()),
    magnetThreshold = 0.035f,
    hapticEffect = SliderDefaults.SliderHapticEffect.Step,
)

/** One binding supplies both the slider and its modal with value, range and writer. */
private fun FeatureSettingsData.setting(
    value: Float,
    range: NumericSliderRange,
    visible: Boolean = true,
    write: (Float) -> Unit,
): FeatureNumberSpec = FeatureNumberSpec(value, range, feature.enabled && visible, write)

private val VisualCfg.numericArrangement: SignalDotArrangement
    get() = if (dualSignal) dualRowDotArrangement else singleRowDotArrangement

private val VisualCfg.numericBothSides: Boolean
    get() = dualSignal && numericArrangement == SignalDotArrangement.BOTH_SIDES
