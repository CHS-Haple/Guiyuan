package com.chaners.guiyuan.settings

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

// Temporary engineering override. AUTO is the production default.
internal enum class FontWeightMode {
    AUTO, OVERRIDE, VARIATION_SETTINGS, TYPEFACE;

    companion object {
        fun fromStored(value: String?): FontWeightMode =
            entries.firstOrNull { it.name == value } ?: AUTO
    }
}

/** Verified distinct rendering choices; discrete Typeface values are matching requests, not axis measurements. */
internal sealed interface FontWeightSupport {
    val range: IntRange

    fun resolve(requested: Int): Int

    data class Continuous(val axis: FontWeightAxis) : FontWeightSupport {
        override val range: IntRange
            get() = ceil(axis.min.toDouble()).toInt()..floor(axis.max.toDouble()).toInt()

        override fun resolve(requested: Int): Int = requested.coerceIn(range)
    }

    data class Discrete(val weights: List<Int>) : FontWeightSupport {
        override val range: IntRange
            get() = weights.first()..weights.last()

        override fun resolve(requested: Int): Int {
            val bounded = requested.coerceIn(range)
            return weights.minBy { abs(it - bounded) }
        }
    }

    companion object {
        fun continuous(axis: FontWeightAxis?): Continuous? =
            NativeFontAxisPolicy.checked(axis)?.let(::Continuous)?.takeIf { it.range.first < it.range.last }

        fun discrete(weights: List<Int>): Discrete? =
            weights.distinct().sorted().takeIf { it.size in 2..64 && it.all { w -> w in 1..1000 } }?.let(::Discrete)
    }
}
