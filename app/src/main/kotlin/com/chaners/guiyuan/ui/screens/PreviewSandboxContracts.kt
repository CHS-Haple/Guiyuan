package com.chaners.guiyuan.ui.screens

/** Preview values never write real radio or battery state. */
internal data class PreviewSandboxDisplay(
    val state: PreviewSandboxUiState,
    val parasiteActive: Boolean,
    val dark: Boolean,
)

internal data class SandboxUiActions(
    val onParasiteChange: (Boolean, PreviewSandboxUiState) -> Unit,
    val onToggleTheme: () -> Unit,
    val onBack: () -> Unit,
)

internal data class SandboxNetworkActions(
    val onAirplaneModeChange: (Boolean) -> Unit,
    val onNetworkModeChange: (PreviewNetworkMode) -> Unit,
    val onWifiStateChange: (PreviewWifiState) -> Unit,
    val onWifiSignalLevelChange: (Int) -> Unit,
    val onWifiStandardChange: (PreviewWifiStandard) -> Unit,
    val onNetworkActivityChange: (PreviewNetworkActivity) -> Unit,
    val onVpnVisibleChange: (Boolean) -> Unit,
)

internal data class SandboxSim1Actions(
    val onMobileNetworkChange: (PreviewMobileNetwork) -> Unit,
    val onMobileSignalLevelChange: (Int) -> Unit,
)

internal data class SandboxSim2Actions(
    val onSim2SignalLevelChange: (Int) -> Unit,
    val onSim2NetworkChange: (PreviewMobileNetwork) -> Unit,
)

internal data class SandboxSimSelectionActions(
    val onDataSimChange: (PreviewDataSim) -> Unit,
    val onSimCardsChange: (PreviewSimCards) -> Unit,
)

internal data class SandboxSimActions(
    val first: SandboxSim1Actions,
    val second: SandboxSim2Actions,
    val selection: SandboxSimSelectionActions,
)

internal data class SandboxBatteryActions(
    val onBatteryPercentChange: (Int) -> Unit,
    val onBatteryModeChange: (PreviewBatteryMode) -> Unit,
    val onChargingStateChange: (PreviewChargingState) -> Unit,
)

internal data class PreviewSandboxActions(
    val ui: SandboxUiActions,
    val network: SandboxNetworkActions,
    val sims: SandboxSimActions,
    val battery: SandboxBatteryActions,
)
