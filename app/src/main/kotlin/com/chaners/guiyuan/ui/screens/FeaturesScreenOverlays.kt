package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.BATTERY_TOP_TEXT_WEIGHT_MAX
import com.chaners.guiyuan.settings.BATTERY_TOP_TEXT_WEIGHT_MIN

internal data class FeaturesOverlayToggles(
    val mobileWeight: MutableState<Boolean>,
    val batteryWeight: MutableState<Boolean>,
    val wifiStandardWeight: MutableState<Boolean>,
    val reset: MutableState<Boolean>,
    val colors: MutableState<Boolean>,
    val vpnColor: MutableState<Boolean>,
)

@Composable
internal fun rememberFeaturesOverlayToggles(): FeaturesOverlayToggles = FeaturesOverlayToggles(
    mobileWeight = rememberSaveable { mutableStateOf(false) },
    batteryWeight = rememberSaveable { mutableStateOf(false) },
    wifiStandardWeight = rememberSaveable { mutableStateOf(false) },
    reset = rememberSaveable { mutableStateOf(false) },
    colors = rememberSaveable { mutableStateOf(false) },
    vpnColor = rememberSaveable { mutableStateOf(false) },
)

@Composable
internal fun FeaturesScreenOverlays(
    resources: FeaturesScreenResources,
    backup: FeaturesBackupController,
    toggles: FeaturesOverlayToggles,
) {
    FeaturesConfirmationDialog(
        show = backup.state.pendingImport != null,
        labels = FeaturesConfirmText(R.string.config_restore_title, R.string.config_restore_confirm),
        busy = backup.state.busy,
        onDismiss = { backup.state.pendingImport = null },
        onConfirm = backup.onRestore,
    )
    BatteryColorBottomSheet(
        show = toggles.colors.value,
        library = resources.battery.schemes,
        repository = resources.battery.repository,
        onDismiss = { toggles.colors.value = false },
    )
    VpnNetworkColorSheet(
        show = toggles.vpnColor.value,
        color = resources.settings.visual.vpnNetworkColor,
        rememberedColor = resources.settings.visual.vpnNetworkLastColor,
        onColorChange = resources.settings.visualRepo::setVpnNetworkColor,
        onDismiss = { toggles.vpnColor.value = false },
    )
    FeaturesScreenWeightOverlays(resources, toggles)
    FeaturesConfirmationDialog(
        show = toggles.reset.value,
        labels = FeaturesConfirmText(
            R.string.restore_feature_defaults,
            R.string.restore_feature_defaults_dialog_summary,
        ),
        busy = false,
        onDismiss = { toggles.reset.value = false },
        onConfirm = {
            toggles.reset.value = false
            resources.settings.featureRepo.reset()
            resources.settings.visualRepo.resetToDefaults()
        },
    )
}

@Composable
private fun FeaturesScreenWeightOverlays(
    resources: FeaturesScreenResources,
    toggles: FeaturesOverlayToggles,
) {
    FeaturesWeightDialog(
        show = toggles.mobileWeight.value,
        model = FeaturesWeightDialogModel(
            R.string.mobile_type_weight, resources.battery.mobileWeight,
            resources.settings.visual.mobileTypeWeight, 200..1000,
        ),
        onDismiss = { toggles.mobileWeight.value = false },
        onConfirmed = resources.settings.visualRepo::setMobileTypeWeight,
    )
    val wifi = resources.battery.wifiStandardWeight
    FeaturesWeightDialog(
        show = toggles.wifiStandardWeight.value && wifi.enabled,
        model = FeaturesWeightDialogModel(
            R.string.wifi_standard_weight, wifi,
            resources.settings.visual.wifiStandardWeight.takeIf { it != 0 } ?: wifi.nativeDefault ?: 400,
            1..1000,
        ),
        onDismiss = { toggles.wifiStandardWeight.value = false },
        onConfirmed = { value -> resources.settings.visualRepo.setWifiStandardWeight(
            if (value == wifi.nativeDefault) 0 else value,
        ) },
    )
    FeaturesWeightDialog(
        show = toggles.batteryWeight.value,
        model = FeaturesWeightDialogModel(
            R.string.battery_top_text_weight,
            resources.battery.batteryWeight,
            resources.settings.visual.topTextWeight,
            BATTERY_TOP_TEXT_WEIGHT_MIN..BATTERY_TOP_TEXT_WEIGHT_MAX,
        ),
        onDismiss = { toggles.batteryWeight.value = false },
        onConfirmed = resources.settings.visualRepo::setTopTextWeight,
    )
}
