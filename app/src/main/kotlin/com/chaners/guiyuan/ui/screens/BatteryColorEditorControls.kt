package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.HsvHueSlider
import top.yukonga.miuix.kmp.basic.HsvSaturationSlider
import top.yukonga.miuix.kmp.basic.HsvValueSlider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.color.api.toHsv
import top.yukonga.miuix.kmp.color.space.Hsv
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.ColorHsvPanel(
    state: ColorEditorState,
    onColorChange: (Int) -> Unit,
) {
    val hsv = state.wheel.editing.value?.let { Color(it).toHsv() }
    SmallTitle(
        text = stringResource(R.string.battery_color_full_adjustment),
    )
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(
                start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp,
            ),
        ) {
            BatteryColorField(
                color = state.wheel.editing.value?.let(::Color),
                hue = state.wheel.hue.floatValue,
                saturation = state.wheel.saturation.floatValue,
                onColorChanged = { color, hue ->
                    state.applyColor(color.toArgb(), hue, onColorChange)
                },
            )
        }
        if (hsv != null) {
            BatteryColorHueRow(state, onColorChange)
            BatteryColorSaturationRow(state, hsv, onColorChange)
            BatteryColorBrightnessRow(state, hsv, onColorChange)
        } else {
            BasicComponent(
                title = stringResource(R.string.battery_color_no_fixed_color),
                summary = stringResource(R.string.battery_color_no_fixed_color_summary),
                enabled = false,
            )
        }
    }
}

@Composable
private fun BatteryColorHueRow(
    state: ColorEditorState,
    onColorChange: (Int) -> Unit,
) {
    BatteryHsvAdjustmentRow(
        title = stringResource(R.string.battery_color_hue),
        valueText = "${state.wheel.hue.floatValue.roundToInt()}°",
    ) {
        val change: (Float) -> Unit = { fraction ->
            val hue = fraction * 360f
            val current = state.wheel.editing.value?.let { Color(it).toHsv() }
            state.applyColor(
                Hsv(hue, state.wheel.saturation.floatValue, current?.v ?: 100f).toColor().toArgb(),
                hue,
                onColorChange,
            )
        }
        HsvTrack(state.wheel.hue.floatValue / 360f, change) {
            HsvHueSlider(currentHue = state.wheel.hue.floatValue, onHueChanged = change)
        }
    }
}

@Composable
private fun BatteryColorSaturationRow(
    state: ColorEditorState,
    hsv: Hsv,
    onColorChange: (Int) -> Unit,
) {
    BatteryHsvAdjustmentRow(
        title = stringResource(R.string.battery_color_saturation),
        valueText = "${state.wheel.saturation.floatValue.roundToInt()}%",
    ) {
        val change: (Float) -> Unit = { saturation ->
            state.wheel.saturation.floatValue = saturation * 100f
            state.applyColor(
                Hsv(state.wheel.hue.floatValue, saturation * 100f, hsv.v).toColor().toArgb(),
                onColorChange = onColorChange,
            )
        }
        HsvTrack(state.wheel.saturation.floatValue / 100f, change) {
            HsvSaturationSlider(
                currentHue = state.wheel.hue.floatValue,
                currentSaturation = state.wheel.saturation.floatValue / 100f,
                onSaturationChanged = change,
            )
        }
    }
}

@Composable
private fun BatteryColorBrightnessRow(
    state: ColorEditorState,
    hsv: Hsv,
    onColorChange: (Int) -> Unit,
) {
    BatteryHsvAdjustmentRow(
        title = stringResource(R.string.battery_color_brightness),
        valueText = "${hsv.v.roundToInt()}%",
    ) {
        val change: (Float) -> Unit = { value ->
            state.applyColor(
                Hsv(state.wheel.hue.floatValue, state.wheel.saturation.floatValue, value * 100f).toColor().toArgb(),
                onColorChange = onColorChange,
            )
        }
        HsvTrack(hsv.v / 100f, change) {
            HsvValueSlider(
                currentHue = state.wheel.hue.floatValue,
                currentSaturation = state.wheel.saturation.floatValue / 100f,
                currentValue = hsv.v / 100f,
                onValueChanged = change,
            )
        }
    }
}

@Composable
private fun HsvTrack(fraction: Float, onChange: (Float) -> Unit, slider: @Composable () -> Unit) {
    val haptic = LocalHapticFeedback.current
    SliderTouchGate(
        fraction = fraction,
        hitRadiusRatio = 10f / 26f, // RC08 ColorSlider's 20 dp indicator and 26 dp track.
        onTrackTap = { next ->
            if (next != fraction) {
                onChange(next)
                if (next == 0f || next == 1f) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            }
        },
        slider = slider,
    )
}

@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.ColorPreciseFields(
    channels: ColorChannelState,
) {
    SmallTitle(
        text = stringResource(R.string.battery_color_precise_input),
    )
    GlassCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
        BatteryHexField(channels.hex)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BatteryRgbChannelField(channels.red, "R")
            BatteryRgbChannelField(channels.green, "G")
            BatteryRgbChannelField(channels.blue, "B")
        }
    }
}

private val HexInputTransformation = InputTransformation {
    val raw = asCharSequence().toString()
    val normalized = raw.removePrefix("#").uppercase().filter { it.isDigit() || it in 'A'..'F' }
    if (normalized.length > 6) revertAllChanges()
    else if (raw != normalized) replace(0, length, normalized)
}

private val RgbInputTransformation = InputTransformation {
    if (length > 3 || !asCharSequence().all(Char::isDigit)) revertAllChanges()
}

@Composable
private fun BatteryHexField(input: TextFieldState) {
    GlassTextField(
        state = input,
        inputTransformation = HexInputTransformation,
        modifier = Modifier.fillMaxWidth(),
        label = stringResource(R.string.battery_color_hex),
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
    )
}

@Composable
private fun RowScope.BatteryRgbChannelField(input: TextFieldState, label: String) {
    GlassTextField(
        state = input,
        inputTransformation = RgbInputTransformation,
        modifier = Modifier.weight(1f),
        label = label,
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
private fun BatteryHsvAdjustmentRow(
    title: String,
    valueText: String,
    slider: @Composable () -> Unit,
) {
    BasicComponent(
        title = title,
        endActions = {
            Text(
                text = valueText,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                modifier = Modifier.padding(end = 8.dp),
            )
        },
        bottomAction = slider,
    )
}
