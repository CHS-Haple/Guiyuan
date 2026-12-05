package com.chaners.guiyuan.xposed.battery

import com.chaners.guiyuan.settings.BatteryColorMode
import com.chaners.guiyuan.settings.BatteryColorPreset
import com.chaners.guiyuan.settings.BatteryColorSlot
import com.chaners.guiyuan.settings.HyperOsBatteryPalette
import com.chaners.guiyuan.settings.IosStyleBatteryPalette
import com.chaners.guiyuan.settings.RecommendedBatteryPalette
import com.chaners.guiyuan.settings.VisualCfg

internal sealed interface BatteryColorSource {
    data object SystemDefault : BatteryColorSource
    data object FollowStatusIcon : BatteryColorSource
    data class Custom(val color: Int) : BatteryColorSource
}

internal data class BatteryColorPrefs(
    val normal: BatteryColorSource = BatteryColorSource.SystemDefault,
    val charging: BatteryColorSource = BatteryColorSource.SystemDefault,
    val powerSave: BatteryColorSource = BatteryColorSource.SystemDefault,
    val superPowerSave: BatteryColorSource =
        BatteryColorSource.SystemDefault,
    val performance: BatteryColorSource = BatteryColorSource.SystemDefault,
    val low: BatteryColorSource = BatteryColorSource.SystemDefault,
) {
    fun sourceFor(
        state: BatterySemanticState,
    ): BatteryColorSource =
        when (state) {
            BatterySemanticState.NORMAL -> normal
            BatterySemanticState.CHARGING -> charging
            BatterySemanticState.POWER_SAVE -> powerSave
            BatterySemanticState.SUPER_POWER_SAVE -> superPowerSave
            BatterySemanticState.PERFORMANCE -> performance
            BatterySemanticState.LOW -> low
        }
}

internal object BatteryColorPolicy {
    fun preferencesFor(settings: VisualCfg): BatteryColorPrefs =
        BatteryColorPrefs(
            normal = sourceFor(BatteryColorSlot.NORMAL, settings),
            charging = sourceFor(BatteryColorSlot.CHARGING, settings),
            powerSave = sourceFor(BatteryColorSlot.POWER_SAVE, settings),
            superPowerSave = sourceFor(BatteryColorSlot.SUPER_POWER_SAVE, settings),
            performance = sourceFor(BatteryColorSlot.PERFORMANCE, settings),
            low = sourceFor(BatteryColorSlot.LOW, settings),
        )

    /** The active CC slot is a Boolean query: don't materialize a color-source object. */
    fun isTinted(state: BatterySemanticState, settings: VisualCfg): Boolean {
        val slot = state.colorSlot
        return when (settings.batteryColorModes.modeFor(slot)) {
            BatteryColorMode.FOLLOW_SYSTEM -> false
            BatteryColorMode.PRESET -> presetColor(slot, settings.batteryColorPreset) != null
            BatteryColorMode.CUSTOM ->
                settings.batteryColorOverrides.colorFor(slot) != null ||
                    presetColor(slot, settings.batteryColorPreset) != null
        }
    }

    private fun sourceFor(slot: BatteryColorSlot, settings: VisualCfg): BatteryColorSource =
        when (settings.batteryColorModes.modeFor(slot)) {
            BatteryColorMode.PRESET -> presetSource(slot, settings.batteryColorPreset)
            BatteryColorMode.FOLLOW_SYSTEM -> BatteryColorSource.FollowStatusIcon
            BatteryColorMode.CUSTOM ->
                settings.batteryColorOverrides.colorFor(slot)
                    ?.let(BatteryColorSource::Custom)
                    ?: presetSource(slot, settings.batteryColorPreset)
        }

    private fun presetSource(slot: BatteryColorSlot, preset: BatteryColorPreset): BatteryColorSource =
        presetColor(slot, preset)?.let(BatteryColorSource::Custom)
            ?: BatteryColorSource.FollowStatusIcon

    private fun presetColor(slot: BatteryColorSlot, preset: BatteryColorPreset): Int? =
        when (preset) {
            BatteryColorPreset.RECOMMENDED -> RecommendedBatteryPalette.colorFor(slot)
            BatteryColorPreset.HYPEROS -> HyperOsBatteryPalette.colorFor(slot)
            BatteryColorPreset.IOS_STYLE -> IosStyleBatteryPalette.colorFor(slot)
        }

    fun resolve(
        state: BatterySemanticState,
        systemSemanticColor: Int?,
        statusIconTint: Int,
        preferences: BatteryColorPrefs =
            BatteryColorPrefs(),
    ): Int {
        val systemDefault =
            if (state == BatterySemanticState.NORMAL) {
                statusIconTint
            } else {
                systemSemanticColor
                    ?.takeIf(::isVisibleColor)
                    ?: statusIconTint
            }
        return when (val source = preferences.sourceFor(state)) {
            BatteryColorSource.SystemDefault -> systemDefault
            BatteryColorSource.FollowStatusIcon -> statusIconTint
            is BatteryColorSource.Custom ->
                source.color
                    .takeIf(::isVisibleColor)
                    ?: systemDefault
        }
    }

    private fun isVisibleColor(color: Int): Boolean =
        color ushr 24 != 0
}
