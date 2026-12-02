// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0
// Modified from upstream (2026): compact title, title padding, and unclipped action controls.

package com.chaners.guiyuan.ui.glass

import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtLeast
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.material.withUnderlayBlur
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShape

/** The local action-bar underlay is not exposed by the published Glass API. */
@Composable
@ReadOnlyComposable
internal fun actionBarUnderlayMaterial(): GlassMaterial =
    GlassMaterials.actionBarMask(MiuixTheme.colorScheme.background.luminance() < 0.5f)

/** The page-color fade palette, cached independently of the measured band height. */
private data class TopAppBarBandPalette(val color: Color) {
    val colors = opacities.map { color.copy(alpha = color.alpha * it) }

    companion object {
        const val MAX_ALPHA = 0.90f
        val stops = List(17) { it / 16f }
        private val opacities = stops.map { t ->
            val fade = t * t * t * (t * (t * 6f - 15f) + 10f)
            MAX_ALPHA * (1f - fade)
        }
    }
}

private class TopAppBarFixedFadeBrush(
    private val band: TopAppBarBandPalette,
    private val fadeHeight: Float,
) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val fadeStart = (size.height - fadeHeight).fastCoerceAtLeast(0f)
        return LinearGradientShader(
            from = Offset(0f, fadeStart),
            to = Offset(0f, fadeStart + fadeHeight.fastCoerceAtLeast(1f)),
            colors = band.colors,
            colorStops = TopAppBarBandPalette.stops,
        )
    }
}

internal data class GlassTopAppBarContext(
    val buttonBackdrop: Backdrop?,
    val material: GlassMaterial,
    val buttonUnderlayMaterial: GlassMaterial?,
    val floating: Boolean,
    val materialProgress: State<Float>,
    val keepMaterial: Boolean,
    val shape: GlassShape,
    val fill: Color,
    val stroke: EdgeStroke?,
    val onButtonBackdropConsumerChange: ((Int) -> Unit)? = null,
)

internal val LocalGlassTopAppBarContext = compositionLocalOf<GlassTopAppBarContext?> { null }

/** Title presentation is independent of background and interactive slot ownership. */
internal data class GlassTopBarTitle(
    val title: String,
    val largeTitle: String = title,
    val titleAlpha: () -> Float = { 1f },
    val compact: Boolean = false,
    val expandable: Boolean = true,
)

internal data class GlassTopBarScroll(
    val isContentScrolled: Boolean,
    val behavior: ScrollBehavior? = null,
)

internal data class GlassTopBarBand(
    val progressiveBlur: Boolean = false,
    val backdrop: Backdrop? = null,
    val overhang: Dp = GlassTopAppBarDefaults.BandOverhang,
)

internal data class GlassTopBarControls(
    val navigationIcon: @Composable () -> Unit = {},
    val actions: @Composable RowScope.() -> Unit = {},
    val unclippedNavigationIcon: Boolean = false,
    val unclippedActions: Boolean = false,
)

/** A glass top bar with explicit page-overlap state and native title layout. */
@Composable
internal fun GlassTopAppBar(
    title: GlassTopBarTitle,
    scroll: GlassTopBarScroll,
    band: GlassTopBarBand = GlassTopBarBand(),
    controls: GlassTopBarControls = GlassTopBarControls(),
    contentModifier: Modifier = Modifier,
) {
    val motion = rememberTopBarMotion(title, scroll)
    val backdrop = rememberTopBarBackdrop(band)
    val context = rememberTopBarContext(backdrop, motion)
    val geometry = remember { TopBarSlotGeometry() }

    Box(modifier = Modifier.onGloballyPositioned { geometry.barOrigin = it.positionInRoot() }) {
        if (backdrop.progressiveBackdrop != null && backdrop.rawBackdrop != null) {
            ProgressiveTopBarBand(band, scroll, motion, backdrop)
        } else {
            FixedTopBarBand(band.overhang, motion.bandProgress)
        }
        CompositionLocalProvider(LocalGlassTopAppBarContext provides context) {
            TopBarForeground(title, scroll, controls, contentModifier, geometry)
        }
    }
}

private data class TopBarMotion(
    val contentScrolled: Boolean,
    val maskProgress: State<Float>,
    val useCollapseProgress: Boolean,
    val bandProgress: () -> Float,
    val materialProgress: State<Float>,
    val keepMaterial: Boolean,
)

@Composable
private fun rememberTopBarMotion(title: GlassTopBarTitle, scroll: GlassTopBarScroll): TopBarMotion {
    val isContentScrolled = scroll.isContentScrolled
    val scrollBehavior = scroll.behavior
    val compact = title.compact
    val expandable = title.expandable
    val contentScrolled by remember(isContentScrolled, scrollBehavior) {
        derivedStateOf {
            isContentScrolled || (scrollBehavior?.state?.overscrollOffset ?: 0f) < -1f
        }
    }
    val transition = updateTransition(contentScrolled, label = "glassTopBarFloat")
    // SmallTopAppBar pins the height range to zero; fixed titles use the upstream overlap fade.
    val maskProgress = transition.animateFloat(
        transitionSpec = { tween(durationMillis = 100, easing = LinearEasing) },
        label = "glassTopBarMask",
    ) { if (it) 1f else 0f }
    val useCollapseProgress = !compact && expandable && scrollBehavior != null
    val bandProgress: () -> Float = remember(useCollapseProgress, scrollBehavior, maskProgress) {
        if (useCollapseProgress) {
            { scrollBehavior?.state?.collapsedFraction?.fastCoerceIn(0f, 1f) ?: 0f }
        } else {
            { maskProgress.value }
        }
    }
    val materialProgress = transition.animateFloat(
        transitionSpec = { GlassMotion.topBarButtonFloat() },
        label = "glassTopBarMaterial",
    ) { if (it) 1f else 0f }
    val keepMaterial by remember(contentScrolled, materialProgress) {
        derivedStateOf { contentScrolled || materialProgress.value > 0f }
    }
    return TopBarMotion(contentScrolled, maskProgress, useCollapseProgress, bandProgress, materialProgress, keepMaterial)
}

private data class TopBarBackdrop(
    val rawBackdrop: Backdrop?,
    val progressiveBackdrop: LayerBackdrop?,
    val underlayMaterial: GlassMaterial?,
    val hasButtonBackdropConsumers: Boolean,
    val onButtonBackdropConsumerChange: ((Int) -> Unit)?,
    val onBackgroundCoordinates: (LayoutCoordinates) -> Unit,
)

@Composable
private fun rememberTopBarBackdrop(band: GlassTopBarBand): TopBarBackdrop {
    val backdrop = band.backdrop
    val progressiveBlur = band.progressiveBlur
    val rawBackdrop = backdrop?.takeIf { isRuntimeShaderSupported() }
    val underlayMaterial = actionBarUnderlayMaterial().takeIf { rawBackdrop != null }
    var backgroundCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var buttonBackdropConsumers by remember { mutableIntStateOf(0) }
    val hasButtonBackdropConsumers = buttonBackdropConsumers > 0
    val onButtonBackdropConsumerChange: (Int) -> Unit = remember {
        { delta -> buttonBackdropConsumers = (buttonBackdropConsumers + delta).fastCoerceAtLeast(0) }
    }
    val progressiveBackdrop = if (progressiveBlur && rawBackdrop != null) {
        rememberLayerBackdrop(
            onDrawUnderlay = {
                val coordinates = backgroundCoordinates?.takeIf { it.isAttached }
                with(rawBackdrop) { drawBackdrop(this@rememberLayerBackdrop, coordinates) }
            },
        )
    } else {
        null
    }
    val onBackgroundCoordinates: (LayoutCoordinates) -> Unit = remember {
        { backgroundCoordinates = it }
    }
    return TopBarBackdrop(
        rawBackdrop = rawBackdrop,
        progressiveBackdrop = progressiveBackdrop,
        underlayMaterial = underlayMaterial,
        hasButtonBackdropConsumers = hasButtonBackdropConsumers,
        onButtonBackdropConsumerChange = onButtonBackdropConsumerChange.takeIf { progressiveBackdrop != null },
        onBackgroundCoordinates = onBackgroundCoordinates,
    )
}

@Composable
private fun rememberTopBarContext(backdrop: TopBarBackdrop, motion: TopBarMotion): GlassTopAppBarContext {
    val material = GlassTopAppBarDefaults.buttonMaterial()
    val buttonSize = GlassTopAppBarDefaults.ButtonSize
    val buttonShape = remember(buttonSize) { GlassShape(buttonSize / 2) }
    val fill = GlassTopAppBarDefaults.buttonFill()
    val stroke = GlassTopAppBarDefaults.buttonStroke()
    val (contentScrolled, _, _, _, materialProgress, keepMaterial) = motion
    val progressiveBackdrop = backdrop.progressiveBackdrop
    val underlayMaterial = backdrop.underlayMaterial
    val rawBackdrop = backdrop.rawBackdrop
    val buttonUnderlay = underlayMaterial.takeIf { progressiveBackdrop == null }
    val resolvedMaterial = remember(material, buttonUnderlay) { material.withUnderlayBlur(buttonUnderlay) }
    val buttonBackdrop = progressiveBackdrop ?: rawBackdrop

    val consumerChangeCallback = backdrop.onButtonBackdropConsumerChange
    return remember(
        buttonBackdrop,
        resolvedMaterial,
        buttonUnderlay,
        contentScrolled,
        materialProgress,
        keepMaterial,
        buttonShape,
        fill,
        stroke,
        consumerChangeCallback,
    ) {
        GlassTopAppBarContext(
            buttonBackdrop = buttonBackdrop,
            material = resolvedMaterial,
            buttonUnderlayMaterial = buttonUnderlay,
            floating = contentScrolled,
            materialProgress = materialProgress,
            keepMaterial = keepMaterial,
            shape = buttonShape,
            fill = fill,
            stroke = stroke,
            onButtonBackdropConsumerChange = consumerChangeCallback,
        )
    }
}

@Composable
private fun BoxScope.ProgressiveTopBarBand(
    band: GlassTopBarBand,
    scroll: GlassTopBarScroll,
    motion: TopBarMotion,
    backdrop: TopBarBackdrop,
) {
    val rawBackdrop = requireNotNull(backdrop.rawBackdrop)
    val progressiveBackdrop = requireNotNull(backdrop.progressiveBackdrop)
    val bandProgress = motion.bandProgress
    val useCollapseProgress = motion.useCollapseProgress
    val scrollBehavior = scroll.behavior
    val maskProgress = motion.maskProgress
    val keepMaterial = motion.keepMaterial
    val hasButtonBackdropConsumers = backdrop.hasButtonBackdropConsumers
    val topInsets = WindowInsets.systemBars
    val surfaceColor = MiuixTheme.colorScheme.surface
    val gradient = remember { ProgressiveBlur.Top.copy(curve = 0.6f) }
    val scrimBrush = remember(surfaceColor) {
        Brush.verticalGradient(
            0f to surfaceColor.copy(alpha = 0.56f),
            0.25f to surfaceColor.copy(alpha = 0.48f),
            0.5f to surfaceColor.copy(alpha = 0.34f),
            0.75f to surfaceColor.copy(alpha = 0.16f),
            0.9f to surfaceColor.copy(alpha = 0.05f),
            1f to Color.Transparent,
        )
    }
    val bandActive by remember(useCollapseProgress, scrollBehavior, maskProgress) {
        derivedStateOf {
            bandProgress() > 0.001f
        }
    }
    val backdropCaptureModifier = if (hasButtonBackdropConsumers && (keepMaterial || bandActive)) {
        Modifier
            .onGloballyPositioned(backdrop.onBackgroundCoordinates)
            .layerBackdrop(progressiveBackdrop)
    } else {
        Modifier
    }
    Box(
        modifier = Modifier
            .matchParentSize()
            .progressiveBandLayout(topInsets, useCollapseProgress, scrollBehavior, band.overhang)
            .then(backdropCaptureModifier)
            .graphicsLayer {
                this.alpha = bandProgress()
            }
            .progressiveTextureBlur(
                backdrop = rawBackdrop,
                shape = RectangleShape,
                gradient = gradient,
                blurRadius = GlassTopAppBarDefaults.ProgressiveBlurRadius.value,
                enabled = bandActive,
            )
            .drawWithContent {
                drawContent()
                if (bandActive) {
                    drawRect(brush = scrimBrush)
                }
            },
    )
}

private fun Modifier.progressiveBandLayout(
    topInsets: WindowInsets,
    useCollapseProgress: Boolean,
    scrollBehavior: ScrollBehavior?,
    bandOverhang: Dp,
): Modifier =
    layout { measurable, constraints ->
        // Track the actual native title layout, including compact and bottom-content rows.
        // The upstream blur band uses the measured height plus its gradient overhang.
        val fallbackCoveredHeight = maxOf(
            constraints.maxHeight.toFloat(),
            topInsets.getTop(this) + TopAppBarDefaults.CollapsedHeight.toPx(),
        )
        val state = if (useCollapseProgress) scrollBehavior?.state else null
        val coveredHeight = topBarCoveredHeight(
            measuredHeight = constraints.maxHeight.toFloat(),
            fallbackHeight = fallbackCoveredHeight,
            collapsedHeight = TopAppBarDefaults.CollapsedHeight.toPx(),
            offsetLimit = state?.heightOffsetLimit,
            offset = { state?.heightOffset ?: 0f },
        )
        val height = (coveredHeight + bandOverhang.toPx().fastCoerceAtLeast(0f)).fastRoundToInt()
        val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.placeRelative(0, 0) }
    }

@Composable
private fun BoxScope.FixedTopBarBand(bandOverhang: Dp, bandProgress: () -> Float) {
    val bandPalette = MiuixTheme.colorScheme.surface.let { surface ->
        remember(surface) { TopAppBarBandPalette(surface) }
    }
    val bandDensity = LocalDensity.current
    val overhangPx = with(bandDensity) { bandOverhang.roundToPx().fastCoerceAtLeast(0).toFloat() }
    val fadeHeight = overhangPx + with(bandDensity) { 36.dp.toPx() }
    val fadeBrush = remember(bandPalette, fadeHeight) {
        TopAppBarFixedFadeBrush(bandPalette, fadeHeight)
    }
    Box(
        modifier = Modifier
            .matchParentSize()
            .layout { measurable, constraints ->
                val bandHeight = constraints.maxHeight + overhangPx.roundToInt()
                val placeable = measurable.measure(constraints.copy(minHeight = bandHeight, maxHeight = bandHeight))
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.placeRelative(0, 0) }
            }
            .graphicsLayer {
                this.alpha = bandProgress()
                transformOrigin = TransformOrigin(0.5f, 0f)
                scaleY = 1f
            }
            .drawBehind { drawRect(brush = fadeBrush) },
    )
}

private class TopBarSlotGeometry {
    var barOrigin by mutableStateOf(Offset.Zero)
    var navigationBounds by mutableStateOf<Rect?>(null)
    var actionBounds by mutableStateOf<Rect?>(null)
    var navigationSize by mutableStateOf(IntSize.Zero)
    var actionSize by mutableStateOf(IntSize.Zero)
}

@Composable
private fun TopBarForeground(
    title: GlassTopBarTitle,
    scroll: GlassTopBarScroll,
    controls: GlassTopBarControls,
    contentModifier: Modifier,
    geometry: TopBarSlotGeometry,
) {
    val (navigationIcon, actions, unclippedNavigationIcon, unclippedActions) = controls
    // The native title clips only title layers, but compact mode
    // still delegates to SmallTopAppBar, which clips protruding glass controls.
    val overlayNavigation = unclippedNavigationIcon && title.compact
    val overlayActions = unclippedActions && title.compact
    // The published/native API keeps its legacy clip; PR423 provides native title blur.
    UiNativeTitleBar(
        title = title.title,
        modifier = contentModifier,
        largeTitle = title.largeTitle,
        titleAlpha = title.titleAlpha,
        compact = title.compact,
        expandable = title.expandable,
        scrollBehavior = scroll.behavior,
        navigationIcon = {
            if (overlayNavigation) {
                TopBarSlotPlaceholder(geometry.navigationSize) { geometry.navigationBounds = it.boundsInRoot() }
            } else {
                navigationIcon()
            }
        },
        actions = {
            if (overlayActions) {
                TopBarSlotPlaceholder(geometry.actionSize) { geometry.actionBounds = it.boundsInRoot() }
            } else {
                actions()
            }
        },
    )
    TopBarOverlayControls(geometry, controls, overlayNavigation, overlayActions)
}

@Composable
private fun TopBarSlotPlaceholder(size: IntSize, onPositioned: (LayoutCoordinates) -> Unit) {
    val density = LocalDensity.current
    val buttonSize = GlassTopAppBarDefaults.ButtonSize
    val width = if (size.width > 0) with(density) { size.width.toDp() } else buttonSize
    val height = if (size.height > 0) with(density) { size.height.toDp() } else buttonSize
    Box(Modifier.width(width).height(height).onGloballyPositioned(onPositioned))
}

@Composable
private fun TopBarOverlayControls(
    geometry: TopBarSlotGeometry,
    controls: GlassTopBarControls,
    overlayNavigation: Boolean,
    overlayActions: Boolean,
) {
    // Published TopAppBar clips its whole layout. Retain native slot measurement,
    // but draw each interactive glass button once above that outdated clip.
    geometry.navigationBounds?.takeIf { overlayNavigation }?.let { bounds ->
        Box(Modifier.onSizeChanged { geometry.navigationSize = it }.absoluteOffset {
            IntOffset(
                (bounds.left - geometry.barOrigin.x).roundToInt(),
                (bounds.top - geometry.barOrigin.y).roundToInt(),
            )
        }) {
            controls.navigationIcon()
        }
    }
    geometry.actionBounds?.takeIf { overlayActions }?.let { bounds ->
        Row(Modifier.onSizeChanged { geometry.actionSize = it }.absoluteOffset {
            IntOffset(
                (bounds.left - geometry.barOrigin.x).roundToInt(),
                (bounds.top - geometry.barOrigin.y).roundToInt(),
            )
        }) {
            controls.actions(this)
        }
    }
}

/** Measured native title coverage; a provisional collapse limit must not shrink the band. */
internal inline fun topBarCoveredHeight(
    measuredHeight: Float,
    fallbackHeight: Float,
    collapsedHeight: Float,
    offsetLimit: Float?,
    offset: () -> Float,
): Float {
    if (offsetLimit == null || !(offsetLimit <= 0f && offsetLimit >= -measuredHeight)) return fallbackHeight
    val current = offset()
    val bounded = if (current.isNaN()) 0f else current.fastCoerceIn(offsetLimit, 0f)
    return (measuredHeight + offsetLimit - bounded).fastCoerceAtLeast(collapsedHeight)
}
