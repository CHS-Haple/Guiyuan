// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.chaners.guiyuan.ui.glass
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults

import top.yukonga.miuix.kmp.glass.GlassMotion

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import top.yukonga.miuix.kmp.material.GlassShadows

/**
 * Lays out the Liquid navigation capsule and an independent trailing action.
 *
 * The action's measured width and native spacing are reserved before measuring [content], so both fit
 * within the same constraints and are centered as a group. A null [trailingAction] reserves no
 * space after its exit animation completes. Width, spacing, scale and opacity animate together.
 * Placement follows the current layout direction.
 *
 * @param modifier Modifier applied to the combined layout.
 * @param trailingAction Optional independent action, such as an icon button.
 * @param content Navigation capsule, excluding outer margins and system bar insets.
 */
@Composable
internal fun LiquidNavigationBarLayout(
    modifier: Modifier = Modifier,
    trailingAction: (@Composable () -> Unit)? = null,
    interactionEnabled: Boolean,
    shown: Boolean,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val shadowOutsets = remember(density) { with(density) { barTransitionOutsets(GlassShadows.Regular) } }
    val actionProgress = animateFloatAsState(
        targetValue = if (trailingAction != null) 1f else 0f,
        animationSpec = GlassMotion.navShowHide(),
        label = "glassNavigationAction",
    )
    val presentedAction = rememberNavigationTrailingAction(trailingAction, actionProgress)
    Layout(
        modifier = modifier,
        content = {
            Box(propagateMinConstraints = true) { content() }
            if (presentedAction != null) {
                Box(
                    Modifier.focusProperties {
                        canFocus = trailingAction != null && interactionEnabled
                    }.then(
                        when {
                            // Keep geometry measured, but never place the fully hidden action.
                            !shown -> Modifier.clearAndSetSemantics { }
                                .layout { measurable, constraints ->
                                    val placeable = measurable.measure(constraints)
                                    layout(placeable.width, placeable.height) { }
                                }
                            trailingAction == null || !interactionEnabled -> Modifier.blockVisualOnlyInput()
                            else -> Modifier
                        },
                    ),
                ) { presentedAction() }
            }
        },
    ) { measurables, constraints ->
        measureLiquidNavigationGroup(measurables, constraints, actionProgress.value.coerceIn(0f, 1f), shadowOutsets)
    }
}

/** The Liquid measure policy for capsule + trailing action, including RTL placement. */
private fun MeasureScope.measureLiquidNavigationGroup(
    measurables: List<Measurable>,
    constraints: Constraints,
    fraction: Float,
    shadowOutsets: LayerOutsets,
): MeasureResult {
    val action = measurables.getOrNull(1)?.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val actionWidth = ((action?.width ?: 0) * fraction).toInt()
    val gap = if (action != null) {
        (GlassNavigationBarDefaults.ActionSpacing.toPx() * fraction).toInt().coerceIn(0, (constraints.maxWidth - actionWidth).coerceAtLeast(0))
    } else {
        0
    }
    val bar = measurables[0].measure(
        constraints.copy(
            minWidth = (constraints.minWidth - actionWidth - gap).coerceAtLeast(0),
            maxWidth = if (constraints.hasBoundedWidth) {
                (constraints.maxWidth - actionWidth - gap).coerceAtLeast(0)
            } else {
                constraints.maxWidth
            },
        ),
    )
    val groupWidth = bar.width + gap + actionWidth
    val width = constraints.constrainWidth(groupWidth)
    val height = constraints.constrainHeight(maxOf(bar.height, action?.height ?: 0))
    return layout(width, height) {
        val start = (width - groupWidth) / 2
        bar.placeRelative(start, (height - bar.height) / 2)
        if (action != null) {
            // #549: keep the action's full-size slot fixed while the capsule yields space.
            val fullGap = GlassNavigationBarDefaults.ActionSpacing.toPx().toInt()
                .coerceIn(0, (width - action.width).coerceAtLeast(0))
            val clearance = width - (start + bar.width) - action.width / 2f
            val reach = action.width / 2f + fullGap
            val progress = if (reach > 0f) (clearance / reach).coerceIn(0f, fraction) else fraction
            if (progress > 0f) {
                action.placeRelativeWithLayer(width - action.width, (height - action.height) / 2) {
                    outsets = shadowOutsets
                    transformOrigin = TransformOrigin.Center
                    scaleX = progress
                    scaleY = progress
                    alpha = progress
                    val blur = ((1f - progress) * GlassMotion.NAV_HIDE_BLUR_DP).dp.toPx()
                    renderEffect = if (blur > 0.5f) BlurEffect(blur, blur, TileMode.Decal) else null
                }
            }
        }
    }
}
