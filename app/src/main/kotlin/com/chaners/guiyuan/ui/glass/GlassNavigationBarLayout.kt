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
import androidx.compose.ui.graphics.graphicsLayer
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
 * Lays out a glass navigation capsule and an independent trailing action.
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
internal fun GlassNavigationBarLayout(
    modifier: Modifier = Modifier,
    trailingAction: (@Composable () -> Unit)? = null,
    interactionEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val shadowOutsets = remember(density) { with(density) { popupShadowOutsets(GlassShadows.Regular) } }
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
                    }.graphicsLayer {
                        // Preserve the icon button shadow outside the offscreen alpha layer.
                        outsets = shadowOutsets
                        val fraction = actionProgress.value.coerceIn(0f, 1f)
                        scaleX = fraction
                        scaleY = fraction
                        alpha = fraction
                    }.then(
                        when {
                            trailingAction == null -> Modifier.blockVisualOnlyInput()
                            // Mirror upstream GlassNavigationBar: keep the action measured
                            // to preserve geometry, but do not place it or expose semantics
                            // after the group's hide spring has completed.
                            !interactionEnabled -> Modifier.clearAndSetSemantics { }
                                .layout { measurable, constraints ->
                                    val placeable = measurable.measure(constraints)
                                    layout(placeable.width, placeable.height) { }
                                }
                            else -> Modifier
                        },
                    ),
                ) { presentedAction() }
            }
        },
    ) { measurables, constraints ->
        measureGlassNavigationGroup(measurables, constraints, actionProgress.value.coerceIn(0f, 1f))
    }
}

/** The single native measure policy for capsule + trailing action, including RTL placement. */
private fun MeasureScope.measureGlassNavigationGroup(
    measurables: List<Measurable>,
    constraints: Constraints,
    fraction: Float,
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
        action?.placeRelative(start + bar.width + gap + (actionWidth - action.width) / 2, (height - action.height) / 2)
    }
}
