package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.BATTERY_TOP_VERTICAL_OFFSET_UI_MAX
import com.chaners.guiyuan.settings.BATTERY_TOP_VERTICAL_OFFSET_UI_MIN
import com.chaners.guiyuan.settings.COMBINED_SCALE_DEFAULT
import com.chaners.guiyuan.settings.COMBINED_SCALE_MAX
import com.chaners.guiyuan.settings.COMBINED_SCALE_MIN
import com.chaners.guiyuan.settings.ContentLayout
import com.chaners.guiyuan.settings.OUTER_WEIGHT_SCALE_DEFAULT
import com.chaners.guiyuan.settings.OUTER_WEIGHT_SCALE_MAX
import com.chaners.guiyuan.settings.OUTER_WEIGHT_SCALE_MIN
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.VisualRepo
import com.chaners.guiyuan.settings.topOffsetYUi
import top.yukonga.miuix.kmp.basic.SliderDefaults

@Composable
internal fun ColumnScope.featureLayoutOffsetsAndSize(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
) {
    featureBatteryCenteredOffsets(search, visual, visualRepo, enabled)
    featureRelativePositionOffsets(search, visual, visualRepo, enabled)
    featureLayoutSize(search, visual, visualRepo, enabled)
}

@Composable
private fun ColumnScope.featureBatteryCenteredOffsets(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
) {
    AnimatedPreferenceGroup(visible = visual.layout == ContentLayout.BATTERY_CENTER) {
        if (search.matches(R.string.wifi_vertical_offset)) {
            IndicatorVerticalOffsetSlider(
                value = visual.wifiOffsetY,
                onValueChange = visualRepo::setWifiOffsetY,
                titleRes = R.string.wifi_vertical_offset,
                iconRes = R.drawable.ic_material_symbol_wifi,
                enabled = enabled && visual.layout == ContentLayout.BATTERY_CENTER,
            )
        }
        if (search.matches(R.string.mobile_type_vertical_offset)) {
            IndicatorVerticalOffsetSlider(
                value = visual.mobileTypeOffsetY,
                onValueChange = visualRepo::setMobileTypeOffsetY,
                titleRes = R.string.mobile_type_vertical_offset,
                iconRes = R.drawable.ic_material_symbol_5g,
                enabled = enabled && visual.layout == ContentLayout.BATTERY_CENTER,
            )
        }
    }
}

@Composable
private fun ColumnScope.featureRelativePositionOffsets(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
) {
    AnimatedPreferenceGroup(visible = visual.layout != ContentLayout.BATTERY_CENTER) {
        val topInfoVerticalOffsetUi =
            topOffsetYUi(
                visual.topOffsetY,
            )
        if (search.matches(R.string.top_info_vertical_offset)) {
            NumericSliderPreference(
                value = topInfoVerticalOffsetUi,
                onValueChange = visualRepo::setTopOffsetY,
                presentation = NumericSliderPresentation(
                    title = stringResource(R.string.top_info_vertical_offset),
                    startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_height, enabled) },
                ),
                enabled = enabled && visual.layout != ContentLayout.BATTERY_CENTER,
                range = NumericSliderRange(
                    valueRange = BATTERY_TOP_VERTICAL_OFFSET_UI_MIN.. BATTERY_TOP_VERTICAL_OFFSET_UI_MAX,
                    unit = NumericSliderUnit.INTEGER,
                    steps = 19,
                    keyPoints = listOf(0f),
                    magnetThreshold = 0.035f,
                    hapticEffect = SliderDefaults.SliderHapticEffect.Step,
                ),
            )
        }
    }
    AnimatedPreferenceGroup(visible = visual.centeredMobileSignal) {
        if (search.matches(R.string.mobile_type_bottom_offset)) {
            IndicatorVerticalOffsetSlider(
                value = visual.mobileTypeBottomOffsetY,
                onValueChange = visualRepo::setMobileTypeBottomOffsetY,
                titleRes = R.string.mobile_type_bottom_offset,
                iconRes = R.drawable.ic_material_symbol_5g,
                enabled = enabled && visual.centeredMobileSignal,
            )
        }
    }
}

@Composable
private fun ColumnScope.featureLayoutSize(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
) {
    if (search.matches(R.string.combined_size)) {
        NumericSliderPreference(
            value = visual.combinedScale,
            onValueChange = visualRepo::setCombinedScale,
            presentation = NumericSliderPresentation(
                title = stringResource(R.string.combined_size),
                startAction = { SemanticLeadingIcon(R.drawable.ic_battery_ring_outline, enabled, R.drawable.ic_material_symbol_open_in_full) },
            ),
            enabled = enabled,
            range = NumericSliderRange(
                valueRange = COMBINED_SCALE_MIN..COMBINED_SCALE_MAX,
                unit = NumericSliderUnit.RATIO,
                steps = 7,
                keyPoints = listOf(COMBINED_SCALE_DEFAULT),
                magnetThreshold = 0.035f,
                hapticEffect = SliderDefaults.SliderHapticEffect.Step,
            ),
        )
    }
}

@Composable
internal fun ColumnScope.featureOuterWeight(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
) {
    if (search.matches(R.string.outer_weight)) {
        NumericSliderPreference(
            value = visual.outerWeightScale,
            onValueChange = visualRepo::setOuterWeightScale,
            presentation = NumericSliderPresentation(
                title = stringResource(R.string.outer_weight),
                startAction = { SemanticLeadingIcon(R.drawable.ic_battery_ring_outline, enabled, R.drawable.ic_material_symbol_line_weight) },
                summary = stringResource(R.string.outer_weight_summary),
            ),
            enabled = enabled,
            range = NumericSliderRange(
                valueRange = OUTER_WEIGHT_SCALE_MIN..OUTER_WEIGHT_SCALE_MAX,
                unit = NumericSliderUnit.RATIO,
                steps = 11,
                keyPoints = listOf(OUTER_WEIGHT_SCALE_DEFAULT),
                magnetThreshold = 0.035f,
                hapticEffect = SliderDefaults.SliderHapticEffect.Step,
            ),
        )
    }
}
