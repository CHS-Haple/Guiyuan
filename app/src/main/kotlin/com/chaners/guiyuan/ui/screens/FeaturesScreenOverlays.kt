package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.WifiStandardMode

internal data class FeaturesOverlayToggles(
    val mobileWeight: IntegerEditor,
    val batteryWeight: IntegerEditor,
    val wifiStandardWeight: IntegerEditor,
    val reset: MutableState<Boolean>,
    val colors: MutableState<Boolean>,
    val vpnColor: MutableState<Boolean>,
)

@Composable
internal fun rememberFeatureOverlays(visual: VisualCfg): FeaturesOverlayToggles = FeaturesOverlayToggles(
    mobileWeight = key(visual.layout.persistedValue, visual.typography.family.name, visual.typography.mode.name) {
        rememberIntegerEditor()
    },
    batteryWeight = key(visual.layout.persistedValue, visual.typography.family.name, visual.typography.mode.name) {
        rememberIntegerEditor()
    },
    // Wi-Fi standard weight is global, unlike the battery and mobile profile values.
    wifiStandardWeight = key(visual.typography.family.name, visual.typography.mode.name) {
        rememberIntegerEditor()
    },
    reset = rememberSaveable { mutableStateOf(false) },
    colors = rememberSaveable { mutableStateOf(false) },
    vpnColor = rememberSaveable { mutableStateOf(false) },
)

@Composable
internal fun FeaturesScreenOverlays(
    resources: FeatureResources,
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
        readColor = { resources.settings.visualRepo.current().vpnNetworkColor },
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
    resources: FeatureResources,
    toggles: FeaturesOverlayToggles,
) {
    val visual = resources.settings.visual
    val repo = resources.settings.visualRepo
    fun currentWeightConfig(profile: Boolean): VisualCfg? {
        if (!resources.settings.featureRepo.current().enabled) return null
        return repo.current().takeIf {
            it.typography == visual.typography && (!profile || it.layout == visual.layout)
        }
    }
    FeaturesWeightDialog(
        editor = toggles.mobileWeight,
        weight = resources.battery.mobileWeight,
        onConfirmed = { value ->
            if (currentWeightConfig(profile = true) != null) repo.setMobileTypeWeight(value)
        },
    )
    val wifi = resources.battery.wifiStandardWeight
    FeaturesWeightDialog(
        editor = toggles.wifiStandardWeight,
        weight = wifi,
        onConfirmed = { value ->
            val current = currentWeightConfig(profile = false)
            if (current != null && current.wifiStandardMode != WifiStandardMode.OFF) {
                repo.setWifiStandardWeight(if (value == wifi.nativeDefault) 0 else value)
            }
        },
    )
    FeaturesWeightDialog(
        editor = toggles.batteryWeight,
        weight = resources.battery.batteryWeight.let {
            it.copy(enabled = it.enabled && visual.showTopReadout)
        },
        onConfirmed = { value ->
            if (currentWeightConfig(profile = true)?.showTopReadout == true) repo.setTopTextWeight(value)
        },
    )
}
