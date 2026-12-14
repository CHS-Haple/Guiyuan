package com.chaners.guiyuan.ui.components.liquid

import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Portrait and wide rails share the same proportional Liquid press feedback. */
internal object LiquidFeedbackSpec {
    const val PressedLensScale = 78f / 56f
    const val PressedItemScale = 1.2f
    val PressedPanelGrowth = 16.dp
    // The rail's original 56dp lens grows by 22dp; the 48dp portrait lens uses the same scale ratio.
    val PressedLensGrowth = 22.dp
}

/** Same X deformation as the portrait lens renderer, including its velocity stretch. */
internal fun liquidRenderedLensScaleX(scaleX: Float, velocity: Float): Float =
    scaleX / (1f - (velocity / 10f * 0.75f).coerceIn(-0.2f, 0.2f))

/** Extend the optical lens like the native Glass indicator; keep destination slots unchanged. */
internal fun liquidPortraitLensScaleX(
    scaleX: Float, velocity: Float, lensWidthPx: Float, overhangPx: Float,
): Float = (1f + 2f * overhangPx / lensWidthPx.coerceAtLeast(1f)) *
    liquidRenderedLensScaleX(scaleX, velocity)

/**
 * The portrait lens and panel are siblings. The action follows whichever
 * visible logical-end edge reaches farther, without adding their growth twice.
 */
internal fun liquidPortraitActionReachPx(
    panelReachPx: Float,
    lensWidthPx: Float,
    lensScaleX: Float,
    lensDistanceFromEndPx: Float,
    endInsetPx: Float,
): Float {
    val panel = panelReachPx.coerceAtLeast(0f)
    val lens = (lensScaleX - 1f) * lensWidthPx / 2f - lensDistanceFromEndPx - endInsetPx
    // Only blend the two edges near their intersection, within the existing inset.
    return liquidOuterReachPx(panel, lens, minOf(panel, endInsetPx.coerceAtLeast(0f)))
}

/** Tangent-continuous upper envelope; exact outside the transition band, never below either edge. */
internal fun liquidOuterReachPx(panel: Float, lens: Float, band: Float): Float {
    val outer = maxOf(panel, lens)
    val remaining = band - abs(panel - lens)
    return if (band > 0f && remaining > 0f) {
        outer + remaining * remaining / (4f * band)
    } else outer
}

/** Only the live selection lens, not a hypothetical last-tab lens, can extend past the panel. */
internal fun liquidRailVisibleLensOverhangPx(
    panelWidthPx: Float,
    panelScale: Float,
    lensRightPx: Float,
    animatedLensX: Float,
    lensGrowthPx: Float,
    endInsetPx: Float,
): Float {
    val range = LiquidFeedbackSpec.PressedLensScale - 1f
    val extension = lensGrowthPx / 2f * ((animatedLensX - 1f) / range)
    val reach = lensRightPx + extension - panelWidthPx
    val band = minOf(extension.coerceAtLeast(0f), endInsetPx.coerceAtLeast(0f))
    return liquidOuterReachPx(0f, reach, band) * panelScale
}

/** Portrait-width panel press growth, kept bounded by the long side of a wide rail. */
internal fun liquidPanelPressScale(
    widthPx: Float,
    heightPx: Float,
    growthPx: Float,
    progress: Float,
): Float = 1f + growthPx * progress.coerceIn(0f, 1f) /
    maxOf(widthPx, heightPx).coerceAtLeast(1f)
