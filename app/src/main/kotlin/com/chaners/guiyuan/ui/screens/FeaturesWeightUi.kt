package com.chaners.guiyuan.ui.screens

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.TOP_TEXT_WEIGHT_DEFAULT
import com.chaners.guiyuan.settings.MOBILE_TYPE_WEIGHT_DEFAULT
import com.chaners.guiyuan.settings.WIFI_STANDARD_WEIGHT_DEFAULT
import com.chaners.guiyuan.settings.NativeFontAxis
import com.chaners.guiyuan.settings.FontWeightSupport
import com.chaners.guiyuan.settings.FontSelection
import com.chaners.guiyuan.settings.FontFamilyChoice
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.SliderDefaults

internal data class FeatureWeightUi(
    val row: NativeWeightRow,
    val enabled: Boolean,
    val support: FontWeightSupport?,
    val valueRange: ClosedFloatingPointRange<Float>,
    val points: List<Float>?,
    val rangeText: String,
    val nativeDefault: Int? = null,
    val pending: Boolean = false,
) {
    val adjustableRange: IntRange? get() = support?.range
    val inputRange: IntRange get() = valueRange.start.roundToInt()..valueRange.endInclusive.roundToInt()
}

@Composable
internal fun featureWeightUi(
    report: NativeFontAxis.Report,
    fallbackRange: IntRange,
    row: NativeWeightRow,
    enabled: Boolean,
    selection: FontSelection,
): FeatureWeightUi {
    val support = report.state.adjustableSupport()
    val range = support?.range ?: fallbackRange
    val points = remember(support) {
        support?.takeUnless { it is FontWeightSupport.Discrete }?.range?.let(::weightSnapPoints)
    }
    val capabilityText = when (support) {
        FontWeightSupport.Requested -> stringResource(R.string.font_weight_requested_range, range.first, range.last)
        is FontWeightSupport.Continuous -> stringResource(R.string.font_weight_range, range.first, range.last)
        is FontWeightSupport.Discrete -> stringResource(R.string.font_weight_discrete, support.weights.size)
        null -> stringResource(
            if (report.state == NativeFontAxis.State.Pending) R.string.font_weight_pending
            else R.string.font_weight_unverified,
        )
    }
    val familyText = if (selection.family != FontFamilyChoice.SYSTEM && report.family == FontFamilyChoice.SYSTEM) {
        stringResource(R.string.font_family_fallback)
    } else null
    return FeatureWeightUi(
        row = row,
        enabled = enabled,
        nativeDefault = report.nativeWeight,
        pending = report.state == NativeFontAxis.State.Pending,
        support = support,
        valueRange = range.first.toFloat()..range.last.toFloat(),
        points = points,
        rangeText = if (familyText == null) capabilityText else
            stringResource(R.string.font_weight_family_fallback_summary, capabilityText, familyText),
    )
}

internal fun FeatureWeightUi.inputValue(value: Int): Int = value.coerceIn(inputRange)

internal fun NativeFontAxis.State.adjustableSupport(): FontWeightSupport? = when (this) {
    NativeFontAxis.State.Requested -> FontWeightSupport.Requested
    is NativeFontAxis.State.Variable -> FontWeightSupport.continuous(axis)
    is NativeFontAxis.State.Discrete -> FontWeightSupport.discrete(weights)
    else -> null
}

internal fun weightSnapPoints(range: IntRange): List<Float> {
    if (range.isEmpty()) return emptyList()
    val first = ((range.first + 49) / 50) * 50
    return if (first > range.last) emptyList() else (first..range.last step 50).map(Int::toFloat)
}

// MIUIX's magnet threshold is normalized; shrink it when 50-point anchors get dense.
internal fun weightSnapThreshold(range: IntRange): Float =
    minOf(0.02f, 12.5f / (range.last - range.first).coerceAtLeast(1))

internal enum class NativeWeightRow(
    @StringRes val titleRes: Int,
    @DrawableRes val iconRes: Int,
    val defaultValue: Int,
) {
    BATTERY(R.string.battery_top_text_weight, R.drawable.ic_material_symbol_battery_5_bar, TOP_TEXT_WEIGHT_DEFAULT),
    MOBILE_TYPE(R.string.mobile_type_weight, R.drawable.ic_material_symbol_5g, MOBILE_TYPE_WEIGHT_DEFAULT),
    WIFI_STANDARD(R.string.wifi_standard_weight, R.drawable.ic_guiyuan_wifi_standard, WIFI_STANDARD_WEIGHT_DEFAULT),
}

@Composable
internal fun NativeWeightSlider(
    value: Int,
    onValueChange: (Int) -> Unit,
    weight: FeatureWeightUi,
    dialogOpen: Boolean,
    onOpenDialog: () -> Unit,
) {
    val model = remember(value, weight) { NativeWeightSliderModel.resolve(value, weight) }
    val discrete = model.discreteValues != null
    ThumbSliderPreference(
        value = model.position,
        onValueChange = { position -> model.storedValue(position)?.let(onValueChange) },
        presentation = NumericSliderPresentation(
            title = stringResource(weight.row.titleRes),
            summary = weight.rangeText,
            startAction = {
                SemanticLeadingIcon(
                    weight.row.iconRes, weight.enabled, R.drawable.ic_material_symbol_line_weight,
                    detailAtTop = weight.row == NativeWeightRow.WIFI_STANDARD,
                )
            },
            valueText = if (value == weight.row.defaultValue)
                stringResource(R.string.font_weight_default) else stringResource(R.string.integer_value, model.selected),
            holdDownState = dialogOpen && !discrete,
            enabled = weight.enabled && weight.adjustableRange != null,
        ),
        range = NumericSliderRange(
            valueRange = model.range,
            unit = NumericSliderUnit.INTEGER,
            steps = model.steps,
            keyPoints = model.points,
            magnetThreshold = if (model.twoChoices) 0.51f else weight.adjustableRange?.let(::weightSnapThreshold) ?: 0f,
            hapticEffect = SliderDefaults.SliderHapticEffect.Step,
            showKeyPoints = discrete,
        ),
        onClick = if (!discrete) onOpenDialog else null,
    )
}
