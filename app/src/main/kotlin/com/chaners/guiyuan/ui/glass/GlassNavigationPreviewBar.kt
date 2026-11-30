// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0
// Preview-only adaptation: MIUIX has no noninteractive placeholder-label slot.

package com.chaners.guiyuan.ui.glass

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
    modifier: Modifier = Modifier,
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
    val height = GlassNavigationBarDefaults.Height
    val contentInset = GlassNavigationBarDefaults.ContentPaddingHorizontal
    val overhang = GlassNavigationBarDefaults.IndicatorOverhang
    val selectedColor = if (MiuixTheme.isDynamicColor) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onBackground
    val unselectedColor = MiuixTheme.colorScheme.onBackground

    GlassNavigationBarLayout(
        modifier = Modifier
            .windowInsetsPadding(horizontalInsets)
            .then(modifier)
            .fillMaxWidth()
            .padding(bottom = bottomPadding),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = height)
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
                        val inset = contentInset.toPx()
                        val overhangPx = overhang.toPx()
                        val slotWidth = ((constraints.maxWidth - inset * 2f) / items.size).coerceAtLeast(0f)
                        val bounds = navigationIndicatorBounds(
                            inset - overhangPx + index * slotWidth,
                            inset + overhangPx + (index + 1) * slotWidth,
                            constraints.maxWidth.toFloat(),
                            inset - overhangPx,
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = contentInset),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { position, item ->
                    val color = if (position == index) selectedColor else unselectedColor
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = height)
                            .padding(
                                horizontal = overhang,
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
                                    previewLabel(position == index)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
