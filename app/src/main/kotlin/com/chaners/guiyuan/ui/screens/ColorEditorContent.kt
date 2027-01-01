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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.opaqueArgb
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.color.api.toHsv
import top.yukonga.miuix.kmp.color.space.Hsv
import top.yukonga.miuix.kmp.basic.SmallTitle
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
        // The repository stays the sole persistent writer.
        onColorChange(color.opaqueArgb())
    }

    fun applyHsv(hsv: Hsv, onColorChange: (Int) -> Unit) {
        applyColor(hsv.toColor().toArgb(), hsv.h, onColorChange)
    }

    fun syncColor(observed: Int?, readColor: () -> Int?) {
        if (wheel.editing.value == observed?.opaqueArgb()) return
        // Preference observations can lag behind rapid edits. Only the current
        // repository value can replace a local draft, never an older emission.
        val current = readColor()?.opaqueArgb()
        if (wheel.editing.value == current) return
        if (current == null) showForeground() else showColor(current)
    }
}

@Composable
internal fun rememberColorEditorState(
    seed: Int?,
    readColor: () -> Int?,
    sourceKey: Any? = null,
): ColorEditorState {
    val latestReadColor by rememberUpdatedState(readColor)
    val state = remember {
        val color = readColor()?.opaqueArgb()
        val hsv = color?.let { Color(it).toHsv() }
        ColorEditorState(
            wheel = ColorWheelState(
                mutableStateOf(color),
                mutableFloatStateOf(hsv?.h ?: Color(0xFF3482FF).toHsv().h),
                mutableFloatStateOf(hsv?.takeIf { it.v > 0.01f }?.s ?: 100f),
            ),
            channels = ColorChannelState(colorChannelText(color)),
        )
    }
    LaunchedEffect(state, sourceKey, seed) {
        state.syncColor(seed, latestReadColor)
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

@OptIn(ExperimentalScrollBarApi::class)
@Composable
internal fun ColorEditorLayout(
    contentPadding: PaddingValues,
    scrollState: ScrollState,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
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
            content()
        }
        VerticalScrollBar(
            adapter = rememberScrollBarAdapter(scrollState),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            trackPadding = contentPadding,
        )
    }
}


@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.ColorEditorFields(
    state: ColorEditorState,
    selected: (Int?) -> Boolean,
    onColorChange: (Int) -> Unit,
    onForeground: () -> Unit,
    foregroundLabel: Int = R.string.battery_color_follow_inversion,
) {
    ObserveColorChannelEdits(state, onColorChange)
    ColorCommonGrid(selected, foregroundLabel) { color ->
        if (color == null) {
            state.showForeground()
            onForeground()
        } else {
            state.applyColor(color, onColorChange = onColorChange)
        }
    }
    ColorHsvPanel(state, onColorChange)
    ColorPreciseFields(state.channels)
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.ColorCommonGrid(
    selected: (Int?) -> Boolean,
    foregroundLabel: Int,
    onSelect: (Int?) -> Unit,
) {
    val rows = remember { COMMON_BATTERY_COLORS.chunked(5) }
    SmallTitle(
        text = stringResource(R.string.battery_color_common),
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
                        selected = selected(color),
                        onClick = { onSelect(color) },
                        foregroundLabel = foregroundLabel,
                    )
                }
            }
        }
    }
}

/** Shared style row for the battery detail editor and simpler single-color editors. */
@Composable
internal fun ColorStylePreference(
    items: List<String>,
    selectedIndex: Int,
    summary: String,
    color: Int?,
    onSelectedIndexChange: (Int) -> Unit,
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        UiDropdownPreference(
            items = items,
            selectedIndex = selectedIndex,
            title = stringResource(R.string.battery_color_source),
            summary = summary,
            startAction = {
                if (color == null) BatteryColorMosaic(size = 24.dp)
                else BatteryColorDot(color = color, size = 24.dp)
            },
            onSelectedIndexChange = onSelectedIndexChange,
        )
    }
}
