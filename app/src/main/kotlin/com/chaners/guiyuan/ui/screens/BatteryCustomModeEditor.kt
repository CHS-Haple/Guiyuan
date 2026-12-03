package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.BatteryColorSchemeSource
import com.chaners.guiyuan.settings.BatteryCustomColorScheme
import com.chaners.guiyuan.settings.BatteryColorSlot
import com.chaners.guiyuan.settings.batterySchemeEntryColor
import top.yukonga.miuix.kmp.glass.GlassCard

@Composable
internal fun BatteryCustomModeEditor(
    custom: BatteryCustomColorScheme,
    slot: BatteryColorSlot,
    contentPadding: PaddingValues,
    scrollState: ScrollState,
    onSourceChange: (BatteryColorSchemeSource) -> Unit,
    onColorChange: (Int) -> Unit,
) {
    val entry = custom.entries.entryFor(slot)
    val state = key(custom.id, slot) {
        rememberColorEditorState(batteryColorEditorSeed(entry, slot), entry.source)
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
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        UiDropdownPreference(
            items = sourceLabels,
            selectedIndex = selectedSourceIndex,
            title = stringResource(R.string.battery_color_source),
            summary = currentValueText,
            startAction = {
                val shown = if (entry.source == BatteryColorSchemeSource.CUSTOM ||
                    state.wheel.editing.value != seed
                ) state.wheel.editing.value ?: resolved else resolved
                if (entry.source == BatteryColorSchemeSource.FOLLOW_SYSTEM || shown == null) {
                    BatteryColorMosaic(size = 24.dp)
                } else BatteryColorDot(color = shown, size = 24.dp)
            },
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
}
