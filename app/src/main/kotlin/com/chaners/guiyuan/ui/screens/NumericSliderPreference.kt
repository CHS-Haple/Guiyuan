package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.SliderDefaults

internal enum class NumericSliderUnit(val multiplier: Int, val suffix: String?) {
    INTEGER(1, null),
    PERCENT(1, "%"),
    RATIO(100, "%");

    fun display(value: Float): Int = (value * multiplier).roundToInt()
    fun raw(value: Int): Float = value.toFloat() / multiplier
}

internal data class NumericSliderRange(
    val valueRange: ClosedFloatingPointRange<Float>,
    val unit: NumericSliderUnit,
    val steps: Int = 0,
    val keyPoints: List<Float>? = null,
    val magnetThreshold: Float = 0.02f,
    val hapticEffect: SliderDefaults.SliderHapticEffect = SliderDefaults.DefaultHapticEffect,
    val showKeyPoints: Boolean = keyPoints != null,
)

internal val NumericSliderRange.displayRange: IntRange
    get() = unit.display(valueRange.start)..unit.display(valueRange.endInclusive)

internal fun NumericSliderRange.displayValue(value: Float): Int = unit.display(value).coerceIn(displayRange)

@Composable
internal fun NumericSliderRange.inputModel(title: String): IntegerInputModel {
    val res = if (unit.suffix == null) R.string.integer_input_range else R.string.percent_input_range
    return IntegerInputModel(
        title = title,
        summary = stringResource(res, displayRange.first, displayRange.last),
        range = displayRange,
        suffix = unit.suffix,
    )
}

internal data class NumericSliderPresentation(
    val title: String,
    val startAction: @Composable (() -> Unit)?,
    val summary: String? = null,
    val insideMargin: PaddingValues = BasicComponentDefaults.InsideMargin,
    val valueText: String? = null,
    val enabled: Boolean = true,
    val dialog: NumericSliderDialog? = null,
)

internal data class NumericSliderDialog(
    val isOpen: Boolean,
    val open: () -> Unit,
)

@Composable
internal fun NumericSliderPreference(
    value: Float,
    onValueChange: (Float) -> Unit,
    presentation: NumericSliderPresentation,
    range: NumericSliderRange,
    enabled: Boolean = true,
    holdDownState: Boolean,
    onOpenDialog: () -> Unit,
) {
    ThumbSliderPreference(
        value = value,
        onValueChange = { if (enabled) onValueChange(it) },
        presentation = presentation.copy(
            enabled = enabled,
            dialog = NumericSliderDialog(enabled && holdDownState) { if (enabled) onOpenDialog() },
        ),
        range = range,
    )
}
