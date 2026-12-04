package com.chaners.guiyuan.ui.screens

import android.content.Context
import android.content.res.Resources
import com.chaners.guiyuan.xposed.NativeMobileFont
import com.chaners.guiyuan.xposed.network.CenterIndicator
import com.chaners.guiyuan.xposed.battery.BatterySemanticState
import com.chaners.guiyuan.settings.LOW_BATTERY_THRESHOLD_DEFAULT
import com.chaners.guiyuan.sandbox.rethrowSandboxFatal
import com.chaners.guiyuan.xposed.PresentationStore
import com.chaners.guiyuan.xposed.DualMobileLevels
import com.chaners.guiyuan.xposed.RenderModel
import com.chaners.guiyuan.xposed.network.InternetState
import com.chaners.guiyuan.settings.FontSelection
import com.chaners.guiyuan.xposed.network.WifiStandardState
import com.chaners.guiyuan.xposed.network.WifiStandardNativeStyle
import com.chaners.guiyuan.xposed.network.WifiStandardTextStyle

internal enum class PreviewNetworkMode {
    MOBILE,
    WIFI,
    NONE, // Keep the two saved ordinals stable.
}

internal val previewNetworkTabs =
    listOf(PreviewNetworkMode.NONE, PreviewNetworkMode.MOBILE, PreviewNetworkMode.WIFI)

internal enum class PreviewMobileNetwork(
    val systemLabel: String,
) {
    NONE(""),
    FOUR_G("4G"),
    FIVE_G("5G"),
    FIVE_GA("5G-A"),

    // Keep the original four ordinals stable for rememberSaveable restoration.
    TWO_G("2G"),
    EDGE("E"),
    THREE_G("3G"),
    H_PLUS("H+"),
    LTE("LTE"),
}

internal enum class PreviewDataSim {
    SIM1,
    SIM2,
}

internal enum class PreviewSimCards {
    BOTH,
    SIM1_ONLY,
    SIM2_ONLY,
    NONE,
}

internal enum class PreviewWifiState(val savedOrdinal: Int, val allowsStandard: Boolean) {
    CONNECTED(0, true),
    HOTSPOT(2, false),
    DUAL_WIFI(3, true),
    DUAL_WIFI_METERED(4, false),
}

// Sandbox-only negotiated standard; the pinned OEM filter suppresses 4 and 5.
internal enum class PreviewWifiStandard(val number: Int) {
    FOUR(4), FIVE(5), SIX(6), SEVEN(7),
}

// Sandbox-only selection; real status-bar activity still comes from native collectors.
internal enum class PreviewNetworkActivity {
    UPLOAD,
    DOWNLOAD,
    BOTH,
    IDLE,
}

internal enum class PreviewBatteryMode {
    BALANCED,
    POWER_SAVE,
    PERFORMANCE,
    SUPER_POWER_SAVE,
}

internal enum class PreviewChargingState {
    NOT_CHARGING,
    CHARGING,
    SUPER_FAST_CHARGING,
}

internal enum class PreviewCenterSource {
    WIFI,
    AIRPLANE,
    NO_SIM,
    EMPTY,
    MOBILE,
}

internal data class PreviewSandboxUiState(
    val airplaneMode: Boolean = false,
    val networkMode: PreviewNetworkMode = PreviewNetworkMode.WIFI,
    val mobileNetwork: PreviewMobileNetwork = PreviewMobileNetwork.FIVE_G,
    val mobileSignalLevel: Int = 4,
    val sim2SignalLevel: Int = 4,
    val sim2MobileNetwork: PreviewMobileNetwork = PreviewMobileNetwork.FOUR_G,
    val dataSim: PreviewDataSim = PreviewDataSim.SIM1,
    val simCards: PreviewSimCards = PreviewSimCards.BOTH,
    val wifiState: PreviewWifiState = PreviewWifiState.CONNECTED,
    val wifiSignalLevel: Int = 3,
    val networkActivity: PreviewNetworkActivity = PreviewNetworkActivity.BOTH,
    val batteryPercent: Int = 87,
    val batteryMode: PreviewBatteryMode = PreviewBatteryMode.BALANCED,
    val chargingState: PreviewChargingState = PreviewChargingState.NOT_CHARGING,
    val wifiStandard: PreviewWifiStandard = PreviewWifiStandard.SIX,
    val vpnVisible: Boolean = false,
) {
    val sim1Active: Boolean
        get() = simCards == PreviewSimCards.BOTH || simCards == PreviewSimCards.SIM1_ONLY

    val sim2Active: Boolean
        get() = simCards == PreviewSimCards.BOTH || simCards == PreviewSimCards.SIM2_ONLY

    val hasSim: Boolean
        get() = simCards != PreviewSimCards.NONE

    val mobileControlsEnabled: Boolean
        get() = hasSim && !airplaneMode

    val effectiveDataSim: PreviewDataSim?
        get() = when (simCards) {
            PreviewSimCards.BOTH -> dataSim
            PreviewSimCards.SIM1_ONLY -> PreviewDataSim.SIM1
            PreviewSimCards.SIM2_ONLY -> PreviewDataSim.SIM2
            PreviewSimCards.NONE -> null
        }

    val dataMobileNetwork: PreviewMobileNetwork
        get() = when (effectiveDataSim) {
            PreviewDataSim.SIM1 -> mobileNetwork
            PreviewDataSim.SIM2 -> sim2MobileNetwork
            null -> PreviewMobileNetwork.NONE
        }

    val dataSignalLevel: Int
        get() = when (effectiveDataSim) {
            PreviewDataSim.SIM1 -> mobileSignalLevel
            PreviewDataSim.SIM2 -> sim2SignalLevel
            null -> 0
        }

    val dualLevels: DualMobileLevels?
        get() =
            if (mobileControlsEnabled && simCards == PreviewSimCards.BOTH) {
                DualMobileLevels(
                    sim1 = mobileSignalLevel.coerceIn(0, 4),
                    sim2 = sim2SignalLevel.coerceIn(0, 4),
                )
            } else null

    fun dualPresentationLevels(dualSignalEnabled: Boolean): DualMobileLevels? =
        if (dualSignalEnabled) dualLevels else null

    val mobileOptionsVisible: Boolean
        get() = networkMode == PreviewNetworkMode.MOBILE && mobileControlsEnabled
}

internal class PreviewSysUiResources(
    context: Context,
) {
    private val systemContext = runCatching {
        context.createPackageContext(SYSTEM_UI_PACKAGE, 0)
    }.onFailure(::rethrowSandboxFatal).getOrNull()
    private val resources: Resources? = systemContext?.resources
    private val standardStyles = mutableMapOf<Int, WifiStandardTextStyle?>()
    private var configuration = resources?.configuration?.hashCode()
    private var fontSelection: FontSelection? = null
    private var standardNativeWeight: Int? = null

    fun wifiStandardStyle(resourceId: Int?, selection: FontSelection, nativeWeight: Int?): WifiStandardTextStyle? {
        val native = systemContext ?: return null
        val id = resourceId ?: return null
        val current = resources?.configuration?.hashCode()
        if (configuration != current || fontSelection != selection || standardNativeWeight != nativeWeight) {
            standardStyles.clear()
            configuration = current
            fontSelection = selection
            standardNativeWeight = nativeWeight
        }
        return standardStyles.getOrPut(id) { WifiStandardNativeStyle.preview(native, id, selection, nativeWeight) }
    }

    fun drawableId(names: List<String>): Int? =
        resources
            ?.let { systemResources ->
                names
                    .asSequence()
                    .map { name ->
                        systemResources.getIdentifier(
                            name,
                            "drawable",
                            SYSTEM_UI_PACKAGE,
                        )
                    }
                    .firstOrNull { id -> id != 0 }
            }

    fun color(vararg names: String): Int? =
        resources
            ?.let { systemResources ->
                names
                    .asSequence()
                    .mapNotNull { name ->
                        val id =
                            systemResources.getIdentifier(
                                name,
                                "color",
                                SYSTEM_UI_PACKAGE,
                            )
                        id.takeIf { it != 0 }
                    }
                    .mapNotNull { id ->
                        runCatching {
                            systemResources.getColor(id, null)
                        }.onFailure(::rethrowSandboxFatal).getOrNull()
                    }
                    .firstOrNull()
            }

}

internal fun PreviewSandboxUiState.previewCenterSource(): PreviewCenterSource =
    when {
        networkMode == PreviewNetworkMode.WIFI -> PreviewCenterSource.WIFI
        airplaneMode -> PreviewCenterSource.AIRPLANE
        !hasSim -> PreviewCenterSource.NO_SIM
        networkMode == PreviewNetworkMode.NONE ||
            dataMobileNetwork == PreviewMobileNetwork.NONE -> PreviewCenterSource.EMPTY
        else -> PreviewCenterSource.MOBILE
    }

internal fun PreviewSandboxUiState.previewWifiStandard(): WifiStandardState {
    val number = wifiStandard.number.takeIf {
        networkMode == PreviewNetworkMode.WIFI && wifiState.allowsStandard
    } ?: 0
    return WifiStandardState(system = number.takeIf { it >= 6 } ?: 0, raw = number)
}

// Sandbox-only center glyph selection; native SystemUI observations are not changed.
private fun PreviewSandboxUiState.previewCenterIndicator(
    resources: PreviewSysUiResources,
    mobileFont: NativeMobileFont?,
    fontSelection: FontSelection,
    wifiStandardNativeWeight: Int?,
): CenterIndicator {
    val wifiLevel = wifiSignalLevel.coerceIn(0, 3)
    return when (previewCenterSource()) {
        PreviewCenterSource.WIFI -> {
            val resourceId = resources.drawableId(previewWifiResourceNames(wifiState, wifiLevel))
            CenterIndicator.Wifi(
                segments = wifiLevel,
                internet = InternetState.VALIDATED,
                nativeResourceId = resourceId,
                standard = previewWifiStandard().copy(style = resources.wifiStandardStyle(
                    resourceId, fontSelection, wifiStandardNativeWeight,
                )),
            )
        }

        PreviewCenterSource.AIRPLANE -> CenterIndicator.Airplane

        PreviewCenterSource.NO_SIM ->
            resources
                .drawableId(listOf("stat_sys_no_sim"))
                ?.let { resourceId ->
                    CenterIndicator.NoSim(
                        PresentationStore.NativeIconResource(
                            packageName = SYSTEM_UI_PACKAGE,
                            resourceId = resourceId,
                        ),
                    )
                }
                ?: CenterIndicator.Empty

        PreviewCenterSource.EMPTY -> CenterIndicator.Empty

        PreviewCenterSource.MOBILE ->
            CenterIndicator.MobileType(
                label = dataMobileNetwork.systemLabel,
                enhanced = false,
                internet = InternetState.VALIDATED,
                typeface = mobileFont?.face,
                weight = mobileFont?.weight,
            )
    }
}

// Keep charging and native battery modes ahead of the user-defined low threshold.
internal fun PreviewSandboxUiState.previewBatterySemanticState(
    lowBatteryThreshold: Int = LOW_BATTERY_THRESHOLD_DEFAULT,
): BatterySemanticState {
    val charging = chargingState != PreviewChargingState.NOT_CHARGING
    val baseState =
        if (charging) {
            BatterySemanticState.CHARGING
        } else {
            when (batteryMode) {
                PreviewBatteryMode.BALANCED -> BatterySemanticState.NORMAL
                PreviewBatteryMode.POWER_SAVE -> BatterySemanticState.POWER_SAVE
                PreviewBatteryMode.PERFORMANCE -> BatterySemanticState.PERFORMANCE
                PreviewBatteryMode.SUPER_POWER_SAVE ->
                    BatterySemanticState.SUPER_POWER_SAVE
            }
        }
    return BatterySemanticState.atThreshold(
        baseState,
        batteryPercent,
        lowBatteryThreshold,
    )
}

/** One per-render snapshot of preview settings and native metadata, independent of the UI owner. */
internal data class PreviewRenderOptions(
    val dualSignalEnabled: Boolean,
    val mobileFont: NativeMobileFont? = null,
    val lowBatteryThreshold: Int = LOW_BATTERY_THRESHOLD_DEFAULT,
    val nativeLowColor: Int? = null,
    val fontSelection: FontSelection = FontSelection(),
    val wifiStandardNativeWeight: Int? = null,
)

internal fun PreviewSandboxUiState.toRenderModel(
    resources: PreviewSysUiResources,
    options: PreviewRenderOptions,
): RenderModel {
    val (dualSignalEnabled, mobileFont, lowBatteryThreshold, nativeLowColor, fontSelection, wifiStandardNativeWeight) = options
    val mobileLevel =
        if (mobileControlsEnabled) {
            dataSignalLevel.coerceIn(0, 4)
        } else {
            null
        }
    val charging = chargingState != PreviewChargingState.NOT_CHARGING
    val center = previewCenterIndicator(resources, mobileFont, fontSelection, wifiStandardNativeWeight)
    val semanticState = previewBatterySemanticState(lowBatteryThreshold)

    return RenderModel(
        batteryPercent = batteryPercent.coerceIn(0, 100),
        charging = charging,
        centerIndicator = center,
        chargingIconResId =
            resources.drawableId(previewChargingResourceNames(chargingState)),
        networkActivityResId =
            resources.drawableId(
                previewNetworkActivityResourceNames(
                    centerSource = previewCenterSource(),
                    state = networkActivity,
                ),
            ),
        mobileLevel = mobileLevel,
        dualMobileLevels = dualPresentationLevels(dualSignalEnabled),
        mobileUnavailableMark = airplaneMode || !hasSim,
        effectiveDataSubscriptionId = -1,
        vpnVisible = vpnVisible,
        batterySemanticState = semanticState,
        batterySystemSemanticColor =
            previewBatterySemanticColor(
                resources = resources,
                batteryMode = batteryMode,
                chargingState = chargingState,
                semanticState = semanticState,
            ) ?: nativeLowColor.takeIf { semanticState == BatterySemanticState.LOW },
    )
}

internal fun previewWifiResourceNames(
    state: PreviewWifiState,
    level: Int,
): List<String> =
    when (state) {
        // Ordinary connected Wi-Fi uses this family regardless of Internet reachability.
        PreviewWifiState.CONNECTED ->
            listOf("stat_sys_wifi_signal_$level")

        PreviewWifiState.HOTSPOT ->
            listOf("stat_sys_hotspot_signal_$level")

        PreviewWifiState.DUAL_WIFI, PreviewWifiState.DUAL_WIFI_METERED ->
            listOf("stat_sys_slave_wifi_signal_$level")
    }

// All IDs are resolved against the installed SystemUI. Never substitute an
// app-owned approximation when a requested native variant is unavailable.
internal fun previewNetworkActivityResourceNames(
    centerSource: PreviewCenterSource,
    state: PreviewNetworkActivity,
): List<String> =
    when (centerSource) {
        PreviewCenterSource.WIFI -> when (state) {
            PreviewNetworkActivity.UPLOAD -> listOf("stat_sys_wifi_out")
            PreviewNetworkActivity.DOWNLOAD -> listOf("stat_sys_wifi_in")
            PreviewNetworkActivity.BOTH -> listOf("stat_sys_wifi_inout")
            PreviewNetworkActivity.IDLE -> emptyList()
        }
        PreviewCenterSource.MOBILE -> when (state) {
            PreviewNetworkActivity.UPLOAD ->
                listOf("stat_sys_signal_out_left", "stat_sys_signal_out")
            PreviewNetworkActivity.DOWNLOAD ->
                listOf("stat_sys_signal_in_left", "stat_sys_signal_in")
            PreviewNetworkActivity.BOTH ->
                listOf("stat_sys_signal_inout_left", "stat_sys_signal_inout")
            // HyperOS uses a native idle cellular asset; Wi-Fi idle is resource 0.
            PreviewNetworkActivity.IDLE -> listOf("stat_sys_signal_data_left")
        }
        else -> emptyList()
    }

internal fun previewChargingResourceNames(
    state: PreviewChargingState,
): List<String> =
    when (state) {
        PreviewChargingState.NOT_CHARGING -> emptyList()
        PreviewChargingState.CHARGING ->
            listOf(
                "hollow_battery_meter_charging",
                "tiny_battery_charging",
            )
        PreviewChargingState.SUPER_FAST_CHARGING ->
            listOf(
                "hollow_battery_meter_quick_charging",
                "tiny_battery_quick_charging",
            )
    }

private fun previewBatterySemanticColor(
    resources: PreviewSysUiResources,
    batteryMode: PreviewBatteryMode,
    chargingState: PreviewChargingState,
    semanticState: BatterySemanticState,
): Int? =
    when {
        chargingState == PreviewChargingState.SUPER_FAST_CHARGING ->
            resources.color(
                "status_bar_battery_super_fast_charging",
                "status_bar_battery_quick_charging",
                "status_bar_battery_charging",
            )

        chargingState == PreviewChargingState.CHARGING ->
            resources.color("status_bar_battery_charging")

        batteryMode == PreviewBatteryMode.SUPER_POWER_SAVE ->
            resources.color(
                "status_bar_battery_super_power_save",
                "status_bar_battery_super_save",
                "status_bar_battery_power_save",
            )

        semanticState == BatterySemanticState.POWER_SAVE ->
            resources.color("status_bar_battery_power_save")

        semanticState == BatterySemanticState.PERFORMANCE ->
            resources.color("status_bar_battery_performance")

        else -> null
    }

private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
