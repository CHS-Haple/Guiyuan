package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.VisualRepo
import com.chaners.guiyuan.settings.WifiStandardMode
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference

internal data class NetworkFeatureState(
    val visual: VisualCfg,
    val enabled: Boolean,
    val weight: FeatureWeightUi,
    val standardWeight: FeatureWeightUi,
)

internal data class NetworkOverlay(
    val open: Boolean,
    val onOpen: () -> Unit,
)

internal data class NetworkFeatureDialogs(
    val mobileWeight: NetworkOverlay,
    val wifiStandardWeight: NetworkOverlay,
    val vpnColor: NetworkOverlay,
)

internal fun androidx.compose.foundation.lazy.LazyListScope.featureNetworkSection(
    search: PageSearch,
    state: NetworkFeatureState,
    visualRepo: VisualRepo,
    dialogs: NetworkFeatureDialogs,
) {
    val visual = state.visual
    val enabled = state.enabled
    val weight = state.weight
    GroupedPreferenceSection(R.string.section_network, "features-network", buildList {
        networkWifiControls(search, enabled)
        networkWifiStandardControls(search, state, visualRepo, dialogs.wifiStandardWeight)
        networkAirplaneControls(search, enabled)
        networkSimTypeControls(search, enabled)
        networkMobileWeight(search, visual, visualRepo, weight, dialogs.mobileWeight)
        networkFollowBatteryColor(search, visual, visualRepo, enabled)
        if (search.matches(R.string.vpn_network_color)) add(PreferenceCardItem("vpn_network_color") {
            ArrowPreference(
                title = stringResource(R.string.vpn_network_color),
                startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_vpn_key, enabled, R.drawable.ic_material_symbol_palette) },
                summary = stringResource(R.string.vpn_network_color_summary),
                enabled = enabled,
                holdDownState = dialogs.vpnColor.open,
                onClick = dialogs.vpnColor.onOpen,
                endActions = {
                    val color = visual.vpnNetworkColor
                    if (color == null) BatteryColorMosaic(size = SETTINGS_COLOR_PREVIEW_SIZE)
                    else BatteryColorDot(color = color, size = SETTINGS_COLOR_PREVIEW_SIZE)
                },
            )
        })
    })
}

private fun MutableList<PreferenceCardItem>.networkWifiControls(
    search: PageSearch,
    enabled: Boolean,
) {
    if (search.matches(R.string.wifi_size)) add(PreferenceCardItem("wifi_size") {
        FeatureNumericSlider(
            target = FeatureNumber.WIFI_SIZE,
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_wifi, enabled, R.drawable.ic_material_symbol_open_in_full) },
        )
    })
    if (search.matches(R.string.wifi_weight)) add(PreferenceCardItem("wifi_weight") {
        FeatureNumericSlider(
            target = FeatureNumber.WIFI_WEIGHT,
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_wifi, enabled, R.drawable.ic_material_symbol_line_weight) },
        )
    })
}

private fun MutableList<PreferenceCardItem>.networkWifiStandardControls(
    search: PageSearch,
    state: NetworkFeatureState,
    visualRepo: VisualRepo,
    dialog: NetworkOverlay,
) {
    val (visual, enabled, _, standardWeight) = state
    val standardVisible = visual.wifiStandardMode != WifiStandardMode.OFF
    val childMatches = search.any(R.string.wifi_standard_size, R.string.wifi_standard_weight)
    val showStandardParent = search.matches(R.string.wifi_standard_display) ||
        (search.filtering && !standardVisible && childMatches)
    if (showStandardParent || (standardVisible && childMatches)) {
        add(PreferenceCardItem("wifi_standard_display") {
            if (showStandardParent) WifiStandardModePreference(visual, visualRepo, enabled)
            AnimatedPreferenceGroup(visible = standardVisible) {
                if (search.matches(R.string.wifi_standard_size)) {
                    FeatureNumericSlider(
                        target = FeatureNumber.WIFI_STANDARD_SIZE,
                        startAction = { SemanticLeadingIcon(R.drawable.ic_guiyuan_wifi_standard, enabled && standardVisible, R.drawable.ic_material_symbol_open_in_full, detailAtTop = true) },
                    )
                }
                if (search.matches(R.string.wifi_standard_weight)) {
                    NativeWeightSlider(
                        value = visual.wifiStandardWeight,
                        onValueChange = visualRepo::setWifiStandardWeight,
                        weight = standardWeight,
                        dialogOpen = dialog.open,
                        onOpenDialog = dialog.onOpen,
                    )
                }
            }
        })
    }
}

@Composable
private fun WifiStandardModePreference(visual: VisualCfg, visualRepo: VisualRepo, enabled: Boolean) {
    UiDropdownPreference(
        items = listOf(
            stringResource(R.string.wifi_standard_off),
            stringResource(R.string.wifi_standard_follow_system),
            stringResource(R.string.wifi_standard_always),
        ),
        selectedIndex = visual.wifiStandardMode.ordinal,
        title = stringResource(R.string.wifi_standard_display),
        summary = stringResource(R.string.wifi_standard_display_summary),
        startAction = { SemanticLeadingIcon(R.drawable.ic_guiyuan_wifi_standard, enabled) },
        enabled = enabled,
        onSelectedIndexChange = { index ->
            WifiStandardMode.entries.getOrNull(index)?.let(visualRepo::setWifiStandardMode)
        },
    )
}

private fun MutableList<PreferenceCardItem>.networkAirplaneControls(
    search: PageSearch,
    enabled: Boolean,
) {
    if (search.matches(R.string.airplane_size)) add(PreferenceCardItem("airplane_size") {
        FeatureNumericSlider(
            target = FeatureNumber.AIRPLANE_SIZE,
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_airplanemode_active, enabled, R.drawable.ic_material_symbol_open_in_full) },
        )
    })
    if (search.matches(R.string.airplane_weight)) add(PreferenceCardItem("airplane_weight") {
        FeatureNumericSlider(
            target = FeatureNumber.AIRPLANE_WEIGHT,
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_airplanemode_active, enabled, R.drawable.ic_material_symbol_line_weight) },
        )
    })
}

private fun MutableList<PreferenceCardItem>.networkSimTypeControls(
    search: PageSearch,
    enabled: Boolean,
) {
    if (search.matches(R.string.no_sim_size)) add(PreferenceCardItem("no_sim_size") {
        FeatureNumericSlider(
            target = FeatureNumber.NO_SIM_SIZE,
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_sim_card, enabled, R.drawable.ic_material_symbol_open_in_full) },
        )
    })
    if (search.matches(R.string.mobile_type_size)) add(PreferenceCardItem("mobile_type_size") {
        FeatureNumericSlider(
            target = FeatureNumber.MOBILE_TYPE_SIZE,
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_5g, enabled, R.drawable.ic_material_symbol_open_in_full) },
        )
    })
}

private fun MutableList<PreferenceCardItem>.networkMobileWeight(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    weight: FeatureWeightUi,
    dialog: NetworkOverlay,
) {
    if (search.matches(R.string.mobile_type_weight)) add(PreferenceCardItem("mobile_type_weight") {
        NativeWeightSlider(
            value = visual.mobileTypeWeight,
            onValueChange = visualRepo::setMobileTypeWeight,
            weight = weight,
            dialogOpen = dialog.open,
            onOpenDialog = dialog.onOpen,
        )
    })
}

private fun MutableList<PreferenceCardItem>.networkFollowBatteryColor(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
) {
    if (search.matches(R.string.mobile_follow_battery_color)) add(PreferenceCardItem("mobile_follow_battery_color") {
        SwitchPreference(
            title = stringResource(R.string.mobile_follow_battery_color),
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_signal_cellular_alt, enabled, R.drawable.ic_material_symbol_colorize) },
            summary = stringResource(R.string.mobile_follow_battery_color_summary),
            checked = visual.mobileFollowsBatteryColor,
            enabled = enabled,
            onCheckedChange = visualRepo::setMobileFollowsBatteryColor,
        )
    })
    if (search.matches(R.string.center_follow_battery_color)) add(PreferenceCardItem("center_follow_battery_color") {
        SwitchPreference(
            title = stringResource(R.string.center_follow_battery_color),
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_wifi, enabled, R.drawable.ic_material_symbol_colorize) },
            summary = stringResource(R.string.center_follow_battery_color_summary),
            checked = visual.centerFollowsBatteryColor,
            enabled = enabled,
            onCheckedChange = visualRepo::setCenterFollowsBatteryColor,
        )
    })
}
