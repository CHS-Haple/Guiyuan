package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import kotlin.math.abs
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Native preference and slider rendering; only the empty track's touch admission is adapted. */
@Composable
internal fun ThumbSliderPreference(
    value: Float,
    onValueChange: (Float) -> Unit,
    presentation: NumericSliderPresentation,
    range: NumericSliderRange,
    onClick: (() -> Unit)? = null,
    onFinished: (() -> Unit)? = null,
) {
    val enabled = presentation.enabled
    val valueText = presentation.valueText ?: stringResource(
        if (range.unit.suffix == null) R.string.integer_value else R.string.percent_value,
        range.displayValue(value),
    )
    val end: @Composable RowScope.() -> Unit = {
        Text(
            text = valueText,
            fontSize = MiuixTheme.textStyles.body2.fontSize,
            color = if (enabled) MiuixTheme.colorScheme.onSurfaceVariantActions else MiuixTheme.colorScheme.disabledOnSecondaryVariant,
        )
    }
    val bottom: @Composable () -> Unit = {
        ThumbSlider(value, range, enabled, onValueChange, onFinished)
    }
    if (onClick != null) {
        ArrowPreference(
            title = presentation.title,
            summary = presentation.summary,
            startAction = presentation.startAction,
            endActions = end,
            bottomAction = bottom,
            insideMargin = presentation.insideMargin,
            enabled = enabled,
            holdDownState = presentation.holdDownState,
            onClick = onClick,
        )
    } else {
        BasicComponent(
            title = presentation.title,
            summary = presentation.summary,
            startAction = presentation.startAction,
            insideMargin = presentation.insideMargin,
            enabled = enabled,
            holdDownState = presentation.holdDownState,
            endActions = {
                Row(Modifier.align(Alignment.CenterVertically).weight(1f, fill = false), content = end)
            },
            bottomAction = bottom,
        )
    }
}

@Composable
private fun ThumbSlider(
    value: Float,
    range: NumericSliderRange,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    onFinished: (() -> Unit)?,
) {
    val current = value.coerceIn(range.valueRange)
    val fraction = (current - range.valueRange.start) / (range.valueRange.endInclusive - range.valueRange.start)
    val haptic = LocalHapticFeedback.current
    SliderTouchGate(
        fraction = fraction,
        hitRadiusRatio = 0.5f * (0.72f + 0.5f), // MIUIX RC08's thumb hit radius.
        enabled = enabled,
        onTrackTap = { picked ->
            val next = sliderTapValue(picked, range)
            if (next != current) {
                onValueChange(next)
                sliderTapHaptic(next, range)?.let(haptic::performHapticFeedback)
            }
            onFinished?.invoke()
        },
    ) {
        Slider(
            value = current,
            onValueChange = onValueChange,
            onValueChangeFinished = onFinished,
            enabled = enabled,
            valueRange = range.valueRange,
            steps = range.steps,
            showKeyPoints = range.showKeyPoints,
            keyPoints = range.keyPoints,
            magnetThreshold = range.magnetThreshold,
            hapticEffect = range.hapticEffect,
        )
    }
}

// MIUIX exposes neither track-tap resolution nor an opt-out from off-thumb dragging.
internal fun sliderTapValue(fraction: Float, range: NumericSliderRange): Float {
    val f = fraction.coerceIn(0f, 1f)
    val start = range.valueRange.start
    val end = range.valueRange.endInclusive
    val span = end - start
    if (range.steps > 0) {
        val count = range.steps + 1
        return (start.toDouble() + (end.toDouble() - start) * (f * count).roundToInt() / count).toFloat()
    }
    val nearest = range.keyPoints?.minByOrNull { abs((it - start) / span - f) }
    return if (nearest != null && abs((nearest - start) / span - f) < range.magnetThreshold) {
        nearest.coerceIn(range.valueRange)
    } else start * (1f - f) + end * f
}

// A one-shot track tap follows the native slider's edges and custom key-point feedback.
private fun sliderTapHaptic(value: Float, range: NumericSliderRange): HapticFeedbackType? {
    if (range.hapticEffect == SliderDefaults.SliderHapticEffect.None) return null
    val start = range.valueRange.start
    val end = range.valueRange.endInclusive
    if (value == start || value == end) return HapticFeedbackType.GestureThresholdActivate
    if (range.hapticEffect != SliderDefaults.SliderHapticEffect.Step) return null
    return HapticFeedbackType.TextHandleMove.takeIf {
        range.keyPoints?.any { point -> abs(point - value) / (end - start) < 0.005f } == true
    }
}
