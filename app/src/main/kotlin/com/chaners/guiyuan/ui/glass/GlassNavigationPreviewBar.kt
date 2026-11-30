// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0
// Preview-only adaptation: MIUIX has no noninteractive placeholder-label slot.

package com.chaners.guiyuan.ui.glass

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastRoundToInt
import com.chaners.guiyuan.ui.HubBottomBarSpacing
import top.yukonga.miuix.kmp.basic.BadgedBox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Static, input-free navigation preview; live bars use the published MIUIX GlassNavigationBar. */
@Composable
internal fun GlassNavigationPreviewBar(
    items: List<GlassNavigationItem>,
    selectedIndex: Int,
    backdrop: Backdrop,
    previewEntranceModifier: Modifier = Modifier,
    previewLabel: @Composable (Boolean) -> Unit,
) {
    if (items.isEmpty()) return
    val index = selectedIndex.coerceIn(0, items.lastIndex)
    val density = LocalDensity.current
    val navBars = WindowInsets.navigationBars
    val captionBar = WindowInsets.captionBar
    val navigationBarBottom = with(density) { navBars.getBottom(this).toDp() }
    val captionBarBottom = with(density) { captionBar.getBottom(this).toDp() }
    val animatedCaptionBarHeight by animateDpAsState(
        targetValue = captionBarBottom.coerceAtLeast(0.dp),
        animationSpec = tween(durationMillis = 300),
        label = "glassPreviewCaptionBarHeight",
    )
    val systemBottom = maxOf(navigationBarBottom, animatedCaptionBarHeight)
    val bottomPadding = when {
        systemBottom <= 16.dp -> 20.dp
        systemBottom >= 28.dp -> systemBottom
        else -> 12.dp + systemBottom
    }
    val cutout = WindowInsets.displayCutout
    val horizontalInsets = remember(cutout, navBars) {
        cutout.union(navBars).only(WindowInsetsSides.Horizontal)
    }
    GlassNavigationBarLayout(
        modifier = Modifier
            .windowInsetsPadding(horizontalInsets)
            .padding(horizontal = HubBottomBarSpacing.horizontal)
            .fillMaxWidth()
            .padding(bottom = bottomPadding),
    ) {
        PreviewGlassPanel(backdrop, items, index, previewEntranceModifier, previewLabel)
    }
}

/** The noninteractive panel retains upstream Glass dimensions and material without live gestures. */
@Composable
private fun PreviewGlassPanel(
    backdrop: Backdrop,
    items: List<GlassNavigationItem>,
    selectedIndex: Int,
    entrance: Modifier,
    previewLabel: @Composable (Boolean) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = GlassNavigationBarDefaults.Height)
            .then(entrance)
            .glassPanel(
                backdrop = backdrop,
                shape = GlassShape(CornerSize(50), CornerSize(50), CornerSize(50), CornerSize(50)),
                style = GlassDefaults.Style,
                alpha = 1f,
                material = GlassNavigationBarDefaults.material(),
                stroke = GlassNavigationBarDefaults.stroke(),
                shadow = GlassShadows.Float,
                shading = false,
            )
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        PreviewNavigationIndicator(selectedIndex = selectedIndex, destinationCount = items.size)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = GlassNavigationBarDefaults.ContentPaddingHorizontal),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { position, item ->
                PreviewNavigationDestination(
                    item = item,
                    selected = position == selectedIndex,
                    previewLabel = previewLabel,
                )
            }
        }
    }
}

/** The stationary indicator uses the same upstream fill and slot bounds as a settled bar. */
@Composable
private fun BoxScope.PreviewNavigationIndicator(
    selectedIndex: Int,
    destinationCount: Int,
) {
    val height = GlassNavigationBarDefaults.Height
    GlassNavigationIndicator(
        pressed = false,
        height = height - GlassNavigationBarDefaults.IndicatorPaddingVertical * 2,
        appearance = GlassIndicatorAppearance(
            color = GlassNavigationBarDefaults.indicatorColor(),
            pressedColor = GlassNavigationBarDefaults.indicatorPressedColor(),
        ),
        modifier = Modifier
            .matchParentSize()
            .padding(vertical = GlassNavigationBarDefaults.IndicatorPaddingVertical)
            .layout { measurable, constraints ->
                val inset = GlassNavigationBarDefaults.ContentPaddingHorizontal.toPx()
                val overhang = GlassNavigationBarDefaults.IndicatorOverhang.toPx()
                val slotWidth = ((constraints.maxWidth - inset * 2f) / destinationCount).coerceAtLeast(0f)
                val bounds = navigationIndicatorBounds(
                    inset - overhang + selectedIndex * slotWidth,
                    inset + overhang + (selectedIndex + 1) * slotWidth,
                    constraints.maxWidth.toFloat(),
                    inset - overhang,
                )
                val start = bounds.x.fastRoundToInt()
                val width = (bounds.y.fastRoundToInt() - start).coerceAtLeast(0)
                val placeable = measurable.measure(
                    constraints.copy(minWidth = width, maxWidth = width),
                )
                layout(constraints.maxWidth, placeable.height) {
                    placeable.placeRelative(IntOffset(start, 0))
                }
            },
    )
}

/** The settings mini-preview deliberately renders placeholder bars, not live tab text or taps. */
@Composable
private fun RowScope.PreviewNavigationDestination(
    item: GlassNavigationItem,
    selected: Boolean,
    previewLabel: @Composable (Boolean) -> Unit,
) {
    val color = if (selected) {
        if (MiuixTheme.isDynamicColor) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onBackground
    } else {
        MiuixTheme.colorScheme.onBackground
    }
    Box(
        modifier = Modifier
            .weight(1f)
            .heightIn(min = GlassNavigationBarDefaults.Height)
            .padding(
                horizontal = GlassNavigationBarDefaults.IndicatorOverhang,
                vertical = GlassNavigationBarDefaults.ContentPaddingVertical,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(GlassNavigationBarDefaults.LabelSpacing),
        ) {
            BadgedBox(badge = { item.badge?.invoke() }) {
                Icon(
                    painter = rememberVectorPainter(item.icon),
                    tint = ColorProducer { color },
                    contentDescription = null,
                    modifier = Modifier.size(GlassNavigationBarDefaults.IconSize),
                )
            }
            if (item.label != null) {
                Box(
                    modifier = Modifier.heightIn(min = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    previewLabel(selected)
                }
            }
        }
    }
}
