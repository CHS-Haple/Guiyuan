package com.chaners.guiyuan.settings

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

// Automatic matching is the default; explicit methods are user preferences.
@Serializable
internal enum class FontWeightMode {
    AUTO, OVERRIDE, VARIATION_SETTINGS, TYPEFACE;

    companion object {
        fun fromStored(value: String?): FontWeightMode =
            entries.firstOrNull { it.name == value } ?: AUTO
    }
}

/** Actual adjustment domain, either verified rendering choices or native matching requests. */
internal sealed interface FontWeightSupport {
    val range: IntRange

    fun resolve(requested: Int): Int

    // A request is not evidence that the font renders every weight differently.
    data object Requested : FontWeightSupport {
        override val range = 100..1000

        override fun resolve(requested: Int): Int = requested.coerceIn(range)
    }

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
