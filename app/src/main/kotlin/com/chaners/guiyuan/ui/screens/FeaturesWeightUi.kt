package com.chaners.guiyuan.ui.screens

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.NativeFontAxis
import com.chaners.guiyuan.settings.FontWeightSupport
import com.chaners.guiyuan.settings.FontSelection
import com.chaners.guiyuan.settings.FontFamilyChoice
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.preference.SliderPreference

internal data class FeatureWeightUi(
    val row: NativeWeightRow,
    val enabled: Boolean,
    val support: FontWeightSupport?,
    val valueRange: ClosedFloatingPointRange<Float>,
    val points: List<Float>?,
    val rangeText: String,
    val nativeDefault: Int? = null,
) {
    val adjustableRange: IntRange? get() = support?.range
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
        support = support,
        valueRange = range.first.toFloat()..range.last.toFloat(),
        points = points,
        rangeText = if (familyText == null) capabilityText else
            stringResource(R.string.font_weight_family_fallback_summary, capabilityText, familyText),
    )
}

private fun NativeFontAxis.State.adjustableSupport(): FontWeightSupport? = when (this) {
    NativeFontAxis.State.Requested -> FontWeightSupport.Requested
    is NativeFontAxis.State.Variable -> FontWeightSupport.continuous(axis)
    is NativeFontAxis.State.Discrete -> FontWeightSupport.discrete(weights)
    else -> null
}

internal fun NativeFontAxis.State.adjustableWeightRange(): IntRange? = adjustableSupport()?.range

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
) {
    BATTERY(R.string.battery_top_text_weight, R.drawable.ic_material_symbol_battery_5_bar),
    MOBILE_TYPE(R.string.mobile_type_weight, R.drawable.ic_material_symbol_5g),
    WIFI_STANDARD(R.string.wifi_standard_weight, R.drawable.ic_guiyuan_wifi_standard),
}

@Composable
internal fun NativeWeightSlider(
    value: Int,
    onValueChange: (Int) -> Unit,
    weight: FeatureWeightUi,
    dialogOpen: Boolean,
    onOpenDialog: () -> Unit,
) {
    val discrete = weight.support as? FontWeightSupport.Discrete
    val native = weight.nativeDefault
    val requested = if (value == 0 && native != null) native else value
    val effectiveValue = weight.support?.resolve(requested) ?: requested.coerceIn(
        weight.valueRange.start.roundToInt(), weight.valueRange.endInclusive.roundToInt(),
    )
    val discreteValues = discrete?.weights?.let { values ->
        if (native == null) values else (values + native).distinct().sorted()
    }
    val selected = if (value == 0 && native != null && discreteValues != null) native else effectiveValue
    val twoChoices = discreteValues?.size == 2
    val sliderRange = discreteValues?.let { 0f..it.lastIndex.toFloat() } ?: weight.valueRange
    val change: (Int) -> Unit = { onValueChange(if (native != null && it == native) 0 else it) }
    SliderPreference(
        value = discreteValues?.indexOf(selected)?.toFloat() ?: effectiveValue.toFloat(),
        onValueChange = { position ->
            if (discreteValues != null) {
                val index = if (twoChoices && position == 0.5f) 0 else position.roundToInt()
                discreteValues.getOrNull(index)?.let(change)
            } else {
                change(position.roundToInt())
            }
        },
        title = stringResource(weight.row.titleRes),
        summary = weight.rangeText,
        startAction = {
            SemanticLeadingIcon(
                weight.row.iconRes, weight.enabled, R.drawable.ic_material_symbol_line_weight,
                detailAtTop = weight.row == NativeWeightRow.WIFI_STANDARD,
            )
        },
        valueText = if (weight.row == NativeWeightRow.WIFI_STANDARD && value == 0)
            stringResource(R.string.wifi_standard_weight_native) else stringResource(R.string.integer_value, selected),
        valueRange = sliderRange,
        steps = discreteValues?.let { it.size - 2 } ?: 0,
        showKeyPoints = discrete != null,
        // MIUIX has no zero-interior-step mode. Endpoint magnets cover both halves.
        keyPoints = if (twoChoices) listOf(0f, 1f) else weight.points?.let { points ->
            if (native == null || native.toFloat() !in sliderRange) points else (points + native.toFloat()).distinct().sorted()
        },
        magnetThreshold = if (twoChoices) 0.51f else weight.adjustableRange?.let(::weightSnapThreshold) ?: 0f,
        hapticEffect = SliderDefaults.SliderHapticEffect.Step,
        holdDownState = dialogOpen && discrete == null,
        enabled = weight.enabled && weight.adjustableRange != null,
        onClick = if (discrete == null) onOpenDialog else null,
    )
}
