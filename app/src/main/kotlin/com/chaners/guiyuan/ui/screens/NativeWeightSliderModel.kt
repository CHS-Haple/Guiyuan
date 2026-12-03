package com.chaners.guiyuan.ui.screens

import com.chaners.guiyuan.settings.FontWeightSupport
import kotlin.math.roundToInt

/** Map verified weights to MIUIX slider positions; zero preserves the native face. */
internal data class NativeWeightSliderModel(
    val selected: Int,
    val native: Int?,
    val discreteValues: List<Int>?,
    val range: ClosedFloatingPointRange<Float>,
    val points: List<Float>?,
) {
    val twoChoices: Boolean get() = discreteValues?.size == 2
    val position: Float get() = discreteValues?.indexOf(selected)?.toFloat() ?: selected.toFloat()
    val steps: Int get() = discreteValues?.let { it.size - 2 } ?: 0

    fun storedValue(position: Float): Int? {
        val index = if (twoChoices && position == 0.5f) 0 else position.roundToInt()
        val selectedValue = if (discreteValues == null) index else discreteValues.getOrNull(index) ?: return null
        return if (native != null && selectedValue == native) 0 else selectedValue
    }

    companion object {
        fun resolve(value: Int, weight: FeatureWeightUi): NativeWeightSliderModel {
            val native = weight.nativeDefault
            val requested = if (value == 0 && native != null) native else value
            val selected = weight.support?.resolve(requested) ?: requested.coerceIn(
                weight.valueRange.start.roundToInt(), weight.valueRange.endInclusive.roundToInt(),
            )
            val discrete = weight.support as? FontWeightSupport.Discrete
            if (discrete != null) return discreteModel(selected, native, discrete)
            val anchor = native?.coerceIn(
                weight.valueRange.start.roundToInt(), weight.valueRange.endInclusive.roundToInt(),
            )
            val points = if (anchor == null) weight.points else (weight.points.orEmpty() + anchor.toFloat()).distinct().sorted()
            return NativeWeightSliderModel(selected, anchor, null, weight.valueRange, points)
        }

        // Do not invent a third distinct rendering choice from a numeric label alone.
        private fun discreteModel(selected: Int, native: Int?, support: FontWeightSupport.Discrete): NativeWeightSliderModel {
            val values = support.weights
            val points = if (values.size == 2) listOf(0f, 1f) else null
            return NativeWeightSliderModel(selected, native?.let(support::resolve), values, 0f..values.lastIndex.toFloat(), points)
        }
    }
}
