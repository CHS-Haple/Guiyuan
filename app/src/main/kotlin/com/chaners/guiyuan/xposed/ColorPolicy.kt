package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.xposed.battery.BatteryColorPolicy
import com.chaners.guiyuan.xposed.battery.BatteryColorPrefs
import com.chaners.guiyuan.xposed.battery.BatterySemanticState
import com.chaners.guiyuan.xposed.network.CenterIndicator

internal data class RenderColors(
    val centerTint: Int,
    val mobileTint: Int,
    val batteryTint: Int,
    val batteryTextTint: Int,
    val chargingIconTint: Int,
    val vpnNetworkTint: Int? = null,
) {
    fun centerTintFor(indicator: CenterIndicator): Int =
        if (indicator is CenterIndicator.Wifi || indicator is CenterIndicator.MobileType) {
            vpnNetworkTint ?: centerTint
        } else centerTint
}

internal object ColorPolicy {
    fun resolve(
        model: RenderModel,
        tintState: TintState,
        visualSettings: VisualCfg = VisualCfg(),
        batteryColorPreferences: BatteryColorPrefs? = null,
    ): RenderColors {
        // The scene's native battery DarkReceiver has already applied this tint.
        // Peer status-icon samples can lag behind native dark/light updates.
        val nativeParticipantTint = tintState.appliedTint
        val batteryTint =
            BatteryColorPolicy.resolve(
                state = model.batterySemanticState,
                systemSemanticColor = model.batterySystemSemanticColor,
                statusIconTint = nativeParticipantTint,
                preferences =
                    batteryColorPreferences
                        ?: BatteryColorPolicy.preferencesFor(visualSettings),
            )

        return RenderColors(
            vpnNetworkTint = visualSettings.vpnNetworkColor.takeIf { model.vpnVisible },
            centerTint =
                if (visualSettings.centerFollowsBatteryColor) batteryTint
                else nativeParticipantTint,
            mobileTint =
                if (visualSettings.mobileFollowsBatteryColor) batteryTint
                else nativeParticipantTint,
            batteryTint = batteryTint,
            batteryTextTint =
                if (visualSettings.topTextFollowsBatteryColor) batteryTint
                else nativeParticipantTint,
            chargingIconTint =
                if (visualSettings.topChargingIconFollowsBatteryColor) batteryTint
                else nativeParticipantTint,
        )
    }
}
