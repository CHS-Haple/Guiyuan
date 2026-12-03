package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.BOTH_SIDES_BOTTOM_INFO_SCALE_DEFAULT
import com.chaners.guiyuan.settings.BOTH_SIDES_BOTTOM_INFO_SCALE_MAX
import com.chaners.guiyuan.settings.BOTH_SIDES_BOTTOM_INFO_SCALE_MIN
import com.chaners.guiyuan.settings.SignalDotArrangement
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.VisualRepo
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
internal fun ColumnScope.featureLayoutBothSides(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
) {
    val bothSidesActivitySearch = search.matchesBothSidesActivity()
    val bothSidesChargingSearch = search.matchesBothSidesCharging()
    val bothSidesArrangement = visual.dualSignal &&
        visual.dualRowDotArrangement == SignalDotArrangement.BOTH_SIDES
    if (search.matches(R.string.both_sides_activity_title) ||
        (bothSidesActivitySearch && !visual.bothSidesShowActivity)) {
        SwitchPreference(
            title = stringResource(R.string.both_sides_activity_title),
            summary = stringResource(
                if (bothSidesArrangement) R.string.both_sides_activity_summary
                else R.string.both_sides_activity_unavailable_summary,
            ),
            checked = visual.bothSidesShowActivity,
            enabled = enabled && bothSidesArrangement,
            startAction = {
                SemanticLeadingIcon(R.drawable.ic_guiyuan_network_activity_triangles, enabled && bothSidesArrangement)
            },
            onCheckedChange = visualRepo::setBothSidesShowActivity,
        )
    }
    AnimatedPreferenceGroup(visible = bothSidesArrangement) {
        featureBothSidesActivityOptions(search, visual, visualRepo, enabled && bothSidesArrangement)
        featureBothSidesChargingOptions(search, visual, visualRepo, enabled && bothSidesArrangement, bothSidesChargingSearch)
    }
}

@Composable
private fun ColumnScope.featureBothSidesActivityOptions(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
) {
    AnimatedPreferenceGroup(visible = visual.bothSidesShowActivity) {
        featureBothSidesIdleActivity(search, visual, visualRepo, enabled)
        featureBothSidesActivityScale(search, visual, visualRepo, enabled && visual.bothSidesShowActivity)
        featureBothSidesActivityVerticalOffset(search, visual, visualRepo, enabled && visual.bothSidesShowActivity)
    }
}

@Composable
private fun ColumnScope.featureBothSidesIdleActivity(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
) {
        if (search.matches(R.string.both_sides_idle_activity_title)) {
            SwitchPreference(
                title = stringResource(R.string.both_sides_idle_activity_title),
                summary = stringResource(R.string.both_sides_idle_activity_summary),
                checked = visual.bothSidesHideIdleActivity,
                enabled = enabled,
                startAction = {
                    SemanticLeadingIcon(
                        R.drawable.ic_guiyuan_network_activity_triangles,
                        enabled,
                        R.drawable.ic_material_symbol_visibility_off,
                    )
                },
                onCheckedChange = visualRepo::setBothSidesHideIdleActivity,
            )
        }
}

@Composable
private fun ColumnScope.featureBothSidesActivityScale(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
) {
        if (search.matches(R.string.both_sides_activity_size)) {
            NumericSliderPreference(
                value = visual.bothSidesActivityScale,
                onValueChange = visualRepo::setBothSidesActivityScale,
                presentation = NumericSliderPresentation(
                    title = stringResource(R.string.both_sides_activity_size),
                    startAction = {
                        SemanticLeadingIcon(
                            R.drawable.ic_guiyuan_network_activity_triangles,
                            enabled,
                            R.drawable.ic_material_symbol_open_in_full,
                        )
                    },
                ),
                enabled = enabled,
                range = NumericSliderRange(
                    valueRange = BOTH_SIDES_BOTTOM_INFO_SCALE_MIN..BOTH_SIDES_BOTTOM_INFO_SCALE_MAX,
                    unit = NumericSliderUnit.RATIO,
                    steps = 9,
                    keyPoints = listOf(BOTH_SIDES_BOTTOM_INFO_SCALE_DEFAULT),
                    magnetThreshold = 0.035f,
                    hapticEffect = SliderDefaults.SliderHapticEffect.Step,
                ),
            )
        }
}

@Composable
private fun ColumnScope.featureBothSidesActivityVerticalOffset(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
) {
        if (search.matches(R.string.both_sides_activity_vertical_offset)) {
            IndicatorVerticalOffsetSlider(
                value = visual.bothSidesActivityOffsetY,
                onValueChange = visualRepo::setBothSidesActivityOffsetY,
                titleRes = R.string.both_sides_activity_vertical_offset,
                iconRes = R.drawable.ic_guiyuan_network_activity_triangles,
                enabled = enabled,
            )
        }
}

@Composable
private fun ColumnScope.featureBothSidesChargingOptions(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
    bothSidesChargingSearch: Boolean,
) {
    if (search.matches(R.string.both_sides_charging_title) ||
        (bothSidesChargingSearch && !visual.bothSidesBottomCharging)) {
        SwitchPreference(
            title = stringResource(R.string.both_sides_charging_title),
            summary = stringResource(R.string.both_sides_charging_summary),
            checked = visual.bothSidesBottomCharging,
            enabled = enabled && visual.showChargingIcon,
            startAction = {
                SemanticLeadingIcon(R.drawable.ic_material_symbol_bolt, enabled)
            },
            onCheckedChange = visualRepo::setBothSidesBottomCharging,
        )
    }
    AnimatedPreferenceGroup(visible = visual.bothSidesBottomCharging && visual.showChargingIcon) {
        if (search.matches(R.string.both_sides_charging_vertical_offset)) {
            IndicatorVerticalOffsetSlider(
                value = visual.bothSidesChargingOffsetY,
                onValueChange = visualRepo::setBothSidesChargingOffsetY,
                titleRes = R.string.both_sides_charging_vertical_offset,
                iconRes = R.drawable.ic_material_symbol_bolt,
                enabled = enabled && visual.bothSidesBottomCharging && visual.showChargingIcon,
            )
        }
    }
}
