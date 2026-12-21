package com.chaners.guiyuan.xposed

import android.os.Handler
import android.os.Looper
import com.chaners.guiyuan.settings.BatteryColorSlot
import com.chaners.guiyuan.settings.VisualCfg

internal data class VisualAdjustment(
    val setting: String,
    val from: Number,
    val to: Number,
    val updates: Int = 1,
)

// Only diagnostic emission waits for idle. Rendering has already consumed each snapshot.
internal class VisualChangeLog(
    private val emit: (VisualCfg, VisualAdjustment?) -> Unit,
) : Runnable {
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private var last: VisualCfg? = null
    private var pending: VisualAdjustment? = null

    @Synchronized
    fun record(next: VisualCfg, detailed: Boolean) {
        val before = last
        if (!detailed || before == null) {
            cancelPending()
            last = next
            return
        }
        if (before == next) return
        val change = before.adjustmentTo(next)
        val active = pending
        if (active != null) {
            handler.removeCallbacks(this)
            if (active.setting != change?.setting) run()
        }
        last = next
        if (change == null) {
            emit(next, null)
        } else {
            pending = pending?.let { it.copy(to = change.to, updates = it.updates + 1) } ?: change
            if (!handler.postDelayed(this, 350L)) run()
        }
    }

    @Synchronized
    override fun run() {
        val change = pending ?: return
        pending = null
        last?.let { emit(it, change) }
    }

    @Synchronized
    fun cancelPending() {
        if (pending != null) handler.removeCallbacks(this)
        pending = null
    }

    @Synchronized
    fun clear() {
        cancelPending()
        last = null
    }
}

// Compare applied snapshots, not preference keys. A profile switch or a multi-key
// restore must never be attributed to just the first changed slider.
private fun VisualCfg.adjustmentTo(next: VisualCfg): VisualAdjustment? {
    fun single(name: String, from: Number, to: Number, candidate: VisualCfg) =
        if (candidate == next) VisualAdjustment(name, from, to) else null

    return when {
        bothSidesActivityScale != next.bothSidesActivityScale ->
            single("bothSidesActivityScale", bothSidesActivityScale, next.bothSidesActivityScale, copy(bothSidesActivityScale = next.bothSidesActivityScale))
        bothSidesActivityOffsetY != next.bothSidesActivityOffsetY ->
            single("bothSidesActivityOffsetY", bothSidesActivityOffsetY, next.bothSidesActivityOffsetY, copy(bothSidesActivityOffsetY = next.bothSidesActivityOffsetY))
        bothSidesChargingOffsetY != next.bothSidesChargingOffsetY ->
            single("bothSidesChargingOffsetY", bothSidesChargingOffsetY, next.bothSidesChargingOffsetY, copy(bothSidesChargingOffsetY = next.bothSidesChargingOffsetY))
        mobileTypeBottomOffsetY != next.mobileTypeBottomOffsetY ->
            single("mobileTypeBottomOffsetY", mobileTypeBottomOffsetY, next.mobileTypeBottomOffsetY, copy(mobileTypeBottomOffsetY = next.mobileTypeBottomOffsetY))
        topTextScale != next.topTextScale ->
            single("topTextScale", topTextScale, next.topTextScale, copy(topTextScale = next.topTextScale))
        topTextWeight != next.topTextWeight ->
            single("topTextWeight", topTextWeight, next.topTextWeight, copy(topTextWeight = next.topTextWeight))
        topOffsetY != next.topOffsetY ->
            single("topOffsetY", topOffsetY, next.topOffsetY, copy(topOffsetY = next.topOffsetY))
        wifiOffsetY != next.wifiOffsetY ->
            single("wifiOffsetY", wifiOffsetY, next.wifiOffsetY, copy(wifiOffsetY = next.wifiOffsetY))
        mobileTypeOffsetY != next.mobileTypeOffsetY ->
            single("mobileTypeOffsetY", mobileTypeOffsetY, next.mobileTypeOffsetY, copy(mobileTypeOffsetY = next.mobileTypeOffsetY))
        curvedSignalDotOffsetY != next.curvedSignalDotOffsetY ->
            single("curvedSignalDotOffsetY", curvedSignalDotOffsetY, next.curvedSignalDotOffsetY, copy(curvedSignalDotOffsetY = next.curvedSignalDotOffsetY))
        horizontalSignalDotOffsetY != next.horizontalSignalDotOffsetY ->
            single("horizontalSignalDotOffsetY", horizontalSignalDotOffsetY, next.horizontalSignalDotOffsetY, copy(horizontalSignalDotOffsetY = next.horizontalSignalDotOffsetY))
        bothSidesSignalDotOffsetY != next.bothSidesSignalDotOffsetY ->
            single("bothSidesSignalDotOffsetY", bothSidesSignalDotOffsetY, next.bothSidesSignalDotOffsetY, copy(bothSidesSignalDotOffsetY = next.bothSidesSignalDotOffsetY))
        topChargingIconScale != next.topChargingIconScale ->
            single("topChargingIconScale", topChargingIconScale, next.topChargingIconScale, copy(topChargingIconScale = next.topChargingIconScale))
        combinedScale != next.combinedScale ->
            single("combinedScale", combinedScale, next.combinedScale, copy(combinedScale = next.combinedScale))
        outerWeightScale != next.outerWeightScale ->
            single("outerWeightScale", outerWeightScale, next.outerWeightScale, copy(outerWeightScale = next.outerWeightScale))
        wifiScale != next.wifiScale ->
            single("wifiScale", wifiScale, next.wifiScale, copy(wifiScale = next.wifiScale))
        wifiWeight != next.wifiWeight ->
            single("wifiWeight", wifiWeight, next.wifiWeight, copy(wifiWeight = next.wifiWeight))
        airplaneScale != next.airplaneScale ->
            single("airplaneScale", airplaneScale, next.airplaneScale, copy(airplaneScale = next.airplaneScale))
        airplaneWeight != next.airplaneWeight ->
            single("airplaneWeight", airplaneWeight, next.airplaneWeight, copy(airplaneWeight = next.airplaneWeight))
        noSimScale != next.noSimScale ->
            single("noSimScale", noSimScale, next.noSimScale, copy(noSimScale = next.noSimScale))
        mobileTypeScale != next.mobileTypeScale ->
            single("mobileTypeScale", mobileTypeScale, next.mobileTypeScale, copy(mobileTypeScale = next.mobileTypeScale))
        mobileTypeWeight != next.mobileTypeWeight ->
            single("mobileTypeWeight", mobileTypeWeight, next.mobileTypeWeight, copy(mobileTypeWeight = next.mobileTypeWeight))
        wifiStandardScale != next.wifiStandardScale ->
            single("wifiStandardScale", wifiStandardScale, next.wifiStandardScale, copy(wifiStandardScale = next.wifiStandardScale))
        wifiStandardWeight != next.wifiStandardWeight ->
            single("wifiStandardWeight", wifiStandardWeight, next.wifiStandardWeight, copy(wifiStandardWeight = next.wifiStandardWeight))
        else -> colorAdjustmentTo(next)
    }
}

private fun VisualCfg.colorAdjustmentTo(next: VisualCfg): VisualAdjustment? {
    fun single(name: String, from: Number, to: Number, candidate: VisualCfg) =
        if (candidate == next) VisualAdjustment(name, from, to) else null

    return when {
        vpnNetworkColor != null && next.vpnNetworkColor != null && vpnNetworkColor != next.vpnNetworkColor ->
            single("vpnNetworkColor", vpnNetworkColor, next.vpnNetworkColor, copy(vpnNetworkColor = next.vpnNetworkColor))
        batteryColorOverrides != next.batteryColorOverrides -> {
            val slot = BatteryColorSlot.entries.singleOrNull {
                batteryColorOverrides.colorFor(it) != next.batteryColorOverrides.colorFor(it)
            } ?: return null
            val from = batteryColorOverrides.colorFor(slot) ?: return null
            val to = next.batteryColorOverrides.colorFor(slot) ?: return null
            single("batteryColor.$slot", from, to, copy(batteryColorOverrides = batteryColorOverrides.withColor(slot, to)))
        }
        else -> null
    }
}
