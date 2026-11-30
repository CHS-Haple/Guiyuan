package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chaners.guiyuan.settings.LiquidMode
import com.chaners.guiyuan.settings.Appearance
import com.chaners.guiyuan.settings.NavContent
import com.chaners.guiyuan.settings.NavStyle
import com.chaners.guiyuan.ui.rememberMainNavItems
import com.chaners.guiyuan.ui.components.NavContentItem
import com.chaners.guiyuan.ui.components.floatingNavBlur
import com.chaners.guiyuan.ui.components.liquid.LiquidNavBar
import com.chaners.guiyuan.ui.components.liquid.LiquidNavEntranceState
import com.chaners.guiyuan.ui.components.liquid.liquidNavEntrance
import com.chaners.guiyuan.ui.components.liquid.LiquidNavEntry
import com.chaners.guiyuan.ui.HubBottomBarSpacing
import com.chaners.guiyuan.ui.components.liquid.liquidNavBottomPadding
import com.chaners.guiyuan.ui.components.liquid.rememberLiquidNavBackdrop
import com.chaners.guiyuan.ui.components.requiresTextureBackdrop
import com.chaners.guiyuan.ui.glass.GlassNavigationPreviewBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarDefaults
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val MiniNavigationViewportHeight = 76.dp

@Composable
internal fun MiniNavigationPreview(
    appearance: Appearance,
    dark: Boolean,
) {
    val shaderSupported = isRuntimeShaderSupported()
    val presentation = rememberMiniNavigationPresentation(appearance, shaderSupported)
    val displayed = presentation.displayedAppearance(appearance)
    val glassNavigation = displayed.navEnabled && displayed.navStyle == NavStyle.Glass
    val surfaceColor = MiuixTheme.colorScheme.surface
    val miuixBackdrop = rememberMiniMiuixBackdrop(displayed, shaderSupported, surfaceColor)
    val liquidBackdrop = rememberMiniLiquidBackdrop(displayed, shaderSupported, surfaceColor)
    val liquidBottomSpace =
        if (liquidBackdrop != null) {
            liquidNavBottomPadding()
        } else {
            0.dp
        }
    val standardNav = !displayed.navEnabled || (glassNavigation && miuixBackdrop == null)
    val entrance = presentation.entranceModifier(shaderSupported)

    if (glassNavigation && miuixBackdrop != null) {
        MiniGlassNavigationPreview(displayed.navContent, miuixBackdrop, entrance)
        return
    }

    MiniPreviewFrame(
        miuixBackdrop = miuixBackdrop,
        liquidBackdrop = liquidBackdrop,
        bottomPadding = liquidBottomSpace,
    ) {
        when {
            standardNav -> MiniStandardNavigationPreview(displayed.navContent, glassNavigation)
            liquidBackdrop != null -> MiniLiquidNavigationPreview(displayed.navContent, displayed.liquidMode, dark, liquidBackdrop, entrance)
            else -> MiniFloatingNavigationPreview(displayed.navContent, miuixBackdrop)
        }
    }
}


/** Keep each material's backdrop allocation scoped to its own capability and visibility. */
@Composable
private fun rememberMiniMiuixBackdrop(
    appearance: Appearance,
    shaderSupported: Boolean,
    surfaceColor: Color,
): LayerBackdrop? =
    if (appearance.navEnabled && appearance.navStyle.requiresTextureBackdrop && shaderSupported) {
        rememberLayerBackdrop(onDrawUnderlay = { drawRect(surfaceColor) })
    } else {
        null
    }

@Composable
private fun rememberMiniLiquidBackdrop(
    appearance: Appearance,
    shaderSupported: Boolean,
    surfaceColor: Color,
): LayerBackdrop? =
    if (appearance.navEnabled && appearance.navStyle == NavStyle.Liquid && shaderSupported) {
        rememberLiquidNavBackdrop(surfaceColor)
    } else {
        null
    }

/** The preview holds its outgoing visual until the native Glass hide spring settles. */
private class MiniNavigationPresentation(
    val style: NavStyle,
    val enabled: Boolean,
    val entrance: LiquidNavEntranceState = LiquidNavEntranceState(initiallyVisible = false),
) {
    fun matches(appearance: Appearance): Boolean =
        style == appearance.navStyle && enabled == appearance.navEnabled

    fun displayedAppearance(appearance: Appearance): Appearance =
        if (matches(appearance)) appearance else appearance.copy(navStyle = style, navEnabled = enabled)

    fun usesGlassMotion(shaderSupported: Boolean): Boolean = shaderSupported && enabled &&
        (style == NavStyle.Glass || style == NavStyle.Liquid)

    fun entranceModifier(shaderSupported: Boolean): Modifier =
        if (usesGlassMotion(shaderSupported)) Modifier.liquidNavEntrance(entrance) else Modifier
}

/** Single animation writer for entrance, style-switch exit, and interruption recovery. */
@Composable
private fun rememberMiniNavigationPresentation(
    appearance: Appearance,
    shaderSupported: Boolean,
): MiniNavigationPresentation {
    val lifecycleOwner = LocalLifecycleOwner.current
    var presented by remember {
        mutableStateOf(MiniNavigationPresentation(appearance.navStyle, appearance.navEnabled))
    }
    LaunchedEffect(appearance.navStyle, appearance.navEnabled, shaderSupported, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Start when the route reaches the foreground, not after its spring fully
            // settles. The visit key prevents reuse after an interrupted pop/push.
            val previous = presented
            if (!previous.matches(appearance)) {
                if (previous.usesGlassMotion(shaderSupported)) previous.entrance.exit()
                presented = MiniNavigationPresentation(appearance.navStyle, appearance.navEnabled)
                // Allow the replacement material to mount before its entrance starts.
                withFrameNanos { }
            }
            if (presented.usesGlassMotion(shaderSupported)) presented.entrance.enter()
        }
    }
    return presented
}

@Composable
private fun MiniGlassNavigationPreview(
    content: NavContent,
    miuixBackdrop: LayerBackdrop,
    entrance: Modifier,
) {
    // The glass bar can grow for captions. Let the preview measure its actual
    // height and keep its shadow inside the preview surface.
    Box(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .layerBackdrop(miuixBackdrop),
        ) {
            MiniPreviewBackdropContent()
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            Spacer(modifier = Modifier.height(20.dp))
            GlassNavigationPreviewBar(
                items = rememberMainNavItems().map { item ->
                    GlassNavigationItem(item.icon, item.label.takeIf { content == NavContent.IconAndText })
                },
                selectedIndex = 2,
                backdrop = miuixBackdrop,
                previewLabel = { selected -> MiniNavLabelBar(selected) },
                modifier = Modifier.padding(horizontal = HubBottomBarSpacing.horizontal),
                previewEntranceModifier = entrance,
            )
        }
    }
}

@Composable
private fun MiniPreviewFrame(
    miuixBackdrop: LayerBackdrop?,
    liquidBackdrop: LayerBackdrop?,
    bottomPadding: Dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .then(
                        if (miuixBackdrop != null) {
                            Modifier.layerBackdrop(miuixBackdrop)
                        } else {
                            Modifier
                        },
                    )
                    .then(
                        if (liquidBackdrop != null) {
                            Modifier.layerBackdrop(liquidBackdrop)
                        } else {
                            Modifier
                        },
                    ),
        ) {
            MiniPreviewBackdropContent()
        }
        MiniNavViewport(bottomPadding = bottomPadding) {
            content()
        }
    }
}

@Composable
private fun MiniLiquidNavigationPreview(
    content: NavContent,
    liquidMode: LiquidMode,
    dark: Boolean,
    liquidBackdrop: LayerBackdrop,
    entrance: Modifier,
) {
    val items = rememberMainNavItems()
    LiquidNavBar(
        selectedIndex = { 2 },
        onSelected = {},
        backdrop = liquidBackdrop,
        tabsCount = items.size,
        dark = dark,
        mode = liquidMode,
        interactive = false,
        modifier = Modifier.padding(horizontal = HubBottomBarSpacing.horizontal).then(entrance),
    ) {
        items.forEachIndexed { index, item ->
            LiquidNavEntry(
                contentMode = content,
                selected = index == 2,
                onClick = null,
                item = item,
                previewLabel = { MiniNavLabelBar(index == 2) },
            )
        }
    }
}

@Composable
private fun MiniFloatingNavigationPreview(
    content: NavContent,
    miuixBackdrop: LayerBackdrop?,
) {
    val floatingModifier =
        if (miuixBackdrop != null) {
            Modifier.floatingNavBlur(
                backdrop = miuixBackdrop,
            )
        } else {
            Modifier
        }
    FloatingNavigationBar(
        modifier = floatingModifier.clearAndSetSemantics {},
        color =
            if (miuixBackdrop != null) {
                Color.Transparent
            } else {
                MiuixTheme.colorScheme.surfaceContainer
            },
        defaultWindowInsetsPadding = true,
    ) {
        rememberMainNavItems().forEachIndexed { index, item ->
            NavContentItem(
                content = content,
                selected = index == 2,
                onClick = null,
                item = item,
                previewLabel = { MiniNavLabelBar(index == 2) },
            )
        }
    }
}

@Composable
private fun MiniStandardNavigationPreview(content: NavContent, glassNavigation: Boolean) {
    val showLabel = !glassNavigation || content == NavContent.IconAndText
    NavigationBar(
        color = MiuixTheme.colorScheme.surface,
        showDivider = true,
        defaultWindowInsetsPadding = false,
    ) {
        rememberMainNavItems().forEachIndexed { index, item ->
            MiniStandardNavigationItem(selected = index == 2, icon = item.icon, showLabel = showLabel)
        }
    }
}


@Composable
private fun MiniNavViewport(
    bottomPadding: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = content,
    ) { measurables, constraints ->
        // Measure the native component's own bottom inset; do not approximate its margin.
        val placeable =
            measurables.single().measure(
                constraints.copy(
                    minHeight = 0,
                    maxHeight = Constraints.Infinity,
                ),
            )
        val bottomPx = bottomPadding.roundToPx()
        val minHeightPx = (MiniNavigationViewportHeight + bottomPadding).roundToPx()
        val viewportHeight = maxOf(minHeightPx, placeable.height + bottomPx)
        layout(constraints.maxWidth, viewportHeight) {
            placeable.placeRelative(
                x = ((constraints.maxWidth - placeable.width) / 2).coerceAtLeast(0),
                y = (viewportHeight - placeable.height - bottomPx).coerceAtLeast(0),
            )
        }
    }
}

@Composable
private fun MiniNavLabelBar(selected: Boolean) {
    MiniTextBar(
        width = if (selected) 30.dp else 26.dp,
        role = MiniTextRole.Body2,
    )
}

@Composable
private fun RowScope.MiniStandardNavigationItem(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    showLabel: Boolean,
) {
    val contentColor =
        MiuixTheme.colorScheme.onSurface.copy(
            alpha = if (selected) 1f else 0.4f,
        )

    Column(
        modifier =
            Modifier
                .height(NavigationBarDefaults.ItemHeight)
                .weight(1f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (showLabel) Arrangement.Top else Arrangement.Center,
    ) {
        if (showLabel) Spacer(modifier = Modifier.height(NavigationBarDefaults.IconTopPadding))
        Icon(
            modifier = Modifier.size(NavigationBarDefaults.IconSize),
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
        )
        if (showLabel) {
            Spacer(modifier = Modifier.height(3.dp))
            MiniNavLabelBar(selected)
        }
    }
}

@Composable
private fun MiniPreviewBackdropContent() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MiuixTheme.colorScheme.surface,
    ) {}
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        MiniTextBar(width = 92.dp, role = MiniTextRole.Body1)
        MiniTextBar(width = 58.dp, role = MiniTextRole.Body2)
    }
}
