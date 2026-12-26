// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0
// The published GlassNavigationBar embeds this group motion; Liquid reuses its public motion spec.

package com.chaners.guiyuan.ui.components.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.glass.GlassMotion
import kotlin.time.Duration.Companion.milliseconds

// Match MIUIX #549's internal navigationBarScale: the public Folme primitive
// carries the same physical spring and finer normalized-scale settle threshold.
private val liquidNavScaleSpring = folmeSpring(1f, 0.3f, visibilityThreshold = 0.0015f)

/** The Liquid panel and trailing action use the same real Compose shadow radius. */
internal val LiquidNavTransitionOutsets = (LiquidNavSpec.shadowRadius + GlassMotion.NAV_HIDE_BLUR_DP.dp).let { reach ->
    LayerOutsets(left = reach, top = reach, right = reach, bottom = reach)
}

/**
 * Presentation lifecycle shared by the Liquid capsule and its independent action.
 * The scale is the single presentation clock; input is gated by the caller's visibility target.
 */
@Stable
internal class LiquidNavEntranceState(initiallyVisible: Boolean) {
    val scale = Animatable(if (initiallyVisible) 1f else GlassMotion.NAV_HIDE_SCALE)
    val shown by derivedStateOf { scale.value > GlassMotion.NAV_HIDE_SCALE }

    suspend fun enter() {
        if (!shown) delay(GlassMotion.NAV_SHOW_DELAY_MS.milliseconds)
        scale.animateTo(1f, liquidNavScaleSpring)
    }

    suspend fun exit() {
        scale.animateTo(GlassMotion.NAV_HIDE_SCALE, liquidNavScaleSpring)
    }
}

/** The same visible-source contract and animation specs as upstream GlassNavigationBar. */
@Composable
internal fun rememberLiquidNavEntranceState(visible: Boolean): LiquidNavEntranceState {
    val state = remember { LiquidNavEntranceState(visible) }
    LaunchedEffect(visible) {
        if (visible) state.enter() else state.exit()
    }
    return state
}

/**
 * Exactly the upstream Android Glass bottom inset allocation: reserve space outside
 * the animated graphics layer rather than scale/blur an empty system-gesture strip.
 */
internal fun Modifier.liquidNavBottomInset(bottomPadding: Dp): Modifier = layout { measurable, constraints ->
    val bottomPx = bottomPadding.roundToPx().coerceAtLeast(0)
    val placeable = measurable.measure(constraints.offset(vertical = -bottomPx))
    layout(
        constraints.constrainWidth(placeable.width),
        constraints.constrainHeight(placeable.height + bottomPx),
    ) {
        placeable.placeRelative(0, 0)
    }
}

/**
 * Only the Liquid material's presentation layer is local; motion is pinned MIUIX
 * GlassMotion, and the independent action uses the same presentation state.
 */
internal fun Modifier.liquidNavEntrance(state: LiquidNavEntranceState): Modifier {
    return this.graphicsLayer {
        val show = state.scale.value
        val visibility = ((show - GlassMotion.NAV_HIDE_SCALE) / (1f - GlassMotion.NAV_HIDE_SCALE))
            .coerceIn(0f, 1f)
        scaleX = show
        scaleY = show
        alpha = visibility
        outsets = if (visibility < 1f) LiquidNavTransitionOutsets else LayerOutsets.Zero
        val blurPx = ((1f - visibility) * GlassMotion.NAV_HIDE_BLUR_DP).dp.toPx()
        renderEffect = if (blurPx > 0.5f) BlurEffect(blurPx, blurPx, TileMode.Decal) else null
    }
}
