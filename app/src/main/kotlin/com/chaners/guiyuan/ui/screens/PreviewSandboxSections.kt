package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.SignalDotArrangement
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.WifiStandardMode
import com.chaners.guiyuan.ui.components.signalValueText
import com.chaners.guiyuan.xposed.RenderModel
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun SandboxPrimarySection(
    state: PreviewSandboxUiState,
    renderModel: RenderModel,
    visual: VisualCfg,
) {
    Column(Modifier.fillMaxWidth()) {
        SmallTitle(stringResource(R.string.home_preview_section_preview))
        Card(
            modifier =
                Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            insideMargin = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Text(
                text = stringResource(R.string.home_preview_live_title),
                style = MiuixTheme.textStyles.headline1.copy(fontWeight = FontWeight.Medium),
                color = MiuixTheme.colorScheme.onSurfaceContainer,
            )
            SandboxFullPreview(state, renderModel, visual)
        }
    }
}

internal val previewBatteryRange = NumericSliderRange(
    valueRange = 0f..100f,
    unit = NumericSliderUnit.PERCENT,
)

@Composable
internal fun previewSandboxRows(
    display: PreviewSandboxDisplay,
    choices: PreviewSandboxOptions,
    visual: VisualCfg,
    actions: PreviewSandboxActions,
    batteryEditor: IntegerEditor,
) {
    val state = display.state
    val parasiteActive = display.parasiteActive
    val onParasiteChange = actions.ui.onParasiteChange
    Card(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
    ) {
        SwitchPreference(
            checked = parasiteActive,
            onCheckedChange = { enabled ->
                onParasiteChange(enabled, state)
            },
            title = stringResource(R.string.home_preview_parasite_title),
            summary = stringResource(R.string.home_preview_parasite_summary),
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_bacteriophage) },
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        )
    }
    previewSandboxNetworkRows(state, choices, visual, actions)
    previewSandboxBatteryRows(state, choices, actions, batteryEditor)
}

@Composable
private fun previewSandboxNetworkRows(
    state: PreviewSandboxUiState,
    choices: PreviewSandboxOptions,
    visual: VisualCfg,
    actions: PreviewSandboxActions,
) {
    val onNetworkModeChange = actions.network.onNetworkModeChange
    SmallTitle(stringResource(R.string.home_preview_section_network))
    UiTabRow(
        tabs = choices.network.networkMode,
        selectedTabIndex = previewNetworkTabs.indexOf(state.networkMode),
        onTabSelected = { index ->
            previewNetworkTabs.getOrNull(index)?.let { mode ->
                onNetworkModeChange(mode)
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 12.dp),
        inCard = false,
    )
    Card(
        modifier =
            Modifier
                .padding(horizontal = 12.dp)
                .padding(bottom = 12.dp),
    ) {
        SandboxNetworkContents(state, visual, choices, actions)
    }
}

@Composable
private fun SandboxNetworkContents(
    state: PreviewSandboxUiState,
    visual: VisualCfg,
    choices: PreviewSandboxOptions,
    actions: PreviewSandboxActions,
) {
    SandboxSimSelection(state, choices, actions)
    SandboxWifiControls(state, visual, choices, actions)
    SandboxMobileControls(state, choices, actions)
    SandboxActivityControls(state, visual, choices, actions)
    SwitchPreference(
        checked = state.vpnVisible,
        onCheckedChange = actions.network.onVpnVisibleChange,
        title = stringResource(R.string.home_preview_vpn),
        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_vpn_key) },
        insideMargin = SandboxPrefInsideMargin,
    )
}

@Composable
private fun SandboxSimSelection(
    state: PreviewSandboxUiState,
    choices: PreviewSandboxOptions,
    actions: PreviewSandboxActions,
) {
    val onSimCardsChange = actions.sims.selection.onSimCardsChange
    val onDataSimChange = actions.sims.selection.onDataSimChange
                        SandboxSegmentedField(
                            field = SandboxField.Sim,
                            options = choices.network.dualSim,
                            selectedIndex = state.simCards.ordinal,
                            onSelected = { index ->
                                PreviewSimCards.entries.getOrNull(index)?.let(onSimCardsChange)
                            },
                        )
                        AnimatedPreferenceGroup(visible = state.mobileOptionsVisible && state.simCards == PreviewSimCards.BOTH) {
                            UiDropdownPreference(
                                title = stringResource(R.string.home_preview_data_sim_title),
                                startAction = {
                                    SemanticLeadingIcon(
                                        R.drawable.ic_material_symbol_sim_card,
                                        detailRes = R.drawable.ic_material_symbol_swap_horiz_w500,
                                    )
                                },
                                items = choices.network.dataSim,
                                selectedIndex = state.dataSim.ordinal,
                                onSelectedIndexChange = { index ->
                                    PreviewDataSim.entries.getOrNull(index)?.let { selected ->
                                        onDataSimChange(selected)
                                    }
                                },
                                insideMargin = SandboxPrefInsideMargin,
                                maxHeight = 240.dp,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }

}

@Composable
private fun SandboxWifiControls(
    state: PreviewSandboxUiState,
    visual: VisualCfg,
    choices: PreviewSandboxOptions,
    actions: PreviewSandboxActions,
) {
    val onWifiStateChange = actions.network.onWifiStateChange
    val onWifiSignalLevelChange = actions.network.onWifiSignalLevelChange
                        AnimatedPreferenceGroup(visible = state.networkMode == PreviewNetworkMode.WIFI) {
                            UiDropdownPreference(
                                title = stringResource(R.string.home_preview_wifi_state_title),
                                startAction = {
                                    SemanticLeadingIcon(
                                        iconRes = R.drawable.ic_material_symbol_wifi,
                                        detailRes = R.drawable.ic_material_symbol_swap_horiz,
                                    )
                                },
                                items = choices.network.wifi,
                                selectedIndex = state.wifiState.ordinal,
                                onSelectedIndexChange = { index ->
                                    PreviewWifiState.entries.getOrNull(index)?.let(onWifiStateChange)
                                },
                                insideMargin = SandboxPrefInsideMargin,
                                maxHeight = 280.dp,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            SandboxWifiStandardControl(state, visual, actions.network.onWifiStandardChange)
                            ThumbSliderPreference(
                                value = state.wifiSignalLevel.toFloat(),
                                onValueChange = { value ->
                                    onWifiSignalLevelChange(value.roundToInt().coerceIn(0, 3))
                                },
                                presentation = NumericSliderPresentation(
                                    title = stringResource(R.string.home_preview_wifi_signal_title),
                                    startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_wifi) },
                                    insideMargin = SandboxPrefInsideMargin,
                                    valueText = signalValueText(state.wifiSignalLevel),
                                ),
                                range = NumericSliderRange(
                                    valueRange = 0f..3f,
                                    unit = NumericSliderUnit.INTEGER,
                                    steps = 2,
                                    hapticEffect = SliderDefaults.SliderHapticEffect.Step,
                                    keyPoints = listOf(0f, 1f, 2f, 3f),
                                ),
                            )
                        }


}

@Composable
private fun SandboxWifiStandardControl(
    state: PreviewSandboxUiState,
    visual: VisualCfg,
    onChange: (PreviewWifiStandard) -> Unit,
) {
    AnimatedPreferenceGroup(
        visible = state.wifiState.allowsStandard,
    ) {
        val standardEnabled = visual.wifiStandardMode != WifiStandardMode.OFF
        UiDropdownPreference(
            title = stringResource(R.string.home_preview_wifi_standard_title),
            summary = if (standardEnabled) null else
                stringResource(R.string.home_preview_wifi_standard_disabled),
            startAction = {
                SemanticLeadingIcon(R.drawable.ic_guiyuan_wifi_standard, standardEnabled)
            },
            items = PreviewWifiStandard.entries.map { "Wi-Fi ${it.number}" },
            selectedIndex = state.wifiStandard.ordinal,
            enabled = standardEnabled,
            onSelectedIndexChange = { index ->
                if (standardEnabled) PreviewWifiStandard.entries.getOrNull(index)
                    ?.let(onChange)
            },
            insideMargin = SandboxPrefInsideMargin,
            maxHeight = 280.dp,
        )
    }
}

@Composable
private fun SandboxMobileControls(
    state: PreviewSandboxUiState,
    choices: PreviewSandboxOptions,
    actions: PreviewSandboxActions,
) {
    val onMobileNetworkChange = actions.sims.first.onMobileNetworkChange
    val onMobileSignalLevelChange = actions.sims.first.onMobileSignalLevelChange
    val onSim2SignalLevelChange = actions.sims.second.onSim2SignalLevelChange
    val onSim2NetworkChange = actions.sims.second.onSim2NetworkChange
                        AnimatedPreferenceGroup(visible = state.mobileOptionsVisible && state.sim1Active) {
                            SandboxMobileDropdown(
                                titleRes = if (state.simCards == PreviewSimCards.BOTH) R.string.home_preview_sim1_network_title
                                    else R.string.home_preview_mobile_network_title,
                                choices = choices.network.mobileChoices,
                                options = choices.network.mobileOptions,
                                network = state.mobileNetwork,
                                onChange = onMobileNetworkChange,
                            )
                        }
                        AnimatedPreferenceGroup(visible = state.sim1Active || !state.hasSim) {
                            SandboxMobileSignalSlider(
                                titleRes = if (state.simCards == PreviewSimCards.BOTH) R.string.home_preview_sim1_signal_title
                                    else R.string.home_preview_mobile_signal_title,
                                level = state.mobileSignalLevel,
                                enabled = state.mobileControlsEnabled && state.sim1Active,
                                summary = when {
                                    state.airplaneMode -> stringResource(R.string.home_preview_mobile_disabled_airplane)
                                    !state.sim1Active -> stringResource(R.string.home_preview_mobile_disabled_no_sim)
                                    else -> null
                                },
                                onChange = onMobileSignalLevelChange,
                            )
                        }
                        AnimatedPreferenceGroup(visible = state.sim2Active) {
                            AnimatedPreferenceGroup(visible = state.mobileOptionsVisible && state.sim2Active) {
                                SandboxMobileDropdown(
                                    titleRes = R.string.home_preview_sim2_network_title,
                                    choices = choices.network.mobileChoices,
                                    options = choices.network.mobileOptions,
                                    network = state.sim2MobileNetwork,
                                    onChange = onSim2NetworkChange,
                                )
                            }
                            SandboxMobileSignalSlider(
                                titleRes = R.string.home_preview_sim2_signal_title,
                                level = state.sim2SignalLevel,
                                enabled = state.mobileControlsEnabled && state.sim2Active,
                                summary = when {
                                    state.airplaneMode -> stringResource(R.string.home_preview_mobile_disabled_airplane)
                                    !state.sim2Active -> stringResource(R.string.home_preview_mobile_disabled_no_sim)
                                    else -> null
                                },
                                onChange = onSim2SignalLevelChange,
                            )
                        }

}

@Composable
private fun SandboxActivityControls(
    state: PreviewSandboxUiState,
    visual: VisualCfg,
    choices: PreviewSandboxOptions,
    actions: PreviewSandboxActions,
) {
    val onNetworkActivityChange = actions.network.onNetworkActivityChange
    val onAirplaneModeChange = actions.network.onAirplaneModeChange
    val activitySupported = visual.dualSignal &&
        visual.dualRowDotArrangement == SignalDotArrangement.BOTH_SIDES && state.dualLevels != null
                        UiDropdownPreference(
                            title = stringResource(R.string.home_preview_activity_state_title),
                            summary = if (activitySupported) null
                                else stringResource(R.string.home_preview_activity_unavailable_summary),
                            enabled = activitySupported,
                            startAction = {
                                SemanticLeadingIcon(
                                    iconRes = R.drawable.ic_guiyuan_network_activity_triangles,
                                    detailRes = R.drawable.ic_material_symbol_swap_horiz,
                                )
                            },
                            items = choices.network.activity,
                            selectedIndex = state.networkActivity.ordinal,
                            onSelectedIndexChange = { index ->
                                if (activitySupported) {
                                    PreviewNetworkActivity.entries.getOrNull(index)
                                        ?.let(onNetworkActivityChange)
                                }
                            },
                            insideMargin = SandboxPrefInsideMargin,
                            maxHeight = 280.dp,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        SwitchPreference(
                            checked = state.airplaneMode,
                            onCheckedChange = { enabled ->
                                onAirplaneModeChange(enabled)
                            },
                            title = stringResource(R.string.home_preview_airplane_title),
                            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_airplanemode_active) },
                            summary = stringResource(R.string.home_preview_airplane_summary),
                            insideMargin = PaddingValues(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 18.dp),
                        )
}


@Composable
private fun previewSandboxBatteryRows(
    state: PreviewSandboxUiState,
    choices: PreviewSandboxOptions,
    actions: PreviewSandboxActions,
    editor: IntegerEditor,
) {
    val onBatteryPercentChange = actions.battery.onBatteryPercentChange
    val onBatteryModeChange = actions.battery.onBatteryModeChange
    val onChargingStateChange = actions.battery.onChargingStateChange
    SmallTitle(stringResource(R.string.home_preview_section_battery))
    Card(
        modifier =
            Modifier
                .padding(horizontal = 12.dp)
                .padding(bottom = 12.dp),
        insideMargin = PaddingValues(vertical = 8.dp),
    ) {
        NumericSliderPreference(
            value = state.batteryPercent.toFloat(),
            onValueChange = { value ->
                onBatteryPercentChange(value.roundToInt().coerceIn(0, 100))
            },
            presentation = NumericSliderPresentation(
                title = stringResource(R.string.home_preview_battery_level_title),
                startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_battery_5_bar) },
                insideMargin = SandboxPrefInsideMargin,
            ),
            range = previewBatteryRange,
            holdDownState = editor.editing,
            onOpenDialog = { editor.open(state.batteryPercent) },
        )
        SandboxSegmentedField(
            field = SandboxField.BatteryMode,
            options = choices.battery.modes,
            selectedIndex = state.batteryMode.ordinal,
            onSelected = { index ->
                onBatteryModeChange(PreviewBatteryMode.entries[index])
            },
        )
        SandboxSegmentedField(
            field = SandboxField.ChargingState,
            options = choices.battery.charging,
            selectedIndex = state.chargingState.ordinal,
            onSelected = { index ->
                onChargingStateChange(PreviewChargingState.entries[index])
            },
        )
    }
}
