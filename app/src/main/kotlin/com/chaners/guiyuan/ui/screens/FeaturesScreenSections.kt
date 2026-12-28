package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.BatteryColorSchemeLibrary
import com.chaners.guiyuan.settings.FeatureCfg
import com.chaners.guiyuan.settings.FeatureRepo
import com.chaners.guiyuan.settings.LayoutProfiles
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.VisualRepo
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class FeaturesSectionSettings(
    val search: PageSearch,
    val feature: FeatureCfg,
    val featureRepo: FeatureRepo,
    val layouts: LayoutProfiles,
    val visualRepo: VisualRepo,
) {
    val visual: VisualCfg get() = layouts.active
}

internal data class FeaturesSectionResources(
    val mobileWeight: FeatureWeightUi,
    val batteryWeight: FeatureWeightUi,
    val wifiStandardWeight: FeatureWeightUi,
    val schemes: BatteryColorSchemeLibrary,
)

internal data class FeaturesSectionUi(
    val mobileWeightOpen: Boolean,
    val batteryWeightOpen: Boolean,
    val wifiStandardWeightOpen: Boolean,
    val colorSheetOpen: Boolean,
    val vpnColorSheetOpen: Boolean,
    val ioBusy: Boolean,
)

internal data class FeaturesSectionActions(
    val openMobileWeight: () -> Unit,
    val openBatteryWeight: () -> Unit,
    val openWifiStandardWeight: () -> Unit,
    val openColorSheet: () -> Unit,
    val openVpnColorSheet: () -> Unit,
    val export: () -> Unit,
    val import: () -> Unit,
    val reset: () -> Unit,
)

// Shared search semantics for both section inclusion and its visible child controls.
internal fun PageSearch.matchesBothSidesActivity(): Boolean = filtering && any(
    R.string.both_sides_activity_title,
    R.string.both_sides_idle_activity_title,
    R.string.both_sides_activity_size,
    R.string.both_sides_activity_vertical_offset,
)

internal fun PageSearch.matchesBothSidesCharging(): Boolean = filtering && any(
    R.string.both_sides_charging_title,
    R.string.both_sides_charging_vertical_offset,
)

private data class FeatureSectionsMatching(
    val display: Boolean,
    val layout: Boolean,
    val typography: Boolean,
    val network: Boolean,
    val battery: Boolean,
    val management: Boolean,
    val bothSidesCharging: Boolean,
) {
    val hasResults: Boolean get() = display || layout || typography || network || battery || management
}

private fun PageSearch.matchFeatureSections(showChargingIcon: Boolean): FeatureSectionsMatching {
    val charging = matchesBothSidesCharging()
    return FeatureSectionsMatching(
        display = anyFrom(FeatureSearchIds.display),
        layout = anyFrom(FeatureSearchIds.layout),
        typography = anyFrom(FeatureSearchIds.typography),
        network = anyFrom(FeatureSearchIds.network),
        battery = anyFrom(FeatureSearchIds.battery) || (charging && !showChargingIcon),
        management = anyFrom(FeatureSearchIds.management),
        bothSidesCharging = charging,
    )
}

internal fun LazyListScope.featureScreenSections(
    settings: FeaturesSectionSettings,
    resources: FeaturesSectionResources,
    ui: FeaturesSectionUi,
    actions: FeaturesSectionActions,
) {
    val matches = settings.search.matchFeatureSections(settings.visual.showChargingIcon)
    featureScreenDisplayLayoutNetwork(settings, resources, ui, actions, matches)
    featureScreenBatteryManagement(settings, resources, ui, actions, matches)
    if (settings.search.filtering && !matches.hasResults) featureScreenEmptySearch()
}

private fun LazyListScope.featureScreenDisplayLayoutNetwork(
    settings: FeaturesSectionSettings,
    resources: FeaturesSectionResources,
    ui: FeaturesSectionUi,
    actions: FeaturesSectionActions,
    matches: FeatureSectionsMatching,
) {
    val (search, featureCfg, featureRepo, layouts, visualRepo) = settings
    val visual = layouts.active
    if (!search.filtering && matches.layout) {
        featureContentLayoutSection(settings, resources.wifiStandardWeight.nativeDefault)
    }
    if (matches.display) {
        featureDisplaySection(search, featureCfg, featureRepo, visual, visualRepo)
    }
    if (matches.layout) {
        featureLayoutSection(
            settings = settings,
            wifiStandardNativeWeight = resources.wifiStandardWeight.nativeDefault,
            bothSidesChargingSearch = matches.bothSidesCharging,
        )
    }
    if (matches.typography) {
        featureTypographySection(search, visual, visualRepo, featureCfg.enabled)
    }
    if (matches.network) {
        featureNetworkSection(
            search = search,
            state = NetworkFeatureState(
                visual = visual,
                enabled = featureCfg.enabled,
                weight = resources.mobileWeight,
                standardWeight = resources.wifiStandardWeight,
            ),
            visualRepo = visualRepo,
            dialogs = NetworkFeatureDialogs(
                mobileWeight = NetworkOverlay(ui.mobileWeightOpen, actions.openMobileWeight),
                wifiStandardWeight = NetworkOverlay(ui.wifiStandardWeightOpen, actions.openWifiStandardWeight),
                vpnColor = NetworkOverlay(ui.vpnColorSheetOpen, actions.openVpnColorSheet),
            ),
        )
    }
}

private fun LazyListScope.featureScreenBatteryManagement(
    settings: FeaturesSectionSettings,
    resources: FeaturesSectionResources,
    ui: FeaturesSectionUi,
    actions: FeaturesSectionActions,
    matches: FeatureSectionsMatching,
) {
    val (search, featureCfg, featureRepo, layouts, visualRepo) = settings
    val visual = layouts.active
    if (matches.battery) {
        featureBatterySection(
            search = search,
            state = BatteryFeatureSnapshot(visual, featureCfg, resources.schemes, resources.batteryWeight),
            repositories = BatteryFeatureRepositories(visualRepo, featureRepo),
            dialogs = BatteryFeatureDialogs(
                colorOpen = ui.colorSheetOpen,
                onOpenColor = actions.openColorSheet,
                weightOpen = ui.batteryWeightOpen,
                onOpenWeight = actions.openBatteryWeight,
            ),
            bothSidesChargingSearch = matches.bothSidesCharging,
        )
    }
    if (matches.management) {
        featureManagementSection(
            search = search,
            ioBusy = ui.ioBusy,
            onExport = actions.export,
            onImport = actions.import,
            onReset = actions.reset,
        )
    }
}

private fun LazyListScope.featureScreenEmptySearch() {
    item {
        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.feature_search_empty),
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onSurfaceContainerVariant,
            )
        }
    }
}
