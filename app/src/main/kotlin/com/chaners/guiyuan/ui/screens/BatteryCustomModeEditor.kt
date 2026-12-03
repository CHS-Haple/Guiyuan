package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.basic.rememberScrollBarAdapter
import top.yukonga.miuix.kmp.basic.VerticalScrollBar
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.BatteryColorSchemeSource
import com.chaners.guiyuan.settings.BatteryCustomColorScheme
import com.chaners.guiyuan.settings.BatteryColorSlot
import com.chaners.guiyuan.settings.batterySchemeEntryColor
import com.chaners.guiyuan.settings.opaqueArgb
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.color.api.toHsv
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

internal data class ColorWheelState(
    val editing: MutableState<Int?>,
    val hue: MutableFloatState,
    val saturation: MutableFloatState,
)

internal class ColorChannelState(initial: ColorChannelText) {
    val hex = TextFieldState(initial.hex)
    val red = TextFieldState(initial.red)
    val green = TextFieldState(initial.green)
    val blue = TextFieldState(initial.blue)

    fun snapshot() = ColorChannelText(
        hex.text.toString(), red.text.toString(), green.text.toString(), blue.text.toString(),
    )

    fun showColor(color: Int?) {
        val text = colorChannelText(color)
        hex.replaceIfChanged(text.hex)
        red.replaceIfChanged(text.red)
        green.replaceIfChanged(text.green)
        blue.replaceIfChanged(text.blue)
    }
}

private fun TextFieldState.replaceIfChanged(value: String) {
    if (text.toString() != value) setTextAndPlaceCursorAtEnd(value)
}

internal data class ColorEditorState(
    val wheel: ColorWheelState,
    val channels: ColorChannelState,
) {
    fun showColor(color: Int, hue: Float? = null) {
        val opaque = color.opaqueArgb()
        wheel.editing.value = opaque
        val chosenHsv = Color(opaque).toHsv()
        if (chosenHsv.v > 0.01f) wheel.saturation.floatValue = chosenHsv.s
        if (hue != null) {
            wheel.hue.floatValue = hue
        } else if (chosenHsv.v > 0.01f && chosenHsv.s > 0.01f) {
            wheel.hue.floatValue = chosenHsv.h
        }
        channels.showColor(opaque)
    }

    fun showForeground() {
        wheel.editing.value = null
        channels.showColor(null)
    }

    fun applyColor(color: Int, hue: Float? = null, onColorChange: (Int) -> Unit) {
        showColor(color, hue)
        // The repository stays the sole writer; choosing a color selects CUSTOM.
        onColorChange(color.opaqueArgb())
    }
}

@OptIn(ExperimentalScrollBarApi::class)
@Composable
internal fun BatteryCustomModeEditor(
    custom: BatteryCustomColorScheme,
    slot: BatteryColorSlot,
    contentPadding: PaddingValues,
    scrollState: ScrollState,
    onSourceChange: (BatteryColorSchemeSource) -> Unit,
    onColorChange: (Int) -> Unit,
) {
    val state = rememberColorEditorState(custom, slot)
    ObserveColorChannelEdits(state, onColorChange)
    val canScroll = scrollState.canScrollBackward || scrollState.canScrollForward
    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize()
                .then(if (canScroll) Modifier.scrollEndHaptic() else Modifier)
                .verticalScroll(scrollState)
                .padding(contentPadding)
                .padding(horizontal = BottomSheetDefaults.insideMargin.width)
                .padding(bottom = 24.dp),
        ) {
            BatteryColorSourceSelector(custom, slot, state, onSourceChange)
            BatteryColorCommonGrid(custom, slot, state, onSourceChange, onColorChange)
            BatteryColorHsvPanel(state, onColorChange)
            BatteryColorPreciseFields(state.channels)
        }
        VerticalScrollBar(
            adapter = rememberScrollBarAdapter(scrollState),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            trackPadding = contentPadding,
        )
    }
}

@Composable
private fun rememberColorEditorState(
    custom: BatteryCustomColorScheme,
    slot: BatteryColorSlot,
): ColorEditorState {
    val entry = custom.entries.entryFor(slot)
    val seed = batteryColorEditorSeed(entry, slot)
    // Text and wheel drafts belong to the editor slot, not to each persisted color.
    val state = remember(custom.id, slot) {
        val hsv = seed?.let { Color(it).toHsv() }
        ColorEditorState(
            wheel = ColorWheelState(
                mutableStateOf(seed?.opaqueArgb()),
                mutableFloatStateOf(hsv?.h ?: Color(0xFF3482FF).toHsv().h),
                mutableFloatStateOf(hsv?.takeIf { it.v > 0.01f }?.s ?: 100f),
            ),
            channels = ColorChannelState(colorChannelText(seed)),
        )
    }
    LaunchedEffect(state, entry.source, seed) {
        val color = seed?.opaqueArgb()
        if (state.wheel.editing.value != color) {
            if (color == null) state.showForeground() else state.showColor(color)
        }
    }
    return state
}

/** Native state changes are observed once; wheel/slider projection is not a new color edit. */
@Composable
private fun ObserveColorChannelEdits(state: ColorEditorState, onColorChange: (Int) -> Unit) {
    val latestOnColorChange by rememberUpdatedState(onColorChange)
    LaunchedEffect(state) {
        var previous = state.channels.snapshot()
        snapshotFlow { state.channels.snapshot() }.collect { draft ->
            if (draft == state.channels.snapshot()) {
                val color = draft.colorAfterEdit(previous, state.wheel.editing.value)
                previous = draft
                if (color != null) {
                    state.applyColor(color, onColorChange = latestOnColorChange)
                    previous = state.channels.snapshot()
                }
            }
        }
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

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.BatteryColorCommonGrid(
    custom: BatteryCustomColorScheme,
    slot: BatteryColorSlot,
    state: ColorEditorState,
    onSourceChange: (BatteryColorSchemeSource) -> Unit,
    onColorChange: (Int) -> Unit,
) {
    val rows = remember { COMMON_BATTERY_COLORS.chunked(5) }
    val source = custom.entries.entryFor(slot).source
    BatterySheetSmallTitle(
        text = stringResource(R.string.battery_color_common),
        textColor = MiuixTheme.colorScheme.onBackgroundVariant,
    )
    GlassCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
        rows.forEachIndexed { index, colors ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = if (index == 0) 12.dp else 0.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                colors.forEach { color ->
                    BatteryCommonColorButton(
                        color = color,
                        selected = if (color == null) {
                            source == BatteryColorSchemeSource.FOLLOW_SYSTEM
                        } else {
                            source == BatteryColorSchemeSource.CUSTOM && state.wheel.editing.value == color
                        },
                        onClick = {
                            if (color == null) {
                                state.showForeground()
                                onSourceChange(BatteryColorSchemeSource.FOLLOW_SYSTEM)
                            } else {
                                state.applyColor(color, onColorChange = onColorChange)
                            }
                        },
                    )
                }
            }
        }
    }
}
