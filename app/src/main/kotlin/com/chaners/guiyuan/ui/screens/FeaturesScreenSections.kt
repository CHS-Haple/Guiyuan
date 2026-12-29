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
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.VisualRepo
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class FeaturesSectionSettings(
    val search: PageSearch,
    val feature: FeatureCfg,
    val featureRepo: FeatureRepo,
    val visual: VisualCfg,
    val visualRepo: VisualRepo,
)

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
    val geometry: Boolean,
    val signals: Boolean,
    val typography: Boolean,
    val network: Boolean,
    val battery: Boolean,
    val management: Boolean,
    val bothSidesCharging: Boolean,
) {
    val hasResults: Boolean get() = display || geometry || signals || typography || network || battery || management
}

private fun PageSearch.matchFeatureSections(visual: VisualCfg): FeatureSectionsMatching {
    val charging = matchesBothSidesCharging()
    return FeatureSectionsMatching(
        display = anyFrom(FeatureSearchIds.display),
        geometry = anyFrom(FeatureSearchIds.geometry) ||
            (filtering && visual.centeredMobileSignal && matches(R.string.mobile_signal_dot_vertical_offset)),
        signals = anyFrom(FeatureSearchIds.signals),
        typography = anyFrom(FeatureSearchIds.typography),
        network = anyFrom(FeatureSearchIds.network),
        battery = anyFrom(FeatureSearchIds.battery) || (charging && !visual.showChargingIcon),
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
    val matches = settings.search.matchFeatureSections(settings.visual)
    featureScreenLayoutNetwork(settings, resources, ui, actions, matches)
    featureScreenBatteryAndSettings(settings, resources, ui, actions, matches)
    if (settings.search.filtering && !matches.hasResults) featureScreenEmptySearch()
}

private fun LazyListScope.featureScreenLayoutNetwork(
    settings: FeaturesSectionSettings,
    resources: FeaturesSectionResources,
    ui: FeaturesSectionUi,
    actions: FeaturesSectionActions,
    matches: FeatureSectionsMatching,
) {
    val (search, featureCfg, _, visual, visualRepo) = settings
    if (matches.geometry) {
        featureGeometrySection(settings)
    }
    if (matches.signals) {
        featureSignalSection(settings, bothSidesChargingSearch = matches.bothSidesCharging)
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

private fun LazyListScope.featureScreenBatteryAndSettings(
    settings: FeaturesSectionSettings,
    resources: FeaturesSectionResources,
    ui: FeaturesSectionUi,
    actions: FeaturesSectionActions,
    matches: FeatureSectionsMatching,
) {
    val (search, featureCfg, featureRepo, visual, visualRepo) = settings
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
    if (matches.typography) {
        featureTypographySection(search, visual, visualRepo, featureCfg.enabled)
    }
    if (matches.display) {
        featureDisplaySection(search, featureCfg, featureRepo, visual, visualRepo)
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
