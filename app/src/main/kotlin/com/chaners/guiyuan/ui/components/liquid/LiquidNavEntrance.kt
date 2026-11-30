// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0
// The published GlassNavigationBar embeds this group motion; Liquid reuses its public motion spec.

package com.chaners.guiyuan.ui.components.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.glass.GlassMotion
import kotlin.time.Duration.Companion.milliseconds

/**
 * Only the Liquid group's presentation layer differs from upstream GlassNavigationBar.
 * MIUIX supplies the scale, blur, delay and spring spec; Liquid owns no separate timing.
 * Apply to the capsule and independent action as one group, not to the entire Scaffold slot.
 */
@Composable
internal fun Modifier.liquidNavEntrance(visible: Boolean): Modifier {
    val scale = remember { Animatable(if (visible) 1f else GlassMotion.NAV_HIDE_SCALE) }
    LaunchedEffect(visible) {
        if (visible) {
            delay(GlassMotion.NAV_SHOW_DELAY_MS.milliseconds)
            scale.animateTo(1f, GlassMotion.navShowHide())
        } else {
            scale.animateTo(GlassMotion.NAV_HIDE_SCALE, GlassMotion.navShowHide())
        }
    }
    return this.graphicsLayer {
        val size = scale.value
        val opacity = ((size - GlassMotion.NAV_HIDE_SCALE) / (1f - GlassMotion.NAV_HIDE_SCALE))
            .coerceIn(0f, 1f)
        scaleX = size
        scaleY = size
        alpha = opacity
        val blur = ((1f - opacity) * GlassMotion.NAV_HIDE_BLUR_DP).dp.toPx()
        renderEffect = if (blur > 0.5f) BlurEffect(blur, blur, TileMode.Decal) else null
    }
}
