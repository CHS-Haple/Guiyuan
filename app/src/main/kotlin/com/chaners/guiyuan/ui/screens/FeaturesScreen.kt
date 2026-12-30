package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.ui.HubPageSearch
import top.yukonga.miuix.kmp.basic.SnackbarHostState

@Composable
internal fun FeaturesScreen(
    bottomContentPadding: Dp,
    visible: Boolean,
    snackbarState: SnackbarHostState,
    pageSearch: HubPageSearch,
) {
    val search = pageSearch.state
    val resources = rememberFeatureResources()
    val backup = rememberBackupController(snackbarState)
    val visual = resources.settings.visual
    val toggles = rememberFeatureOverlays(visual)
    val numericPage = FeatureNumericPage(resources.settings, rememberFeatureNumberEditor())
    LaunchedEffect(visible) {
        if (!visible) {
            search.close()
            numericPage.editor.input.dismiss()
            toggles.mobileWeight.dismiss()
            toggles.batteryWeight.dismiss()
            toggles.wifiStandardWeight.dismiss()
        }
    }
    CompositionLocalProvider(LocalFeatureNumericPage provides numericPage) {
        HubPage(
            title = stringResource(R.string.features_title),
            bottomContentPadding = bottomContentPadding,
            pageSearch = pageSearch,
            overlay = {
                FeaturesScreenOverlays(resources, backup, toggles)
                FeatureNumericDialog(numericPage)
            },
        ) {
            featureScreenSections(
                settings = FeaturesSectionSettings(
                    search, resources.settings.feature, resources.settings.featureRepo,
                    resources.settings.visual, resources.settings.visualRepo,
                ),
                resources = FeaturesSectionResources(
                    resources.battery.mobileWeight, resources.battery.batteryWeight,
                    resources.battery.wifiStandardWeight, resources.battery.schemes,
                ),
                ui = FeaturesSectionUi(
                    mobileWeightOpen = toggles.mobileWeight.editing,
                    batteryWeightOpen = toggles.batteryWeight.editing,
                    wifiStandardWeightOpen = toggles.wifiStandardWeight.editing,
                    colorSheetOpen = toggles.colors.value,
                    vpnColorSheetOpen = toggles.vpnColor.value,
                    ioBusy = backup.state.busy,
                ),
                actions = FeaturesSectionActions(
                    openMobileWeight = {
                        toggles.mobileWeight.open(resources.battery.mobileWeight.inputValue(visual.mobileTypeWeight))
                    },
                    openBatteryWeight = {
                        toggles.batteryWeight.open(resources.battery.batteryWeight.inputValue(visual.topTextWeight))
                    },
                    openWifiStandardWeight = {
                        val weight = resources.battery.wifiStandardWeight
                        val value = visual.wifiStandardWeight.takeIf { it != 0 } ?: weight.nativeDefault ?: 400
                        toggles.wifiStandardWeight.open(weight.inputValue(value))
                    },
                    openColorSheet = { toggles.colors.value = true },
                    openVpnColorSheet = { toggles.vpnColor.value = true },
                    export = backup.onExport,
                    import = backup.onImport,
                    reset = { toggles.reset.value = true },
                ),
            )
        }
    }
}
