package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.ContentLayout
import com.chaners.guiyuan.settings.NETWORK_TOP_OFFSET_MAX
import com.chaners.guiyuan.settings.NETWORK_TOP_OFFSET_MIN
import com.chaners.guiyuan.settings.SignalDotArrangement
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.VisualRepo
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.preference.SwitchPreference

internal fun LazyListScope.featureLayoutSection(
    settings: FeaturesSectionSettings,
    wifiStandardNativeWeight: Int?,
    bothSidesChargingSearch: Boolean,
) {
    val (search, feature, _, layouts, visualRepo) = settings
    val visual = layouts.active
    val enabled = feature.enabled
    val searching = search.filtering
    val bothSidesActivitySearch = search.matchesBothSidesActivity()
    val bothSidesSearch = bothSidesActivitySearch || bothSidesChargingSearch
    if (searching) {
        Section(R.string.section_layout_size, key = "features-layout-choices") {
            featureLayoutChoices(settings, wifiStandardNativeWeight, bothSidesSearch)
            featureLayoutSignalAdjustments(search, visual, visualRepo, enabled)
            featureLayoutBothSides(search, visual, visualRepo, enabled)
            featureLayoutOffsetsAndSize(search, visual, visualRepo, enabled)
            featureOuterWeight(search, visual, visualRepo, enabled)
        }
        return
    }

    GroupedPreferenceSection(R.string.section_layout_size, "features-layout", listOf(
        PreferenceCardItem("layout-selection") {
            featureLayoutSelection(settings, wifiStandardNativeWeight)
        },
        PreferenceCardItem("dual-signal") {
            featureDualSignalToggle(search, visual, visualRepo, enabled, bothSidesSearch)
        },
        PreferenceCardItem("signal-rows") {
            featureSignalRowChoices(search, visual, visualRepo, enabled, bothSidesSearch)
            featureLayoutSignalAdjustments(search, visual, visualRepo, enabled)
        },
        PreferenceCardItem("both-sides") {
            featureLayoutBothSides(search, visual, visualRepo, enabled)
        },
        PreferenceCardItem("geometry") {
            featureLayoutOffsetsAndSize(search, visual, visualRepo, enabled)
        },
        PreferenceCardItem("outer-weight") {
            featureOuterWeight(search, visual, visualRepo, enabled)
        },
    ))
}

@Composable
private fun ColumnScope.featureLayoutChoices(
    settings: FeaturesSectionSettings,
    wifiStandardNativeWeight: Int?,
    bothSidesSearch: Boolean,
) {
    val (search, feature, _, layouts, visualRepo) = settings
    val visual = layouts.active
    val enabled = feature.enabled
    featureLayoutSelection(settings, wifiStandardNativeWeight)
    featureDualSignalToggle(search, visual, visualRepo, enabled, bothSidesSearch)
    featureSignalRowChoices(search, visual, visualRepo, enabled, bothSidesSearch)
}

@Composable
private fun ColumnScope.featureLayoutSelection(
    settings: FeaturesSectionSettings,
    wifiStandardNativeWeight: Int?,
) {
    val (search, feature, _, layouts, visualRepo) = settings
    val visual = layouts.active
    val searching = search.filtering
    if (search.matches(R.string.content_layout_title) ||
        (searching && visual.layout != ContentLayout.BATTERY_CENTER &&
            search.any(R.string.wifi_vertical_offset, R.string.mobile_type_vertical_offset)) ||
        (searching && visual.layout == ContentLayout.BATTERY_CENTER &&
            search.matches(R.string.top_info_vertical_offset)) ||
        (searching && visual.centeredMobileSignal &&
            search.matches(R.string.mobile_signal_dot_vertical_offset))) {
        ContentLayoutPicker(
            layouts = layouts,
            enabled = feature.enabled,
            lowBatteryThreshold = feature.lowBatteryThreshold,
            wifiStandardNativeWeight = wifiStandardNativeWeight,
            onSelect = visualRepo::setLayout,
        )
    }
}

private data class DualRowOptions(val labels: List<String>, val bothSidesSearch: Boolean)

@Composable
private fun ColumnScope.featureSignalRowChoices(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
    bothSidesSearch: Boolean,
) {
    val signalDotArrangements = listOf(
        stringResource(R.string.signal_dot_arrangement_curved),
        stringResource(R.string.signal_dot_arrangement_horizontal),
    )
    val dualSignalDotArrangements = signalDotArrangements +
        stringResource(R.string.signal_dot_arrangement_both_sides)
    featureSingleRowSignalDots(search, visual, visualRepo, enabled, signalDotArrangements)
    featureDualRowSignalDots(
        search, visual, visualRepo, enabled,
        DualRowOptions(labels = dualSignalDotArrangements, bothSidesSearch = bothSidesSearch),
    )
}

@Composable
private fun ColumnScope.featureDualSignalToggle(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
    bothSidesSearch: Boolean,
) {
    val searching = search.filtering
    if (search.matches(R.string.dual_signal_title) ||
        (searching && !visual.dualSignal &&
            (search.any(R.string.dual_row_signal_dot_arrangement_title,
                R.string.mobile_signal_dot_vertical_offset) || bothSidesSearch))) {
        SwitchPreference(
            title = stringResource(R.string.dual_signal_title),
            startAction = {
                SemanticLeadingIcon(
                    R.drawable.ic_material_symbol_sim_cards,
                    enabled,
                )
            },
            summary = stringResource(R.string.dual_signal_summary),
            checked = visual.dualSignal,
            enabled = enabled,
            onCheckedChange = visualRepo::setDualSignal,
        )
    }
}

@Composable
private fun ColumnScope.featureSingleRowSignalDots(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
    signalDotArrangements: List<String>,
) {
    if (search.matches(R.string.single_row_signal_dot_arrangement_title)) {
        UiDropdownPreference(
            title = stringResource(R.string.single_row_signal_dot_arrangement_title),
            summary = stringResource(R.string.outer_signal_dots_only_summary),
            items = signalDotArrangements,
            selectedIndex = visual.singleRowDotArrangement.ordinal,
            enabled = enabled,
            startAction = {
                SemanticLeadingIcon(
                    R.drawable.ic_material_symbol_sim_card,
                    enabled,
                    R.drawable.ic_material_symbol_layers,
                )
            },
            onSelectedIndexChange = { index ->
                SignalDotArrangement.entries.getOrNull(index)?.let(visualRepo::setSingleRowDotArrangement)
            },
        )
    }
}

@Composable
private fun ColumnScope.featureDualRowSignalDots(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
    options: DualRowOptions,
) {
    AnimatedPreferenceGroup(visible = visual.dualSignal) {
        if (search.matches(R.string.dual_row_signal_dot_arrangement_title) ||
            (options.bothSidesSearch && visual.dualRowDotArrangement != SignalDotArrangement.BOTH_SIDES)) {
            UiDropdownPreference(
                title = stringResource(R.string.dual_row_signal_dot_arrangement_title),
                summary = stringResource(R.string.outer_signal_dots_only_summary),
                items = options.labels,
                selectedIndex = visual.dualRowDotArrangement.ordinal,
                enabled = enabled,
                startAction = {
                    SemanticLeadingIcon(
                        R.drawable.ic_material_symbol_sim_cards,
                        enabled,
                        R.drawable.ic_material_symbol_layers,
                    )
                },
                onSelectedIndexChange = { index ->
                    SignalDotArrangement.entries.getOrNull(index)?.let(visualRepo::setDualRowDotArrangement)
                },
            )
        }
    }
}

@Composable
private fun ColumnScope.featureLayoutSignalAdjustments(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
) {
    val activeDotArrangement =
        if (visual.dualSignal) visual.dualRowDotArrangement else visual.singleRowDotArrangement
    featureDotOffsets(search, visual, visualRepo, enabled, activeDotArrangement)
    featureLowerOpening(search, visual, visualRepo, enabled, activeDotArrangement)
}

@Composable
private fun ColumnScope.featureDotOffsets(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
    activeDotArrangement: SignalDotArrangement,
) {
    AnimatedPreferenceGroup(visible = activeDotArrangement != SignalDotArrangement.BOTH_SIDES) {
        if (search.matches(R.string.mobile_signal_dot_vertical_offset)) {
            NumericSliderPreference(
                value = visual.activeSignalDotOffsetY,
                onValueChange = visualRepo::setSignalDotOffsetY,
                presentation = NumericSliderPresentation(
                    title = stringResource(R.string.mobile_signal_dot_vertical_offset),
                    summary = stringResource(R.string.outer_signal_dots_only_summary),
                    startAction = {
                        SemanticLeadingIcon(
                            R.drawable.ic_material_symbol_signal_cellular_alt,
                            enabled,
                            R.drawable.ic_material_symbol_height_w500,
                        )
                    },
                ),
                enabled = enabled && activeDotArrangement != SignalDotArrangement.BOTH_SIDES,
                range = NumericSliderRange(
                    valueRange = NETWORK_TOP_OFFSET_MIN..NETWORK_TOP_OFFSET_MAX,
                    unit = NumericSliderUnit.INTEGER,
                    steps = 19,
                    keyPoints = listOf(0f),
                    magnetThreshold = 0.035f,
                    hapticEffect = SliderDefaults.SliderHapticEffect.Step,
                ),
            )
        }
    }
}

@Composable
private fun ColumnScope.featureLowerOpening(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
    activeDotArrangement: SignalDotArrangement,
) {
    val lowerOpeningOptions = listOf(
        stringResource(R.string.battery_lower_opening_follow),
        stringResource(R.string.battery_lower_opening_fixed),
    )
    AnimatedPreferenceGroup(visible = activeDotArrangement != SignalDotArrangement.BOTH_SIDES) {
        if (search.matches(R.string.battery_lower_opening_title)) {
            UiDropdownPreference(
                title = stringResource(R.string.battery_lower_opening_title),
                summary = stringResource(R.string.battery_lower_opening_summary),
                items = lowerOpeningOptions,
                selectedIndex = if (visual.fixedLowerOpening) 1 else 0,
                enabled = enabled,
                startAction = {
                    SemanticLeadingIcon(
                        R.drawable.ic_battery_ring_opening,
                        enabled,
                    )
                },
                onSelectedIndexChange = { index ->
                    if (index in lowerOpeningOptions.indices) {
                        visualRepo.setFixedLowerOpening(index == 1)
                    }
                },
            )
        }
    }
}
