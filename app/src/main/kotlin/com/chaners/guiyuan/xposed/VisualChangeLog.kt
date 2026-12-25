package com.chaners.guiyuan.xposed

import android.os.Handler
import android.os.Looper
import com.chaners.guiyuan.settings.BatteryColorSlot
import com.chaners.guiyuan.settings.VisualCfg
import kotlin.reflect.KProperty1

internal data class VisualAdjustment(
    val setting: String,
    val from: Any?,
    val to: Any?,
    val updates: Int = 1,
)

// Only diagnostic emission waits for idle. Rendering has already consumed each snapshot.
internal class VisualChangeLog(
    private val emit: (List<VisualAdjustment>) -> Unit,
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
        val changes = before.changesTo(next)
        if (changes.isEmpty()) {
            last = next
            return
        }
        val change = changes.singleOrNull()?.takeIf { it.from is Number && it.to is Number }
        val active = pending
        if (active != null) {
            handler.removeCallbacks(this)
            if (active.setting != change?.setting) run()
        }
        last = next
        if (change == null) {
            emit(changes)
        } else {
            pending = pending?.let { it.copy(to = change.to, updates = it.updates + 1) } ?: change
            if (!handler.postDelayed(this, 350L)) run()
        }
    }

    @Synchronized
    override fun run() {
        val change = pending ?: return
        pending = null
        emit(listOf(change))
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

// Compare applied snapshots using their typed getters. Only single numeric adjustments
// are coalesced; switches and multi-setting restores keep the full change record.
private val visualFields: List<KProperty1<VisualCfg, *>> = listOf(
    VisualCfg::layout, VisualCfg::dualSignal, VisualCfg::dualRowDotArrangement,
    VisualCfg::bothSidesShowActivity, VisualCfg::bothSidesHideIdleActivity,
    VisualCfg::bothSidesBottomCharging, VisualCfg::bothSidesActivityScale,
    VisualCfg::bothSidesActivityOffsetY, VisualCfg::bothSidesChargingOffsetY,
    VisualCfg::singleRowDotArrangement, VisualCfg::fixedLowerOpening,
    VisualCfg::mobileTypeBottomOffsetY, VisualCfg::mobileFollowsBatteryColor,
    VisualCfg::centerFollowsBatteryColor, VisualCfg::showTopReadout,
    VisualCfg::topTextFollowsBatteryColor, VisualCfg::showChargingIcon,
    VisualCfg::topChargingIconOnLeft, VisualCfg::topChargingIconFollowsBatteryColor,
    VisualCfg::fillFollowsRetract, VisualCfg::ccTintTransition,
    VisualCfg::topTextScale, VisualCfg::topTextWeight, VisualCfg::topOffsetY,
    VisualCfg::wifiOffsetY, VisualCfg::mobileTypeOffsetY, VisualCfg::curvedSignalDotOffsetY,
    VisualCfg::horizontalSignalDotOffsetY, VisualCfg::bothSidesSignalDotOffsetY,
    VisualCfg::topChargingIconScale, VisualCfg::combinedScale, VisualCfg::outerWeightScale,
    VisualCfg::wifiScale, VisualCfg::wifiWeight, VisualCfg::airplaneScale,
    VisualCfg::airplaneWeight, VisualCfg::noSimScale, VisualCfg::mobileTypeScale,
    VisualCfg::mobileTypeWeight, VisualCfg::wifiStandardMode, VisualCfg::wifiStandardScale,
    VisualCfg::wifiStandardWeight, VisualCfg::vpnNetworkColor, VisualCfg::batteryColorPreset,
)

// vpnNetworkLastColor is remembered picker state, not an applied appearance.
internal fun VisualCfg.changesTo(next: VisualCfg): List<VisualAdjustment> = buildList {
    fun addChange(key: String, before: Any?, after: Any?) {
        if (before != after) add(VisualAdjustment(key, before, after))
    }
    for (field in visualFields) {
        addChange(field.name, field.get(this@changesTo), field.get(next))
    }
    addChange("fontFamily", typography.family, next.typography.family)
    addChange("fontWeightMode", typography.mode, next.typography.mode)
    for (slot in BatteryColorSlot.entries) {
        addChange("batteryMode.$slot", batteryColorModes.modeFor(slot), next.batteryColorModes.modeFor(slot))
        addChange("batteryColor.$slot", batteryColorOverrides.colorFor(slot), next.batteryColorOverrides.colorFor(slot))
    }
}
