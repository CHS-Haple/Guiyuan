package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.ContentLayout
import com.chaners.guiyuan.settings.VisualCfg

@Composable
internal fun ColumnScope.featureLayoutOffsetsAndSize(
    search: PageSearch,
    visual: VisualCfg,
    enabled: Boolean,
) {
    featureLayoutSize(search, enabled)
    featureBatteryCenteredOffsets(search, visual, enabled)
    featureRelativePositionOffsets(search, visual, enabled)
}

@Composable
private fun ColumnScope.featureBatteryCenteredOffsets(
    search: PageSearch,
    visual: VisualCfg,
    enabled: Boolean,
) {
    AnimatedPreferenceGroup(visible = visual.layout == ContentLayout.BATTERY_CENTER) {
        if (search.matches(R.string.wifi_vertical_offset)) {
            IndicatorVerticalOffsetSlider(
                target = FeatureNumber.WIFI_OFFSET,
                iconRes = R.drawable.ic_material_symbol_wifi,
                enabled = enabled && visual.layout == ContentLayout.BATTERY_CENTER,
            )
        }
        if (search.matches(R.string.mobile_type_vertical_offset)) {
            IndicatorVerticalOffsetSlider(
                target = FeatureNumber.MOBILE_OFFSET,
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
    enabled: Boolean,
) {
    AnimatedPreferenceGroup(visible = visual.layout != ContentLayout.BATTERY_CENTER) {
        if (search.matches(R.string.top_info_vertical_offset)) {
            FeatureNumericSlider(
                target = FeatureNumber.TOP_INFO_OFFSET,
                startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_height, enabled) },
            )
        }
    }
    AnimatedPreferenceGroup(visible = visual.centeredMobileSignal) {
        if (search.matches(R.string.mobile_type_bottom_offset)) {
            IndicatorVerticalOffsetSlider(
                target = FeatureNumber.MOBILE_BOTTOM_OFFSET,
                iconRes = R.drawable.ic_material_symbol_5g,
                enabled = enabled && visual.centeredMobileSignal,
            )
        }
    }
}

@Composable
private fun ColumnScope.featureLayoutSize(
    search: PageSearch,
    enabled: Boolean,
) {
    if (search.matches(R.string.combined_size)) {
        FeatureNumericSlider(
            target = FeatureNumber.COMBINED_SIZE,
            startAction = { SemanticLeadingIcon(R.drawable.ic_battery_ring_outline, enabled, R.drawable.ic_material_symbol_open_in_full) },
        )
    }
}

@Composable
internal fun ColumnScope.featureOuterWeight(
    search: PageSearch,
    enabled: Boolean,
) {
    if (search.matches(R.string.outer_weight)) {
        FeatureNumericSlider(
            target = FeatureNumber.OUTER_WEIGHT,
            startAction = { SemanticLeadingIcon(R.drawable.ic_battery_ring_outline, enabled, R.drawable.ic_material_symbol_line_weight) },
            summary = stringResource(R.string.outer_weight_summary),
        )
    }
}
