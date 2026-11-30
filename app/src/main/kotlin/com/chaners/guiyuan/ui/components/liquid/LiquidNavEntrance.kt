// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0
// The published GlassNavigationBar embeds this group motion; Liquid reuses its public motion spec.

package com.chaners.guiyuan.ui.components.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.glass.GlassMotion
import kotlin.time.Duration.Companion.milliseconds

/**
 * Presentation lifecycle shared by the Liquid capsule and its independent action.
 * Matches upstream GlassNavigationBar: enable on entry, disable only after exit settles.
 */
@Stable
internal class LiquidNavEntranceState(initiallyVisible: Boolean) {
    val scale = Animatable(if (initiallyVisible) 1f else GlassMotion.NAV_HIDE_SCALE)
    var interactionEnabled by mutableStateOf(initiallyVisible)
        private set

    suspend fun enter() {
        interactionEnabled = true
        delay(GlassMotion.NAV_SHOW_DELAY_MS.milliseconds)
        scale.animateTo(1f, GlassMotion.navShowHide())
    }

    suspend fun exit() {
        scale.animateTo(GlassMotion.NAV_HIDE_SCALE, GlassMotion.navShowHide())
        interactionEnabled = false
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
internal fun Modifier.liquidNavEntrance(state: LiquidNavEntranceState): Modifier = this.graphicsLayer {
    val show = state.scale.value
    val visibility = ((show - GlassMotion.NAV_HIDE_SCALE) / (1f - GlassMotion.NAV_HIDE_SCALE))
        .coerceIn(0f, 1f)
    scaleX = show
    scaleY = show
    alpha = visibility
    val blurPx = ((1f - visibility) * GlassMotion.NAV_HIDE_BLUR_DP).dp.toPx()
    renderEffect = if (blurPx > 0.5f) BlurEffect(blurPx, blurPx, TileMode.Decal) else null
}
