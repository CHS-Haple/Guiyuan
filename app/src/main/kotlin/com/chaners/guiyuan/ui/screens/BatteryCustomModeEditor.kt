package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.BatteryColorSchemeSource
import com.chaners.guiyuan.settings.BatteryCustomColorScheme
import com.chaners.guiyuan.settings.BatteryColorSlot
import com.chaners.guiyuan.settings.batterySchemeEntryColor

internal data class BatteryCustomModeActions(
    val readColor: () -> Int?,
    val onSourceChange: (BatteryColorSchemeSource) -> Unit,
    val onColorChange: (Int) -> Unit,
)

@Composable
internal fun BatteryCustomModeEditor(
    custom: BatteryCustomColorScheme,
    slot: BatteryColorSlot,
    contentPadding: PaddingValues,
    scrollState: ScrollState,
    actions: BatteryCustomModeActions,
) {
    val (readColor, onSourceChange, onColorChange) = actions
    val entry = custom.entries.entryFor(slot)
    val state = key(custom.id, slot) {
        rememberColorEditorState(batteryColorEditorSeed(entry, slot), readColor, entry.source)
    }
    ColorEditorLayout(contentPadding, scrollState) {
        BatteryColorSourceSelector(custom, slot, state, onSourceChange)
        ColorEditorFields(
            state = state,
            selected = { color ->
                if (color == null) entry.source == BatteryColorSchemeSource.FOLLOW_SYSTEM
                else entry.source == BatteryColorSchemeSource.CUSTOM && state.wheel.editing.value == color
            },
            onColorChange = onColorChange,
            onForeground = { onSourceChange(BatteryColorSchemeSource.FOLLOW_SYSTEM) },
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.BatteryColorSourceSelector(
    custom: BatteryCustomColorScheme,
    slot: BatteryColorSlot,
    state: ColorEditorState,
    onSourceChange: (BatteryColorSchemeSource) -> Unit,
) {
    val entry = custom.entries.entryFor(slot)
    val resolved = batterySchemeEntryColor(entry, slot)
    val seed = batteryColorEditorSeed(entry, slot)
    val sourceOptions = BATTERY_COLOR_STYLE_OPTIONS
    val sourceLabels = sourceOptions.map { batterySourceLabel(it) }
    val selectedSourceIndex = sourceOptions.indexOf(batteryColorStyleSource(entry.source))
    val currentValueText = when {
        resolved != null -> batteryColorHex(resolved)
        entry.source == BatteryColorSchemeSource.CUSTOM ->
            stringResource(R.string.battery_color_custom_unset)
        else -> stringResource(R.string.battery_color_follow_inversion)
    }
    val shown = if (entry.source == BatteryColorSchemeSource.CUSTOM ||
        state.wheel.editing.value != seed
    ) state.wheel.editing.value ?: resolved else resolved
    ColorStylePreference(
        items = sourceLabels,
        selectedIndex = selectedSourceIndex,
        summary = currentValueText,
        color = shown.takeUnless { entry.source == BatteryColorSchemeSource.FOLLOW_SYSTEM },
        onSelectedIndexChange = { index ->
            sourceOptions.getOrNull(index)?.takeIf { it != batteryColorStyleSource(entry.source) }?.let { source ->
                val nextColor = batteryColorEditorSeed(entry.copy(source = source), slot)
                if (nextColor == null) state.showForeground()
                else state.showColor(nextColor)
                onSourceChange(source)
            }
        },
    )
}
