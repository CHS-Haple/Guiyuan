package com.chaners.guiyuan.ui.screens

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.AIRPLANE_SIZE_SCALE_DEFAULT
import com.chaners.guiyuan.settings.AIRPLANE_SIZE_SCALE_MAX
import com.chaners.guiyuan.settings.AIRPLANE_SIZE_SCALE_MIN
import com.chaners.guiyuan.settings.AIRPLANE_WEIGHT_DEFAULT
import com.chaners.guiyuan.settings.AIRPLANE_WEIGHT_MAX
import com.chaners.guiyuan.settings.AIRPLANE_WEIGHT_MIN
import com.chaners.guiyuan.settings.MOBILE_TYPE_SIZE_SCALE_MAX
import com.chaners.guiyuan.settings.MOBILE_TYPE_SIZE_SCALE_MIN
import com.chaners.guiyuan.settings.NO_SIM_SIZE_SCALE_DEFAULT
import com.chaners.guiyuan.settings.NO_SIM_SIZE_SCALE_MAX
import com.chaners.guiyuan.settings.NO_SIM_SIZE_SCALE_MIN
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.VisualRepo
import com.chaners.guiyuan.settings.WifiStandardMode
import com.chaners.guiyuan.settings.WIFI_SIZE_SCALE_DEFAULT
import com.chaners.guiyuan.settings.WIFI_SIZE_SCALE_MAX
import com.chaners.guiyuan.settings.WIFI_SIZE_SCALE_MIN
import com.chaners.guiyuan.settings.WIFI_STANDARD_SIZE_SCALE_DEFAULT
import com.chaners.guiyuan.settings.WIFI_STANDARD_SIZE_SCALE_MAX
import com.chaners.guiyuan.settings.WIFI_STANDARD_SIZE_SCALE_MIN
import com.chaners.guiyuan.settings.WIFI_WEIGHT_DEFAULT
import com.chaners.guiyuan.settings.WIFI_WEIGHT_MAX
import com.chaners.guiyuan.settings.WIFI_WEIGHT_MIN
import com.chaners.guiyuan.settings.mobileTypeScaleDefault
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.SliderDefaults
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
        networkWifiControls(search, visual, visualRepo, enabled)
        networkWifiStandardControls(search, state, visualRepo, dialogs.wifiStandardWeight)
        networkAirplaneControls(search, visual, visualRepo, enabled)
        networkSimTypeControls(search, visual, visualRepo, enabled)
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
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
) {
    if (search.matches(R.string.wifi_size)) add(PreferenceCardItem("wifi_size") {
        NetworkSizeSlider(
            value = visual.wifiScale,
            onValueChange = visualRepo::setWifiScale,
            row = NetworkSizeRow.WIFI,
            defaultValue = WIFI_SIZE_SCALE_DEFAULT,
            enabled = enabled,
        )
    })
    if (search.matches(R.string.wifi_weight)) add(PreferenceCardItem("wifi_weight") {
        NetworkWeightSlider(
            value = visual.wifiWeight,
            onValueChange = visualRepo::setWifiWeight,
            row = NetworkWeightRow.WIFI,
            enabled = enabled,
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
                    NetworkSizeSlider(
                        value = visual.wifiStandardScale,
                        onValueChange = visualRepo::setWifiStandardScale,
                        row = NetworkSizeRow.WIFI_STANDARD,
                        defaultValue = WIFI_STANDARD_SIZE_SCALE_DEFAULT,
                        enabled = enabled && standardVisible,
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
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
) {
    if (search.matches(R.string.airplane_size)) add(PreferenceCardItem("airplane_size") {
        NetworkSizeSlider(
            value = visual.airplaneScale,
            onValueChange = visualRepo::setAirplaneScale,
            row = NetworkSizeRow.AIRPLANE,
            defaultValue = AIRPLANE_SIZE_SCALE_DEFAULT,
            enabled = enabled,
        )
    })
    if (search.matches(R.string.airplane_weight)) add(PreferenceCardItem("airplane_weight") {
        NetworkWeightSlider(
            value = visual.airplaneWeight,
            onValueChange = visualRepo::setAirplaneWeight,
            row = NetworkWeightRow.AIRPLANE,
            enabled = enabled,
        )
    })
}

private fun MutableList<PreferenceCardItem>.networkSimTypeControls(
    search: PageSearch,
    visual: VisualCfg,
    visualRepo: VisualRepo,
    enabled: Boolean,
) {
    if (search.matches(R.string.no_sim_size)) add(PreferenceCardItem("no_sim_size") {
        NetworkSizeSlider(
            value = visual.noSimScale,
            onValueChange = visualRepo::setNoSimScale,
            row = NetworkSizeRow.NO_SIM,
            defaultValue = NO_SIM_SIZE_SCALE_DEFAULT,
            enabled = enabled,
        )
    })
    if (search.matches(R.string.mobile_type_size)) add(PreferenceCardItem("mobile_type_size") {
        NetworkSizeSlider(
            value = visual.mobileTypeScale,
            onValueChange = visualRepo::setMobileTypeScale,
            row = NetworkSizeRow.MOBILE_TYPE,
            defaultValue = mobileTypeScaleDefault(visual.layout),
            enabled = enabled,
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

private enum class NetworkSizeRow(
    @StringRes val titleRes: Int,
    @DrawableRes val iconRes: Int,
    val range: ClosedFloatingPointRange<Float>,
) {
    WIFI(R.string.wifi_size, R.drawable.ic_material_symbol_wifi, WIFI_SIZE_SCALE_MIN..WIFI_SIZE_SCALE_MAX),
    WIFI_STANDARD(R.string.wifi_standard_size, R.drawable.ic_guiyuan_wifi_standard, WIFI_STANDARD_SIZE_SCALE_MIN..WIFI_STANDARD_SIZE_SCALE_MAX),
    AIRPLANE(R.string.airplane_size, R.drawable.ic_material_symbol_airplanemode_active, AIRPLANE_SIZE_SCALE_MIN..AIRPLANE_SIZE_SCALE_MAX),
    NO_SIM(R.string.no_sim_size, R.drawable.ic_material_symbol_sim_card, NO_SIM_SIZE_SCALE_MIN..NO_SIM_SIZE_SCALE_MAX),
    MOBILE_TYPE(R.string.mobile_type_size, R.drawable.ic_material_symbol_5g, MOBILE_TYPE_SIZE_SCALE_MIN..MOBILE_TYPE_SIZE_SCALE_MAX),
}

private enum class NetworkWeightRow(
    @StringRes val titleRes: Int,
    @DrawableRes val iconRes: Int,
    val range: IntRange,
    val defaultValue: Int,
) {
    WIFI(R.string.wifi_weight, R.drawable.ic_material_symbol_wifi, WIFI_WEIGHT_MIN..WIFI_WEIGHT_MAX, WIFI_WEIGHT_DEFAULT),
    AIRPLANE(R.string.airplane_weight, R.drawable.ic_material_symbol_airplanemode_active, AIRPLANE_WEIGHT_MIN..AIRPLANE_WEIGHT_MAX, AIRPLANE_WEIGHT_DEFAULT),
}

@Composable
private fun NetworkSizeSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    row: NetworkSizeRow,
    defaultValue: Float,
    enabled: Boolean,
) {
    NumericSliderPreference(
        value = value,
        onValueChange = onValueChange,
        presentation = NumericSliderPresentation(
            title = stringResource(row.titleRes),
            startAction = {
                SemanticLeadingIcon(
                    row.iconRes, enabled, R.drawable.ic_material_symbol_open_in_full,
                    detailAtTop = row == NetworkSizeRow.WIFI_STANDARD,
                )
            },
        ),
        enabled = enabled,
        range = NumericSliderRange(
            valueRange = row.range,
            unit = NumericSliderUnit.RATIO,
            steps = 16,
            keyPoints = listOf(defaultValue),
            magnetThreshold = 0.035f,
            hapticEffect = SliderDefaults.SliderHapticEffect.Step,
        ),
    )
}

@Composable
private fun NetworkWeightSlider(
    value: Int,
    onValueChange: (Int) -> Unit,
    row: NetworkWeightRow,
    enabled: Boolean,
) {
    NumericSliderPreference(
        value = value.toFloat(),
        onValueChange = { onValueChange(it.roundToInt()) },
        presentation = NumericSliderPresentation(
            title = stringResource(row.titleRes),
            startAction = {
                SemanticLeadingIcon(row.iconRes, enabled, R.drawable.ic_material_symbol_line_weight)
            },
        ),
        enabled = enabled,
        range = NumericSliderRange(
            valueRange = row.range.first.toFloat()..row.range.last.toFloat(),
            unit = NumericSliderUnit.PERCENT,
            steps = 13,
            keyPoints = listOf(row.defaultValue.toFloat()),
            magnetThreshold = 0.035f,
            hapticEffect = SliderDefaults.SliderHapticEffect.Step,
        ),
    )
}
