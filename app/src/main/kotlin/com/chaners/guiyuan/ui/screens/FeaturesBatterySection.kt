package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.BatteryColorSchemeLibrary
import com.chaners.guiyuan.settings.FeatureCfg
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.VisualRepo
import top.yukonga.miuix.kmp.preference.SwitchPreference

internal data class BatteryFeatureSnapshot(
    val visual: VisualCfg,
    val cfg: FeatureCfg,
    val library: BatteryColorSchemeLibrary,
    val weight: FeatureWeightUi,
)

internal data class BatteryFeatureDialogs(
    val colorOpen: Boolean,
    val onOpenColor: () -> Unit,
    val weightOpen: Boolean,
    val onOpenWeight: () -> Unit,
)

internal fun androidx.compose.foundation.lazy.LazyListScope.featureBatterySection(
    search: PageSearch,
    state: BatteryFeatureSnapshot,
    visualRepo: VisualRepo,
    dialogs: BatteryFeatureDialogs,
    bothSidesChargingSearch: Boolean,
) {
    if (search.filtering) {
        Section(R.string.section_battery, key = "features-battery") {
            batteryColorChoice(search, state, dialogs)
            batteryThreshold(search, state)
            batteryTopReadout(search, state, visualRepo, dialogs)
            batteryChargingIcon(search, state, visualRepo, bothSidesChargingSearch)
        }
        return
    }
    GroupedPreferenceSection(R.string.section_battery, "features-battery", listOf(
        PreferenceCardItem("colors") {
            batteryColorChoice(search, state, dialogs)
        },
        PreferenceCardItem("threshold") {
            batteryThreshold(search, state)
        },
        PreferenceCardItem("readout") {
            batteryTopReadout(search, state, visualRepo, dialogs)
        },
        PreferenceCardItem("charging") {
            batteryChargingIcon(search, state, visualRepo, bothSidesChargingSearch)
        },
    ))
}

@Composable
private fun ColumnScope.batteryColorChoice(
    search: PageSearch,
    state: BatteryFeatureSnapshot,
    dialogs: BatteryFeatureDialogs,
) {
    val featureCfg = state.cfg
    val schemeLibrary = state.library
    val colorSheetOpen = dialogs.colorOpen
    val onOpenColorSheet = dialogs.onOpenColor

    if (search.matches(R.string.battery_colors)) {
        BatteryColorPreference(
            library = schemeLibrary,
            enabled = featureCfg.enabled,
            holdDownState = colorSheetOpen,
            onClick = {
                onOpenColorSheet()
            },
        )
    }
}

@Composable
private fun ColumnScope.batteryThreshold(
    search: PageSearch,
    state: BatteryFeatureSnapshot,
) {
    val featureCfg = state.cfg
    if (search.matches(R.string.low_battery_threshold)) {
        FeatureNumericSlider(
            target = FeatureNumber.LOW_BATTERY,
            summary = stringResource(R.string.low_battery_threshold_summary),
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_battery_alert, featureCfg.enabled) },
        )
    }
}

@Composable
private fun ColumnScope.batteryTopReadout(
    search: PageSearch,
    state: BatteryFeatureSnapshot,
    visualRepo: VisualRepo,
    dialogs: BatteryFeatureDialogs,
) {
    val visual = state.visual
    val enabled = state.cfg.enabled
    val weight = state.weight
    val weightDialogOpen = dialogs.weightOpen
    val onOpenWeightDialog = dialogs.onOpenWeight

    if (search.matches(R.string.battery_top_readout) ||
        (search.filtering && !visual.showTopReadout &&
            search.any(R.string.battery_top_text_size, R.string.battery_top_text_weight,
                R.string.battery_text_follow_battery_color))) {
        SwitchPreference(
            title = stringResource(R.string.battery_top_readout),
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_battery_5_bar, enabled) },
            summary = stringResource(R.string.battery_top_readout_summary),
            checked = visual.showTopReadout,
            enabled = enabled,
            onCheckedChange = visualRepo::setTopReadout,
        )
    }
    AnimatedPreferenceGroup(visible = visual.showTopReadout) {
        if (search.matches(R.string.battery_top_text_size)) {
            FeatureNumericSlider(
                target = FeatureNumber.TOP_TEXT_SIZE,
                startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_battery_5_bar, enabled && visual.showTopReadout, R.drawable.ic_material_symbol_open_in_full) },
            )
        }
        if (search.matches(R.string.battery_top_text_weight)) {
            NativeWeightSlider(
                value = visual.topTextWeight,
                onValueChange = visualRepo::setTopTextWeight,
                weight = weight.copy(enabled = weight.enabled && visual.showTopReadout),
                dialogOpen = weightDialogOpen,
                onOpenDialog = onOpenWeightDialog,
            )
        }
        if (search.matches(R.string.battery_text_follow_battery_color)) {
            SwitchPreference(
                title = stringResource(R.string.battery_text_follow_battery_color),
                startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_battery_5_bar, enabled, R.drawable.ic_material_symbol_colorize) },
                summary = stringResource(R.string.battery_text_follow_battery_color_summary),
                checked = visual.topTextFollowsBatteryColor,
                enabled = enabled,
                onCheckedChange = visualRepo::setTopTextFollowsBatteryColor,
            )
        }
    }
}

@Composable
private fun ColumnScope.batteryChargingIcon(
    search: PageSearch,
    state: BatteryFeatureSnapshot,
    visualRepo: VisualRepo,
    bothSidesChargingSearch: Boolean,
) {
    val visual = state.visual
    val enabled = state.cfg.enabled

    if (search.matches(R.string.battery_charging_icon) ||
        (search.filtering && !visual.showChargingIcon &&
            (search.any(R.string.battery_top_charging_icon_size,
                R.string.battery_top_charging_icon_position,
                R.string.charging_icon_follow_battery_color) || bothSidesChargingSearch))) {
        SwitchPreference(
            title = stringResource(R.string.battery_charging_icon),
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_bolt, enabled) },
            summary = stringResource(R.string.battery_charging_icon_summary),
            checked = visual.showChargingIcon,
            enabled = enabled,
            onCheckedChange = visualRepo::setChargingIcon,
        )
    }
    AnimatedPreferenceGroup(
        visible = visual.showChargingIcon,
    ) {
        if (search.matches(R.string.battery_top_charging_icon_position)) {
            ChargingPositionPreference(visual, enabled, visualRepo::setTopChargingIconOnLeft)
        }
        if (search.matches(R.string.battery_top_charging_icon_size)) {
            FeatureNumericSlider(
                target = FeatureNumber.TOP_CHARGING_SIZE,
                summary = stringResource(R.string.battery_charging_size_summary),
                startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_bolt, enabled && visual.showChargingIcon, R.drawable.ic_material_symbol_open_in_full) },
            )
        }
        if (search.matches(R.string.charging_icon_follow_battery_color)) {
            SwitchPreference(
                title = stringResource(R.string.charging_icon_follow_battery_color),
                startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_bolt, enabled, R.drawable.ic_material_symbol_colorize) },
                summary = stringResource(R.string.charging_icon_follow_battery_color_summary),
                checked = visual.topChargingIconFollowsBatteryColor,
                enabled = enabled,
                onCheckedChange =
                    visualRepo::setTopChargingIconFollowsBatteryColor,
            )
        }
    }
}

@Composable
private fun ChargingPositionPreference(
    visual: VisualCfg,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val positionEnabled = enabled && visual.showChargingIcon && visual.showTopReadout
    UiDropdownPreference(
        items = listOf(
            stringResource(R.string.battery_charging_position_left),
            stringResource(R.string.battery_charging_position_right),
        ),
        selectedIndex = if (visual.topChargingIconOnLeft) 0 else 1,
        title = stringResource(R.string.battery_top_charging_icon_position),
        summary = if (visual.showTopReadout) null
            else stringResource(R.string.battery_charging_position_unavailable),
        startAction = {
            SemanticLeadingIcon(
                R.drawable.ic_material_symbol_bolt,
                positionEnabled,
                R.drawable.ic_material_symbol_swap_horiz,
            )
        },
        enabled = positionEnabled,
        onSelectedIndexChange = { index -> if (positionEnabled) onChange(index == 0) },
    )
}
