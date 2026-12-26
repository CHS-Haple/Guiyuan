// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

@file:Suppress("ktlint:compose:multiple-emitters-check")

package com.chaners.guiyuan.ui.glass

import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.squircle.rememberSquircleShape
import top.yukonga.miuix.kmp.glass.GlassPopupFrame

import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glass
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.GlassPopupVisuals

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.verticalScrollBar
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.material.drawEdgeStroke
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import androidx.compose.ui.util.fastRoundToInt
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadow
import top.yukonga.miuix.kmp.material.GlassShadows
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import top.yukonga.miuix.kmp.glass.glassShadow
import top.yukonga.miuix.kmp.window.LocalWindowComponentFrame

/** Final popup bounds and vertical anchor alignment. */
@Immutable
class GlassPopupPlacement internal constructor(
    val rect: Rect,
    /** Whether the panel aligns to the anchor's top rather than its bottom. */
    val alignTop: Boolean,
)

/**
 * Aligns the popup horizontally to the anchor and clamps it to the window's safe margins.
 * Opens upward when there is insufficient space below and more space above.
 * All bounds, sizes and margins use window coordinates and pixel units.
 */
internal fun placeGlassPopup(
    anchor: Rect,
    size: Size,
    margin: Float,
    window: Rect,
    direction: LayoutDirection,
    horizontalAlignment: Alignment.Horizontal = Alignment.End,
): GlassPopupPlacement {
    val alignedLeft = when (horizontalAlignment) {
        Alignment.Start -> if (direction == LayoutDirection.Ltr) anchor.left else anchor.right - size.width
        Alignment.CenterHorizontally -> (anchor.left + anchor.right - size.width) * 0.5f
        else -> if (direction == LayoutDirection.Ltr) anchor.right - size.width else anchor.left
    }
    val minLeft = window.left + margin
    val left = alignedLeft
        .coerceIn(minLeft, (window.right - size.width - margin).coerceAtLeast(minLeft))
    val minTop = minOf(window.top + margin, anchor.top).coerceAtLeast(window.top)
    val below = window.bottom - margin - anchor.top
    val above = anchor.bottom - minTop
    val alignTop = size.height <= below || below >= above
    val wanted = if (alignTop) anchor.top else anchor.bottom - size.height
    val top = wanted.coerceIn(minTop, (window.bottom - size.height - margin).coerceAtLeast(minTop))
    return GlassPopupPlacement(Rect(left, top, left + size.width, top + size.height), alignTop)
}

/**
 * Shared scrollable glass popup surface with outside-tap dismissal and fixed-size content during transitions.
 *
 * @param onDismissRequest Called when a tap outside should close the menu.
 * @param sizing Panel size limits and window margin.
 * @param surface Background layers, drawn behind the rows inside the panel silhouette.
 * @param panelLayer Layer properties applied to the whole panel.
 * @param overlay Drawn over the panel and its rows, inside the silhouette.
 * @param frame Current panel bounds and corner radius, given the final panel size and the window
 *   safe area. Bounds use window coordinates; the surface maps them into its own host.
 * @param contentLayer Row layer properties, given the final panel size.
 * @param onMeasured Called with the final panel size on each measurement.
 * @param interactive Whether the panel's rows can receive input and accessibility actions.
 * @param content The rows.
 */
// The full-page dismiss layer and positioned panel must be siblings in the popup host.
@OptIn(ExperimentalScrollBarApi::class)
@Composable
internal fun GlassPopupSurface(
    onDismissRequest: () -> Unit,
    sizing: GlassPopupSizing,
    panelLayer: GraphicsLayerScope.() -> Unit,
    overlay: DrawScope.() -> Unit,
    frame: Density.(end: Size, windowBounds: Rect) -> GlassPopupFrame,
    contentLayer: GraphicsLayerScope.(end: Size) -> Unit,
    surface: @Composable BoxScope.(GlassShape) -> Unit,
    onMeasured: ((Size) -> Unit)? = null,
    interactive: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val contentPadding = PaddingValues(vertical = GlassPopupDefaults.ContentPaddingVertical)
    // MIUIX GlassPopupDefaults.visuals() defaults to this fixed
    // shadow and full opacity. Do not resolve a second popup glass material
    // just to draw its panel shadow; backgrounds remain caller-owned.
    val panelShadow = GlassShadows.Regular
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val systemBars = WindowInsets.systemBars
    val displayCutout = WindowInsets.displayCutout
    val frameInsets = LocalWindowComponentFrame.current?.insets
    val safeInsets = remember(systemBars, displayCutout, frameInsets) {
        val base = systemBars.union(displayCutout)
        if (frameInsets != null) base.union(frameInsets) else base
    }
    val windowInfo = LocalWindowInfo.current
    // Window-coordinate placement must be shifted into this host's space, like ListPopupLayout.
    val hostOrigin = remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        // System cancellation is a consumed up event, not an outside release.
                        val released = change.changedToUp()
                        change.consume()
                        if (!change.pressed) {
                            if (released) currentOnDismissRequest()
                            break
                        }
                    }
                }
            },
    )

    val density = LocalDensity.current
    val shadowOutsets = remember(panelShadow, density) {
        with(density) { popupShadowOutsets(panelShadow) }
    }
    val measured = remember { MeasuredPanel() }
    // Intrinsics depend on popup content and constraints, not the current animation frame.
    val intrinsics = remember { PopupIntrinsicCache() }
    val contentToken = remember(content) { Any() }
    val shape = rememberSquircleShape(remember(measured) {
        val corner = MeasuredCorner(measured)
        GlassShape(corner, corner, corner, corner)
    })

    Layout(
        // Outside the placement modifier so it reports the host origin, not the panel offset.
        modifier = Modifier
            .onGloballyPositioned { hostOrigin.value = it.positionInWindow() }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(
                        (measured.rect.left - hostOrigin.value.x).fastRoundToInt(),
                        (measured.rect.top - hostOrigin.value.y).fastRoundToInt(),
                    )
                }
            }
            .graphicsLayer {
                panelLayer()
                // Include shadow pixels in the offscreen buffer used when alpha is below one.
                outsets = shadowOutsets
            }
            .glassShadow(shape, panelShadow)
            .clip(shape)
            .drawWithContent {
                drawContent()
                overlay()
            }
            .then(
                if (interactive) {
                    Modifier
                } else {
                    Modifier.blockVisualOnlyInput()
                },
            ),
        content = {
            Box {
                surface(shape)
            }
            val scrollState = rememberScrollState()
            GlassPopupColumn(
                modifier = Modifier
                    .verticalScrollBar(
                        state = scrollState,
                        trackPadding = PaddingValues(vertical = 16.dp),
                        isFadeEnabled = false,
                        interactive = false,
                    )
                    .verticalScroll(scrollState)
                    .padding(contentPadding),
                content = content,
            )
        },
    ) { measurables, constraints ->
        // Measure and place within the same host/window safe area.
        val containerSize = windowInfo.containerSize
        val windowWidth = containerSize.width.coerceAtLeast(0)
        val windowHeight = containerSize.height.coerceAtLeast(0)
        val safeLeft = safeInsets.getLeft(this, layoutDirection).coerceIn(0, windowWidth)
        val safeTop = safeInsets.getTop(this).coerceIn(0, windowHeight)
        val safeRight = (windowWidth - safeInsets.getRight(this, layoutDirection)).coerceIn(safeLeft, windowWidth)
        val safeBottom = (windowHeight - safeInsets.getBottom(this)).coerceIn(safeTop, windowHeight)
        val origin = hostOrigin.value
        val placementBounds = popupHostBounds(
            safeWindow = Rect(safeLeft.toFloat(), safeTop.toFloat(), safeRight.toFloat(), safeBottom.toFloat()),
            origin = origin,
            hostWidth = constraints.maxWidth,
            hostHeight = constraints.maxHeight,
        )
        val margins = sizing.safeMargin.toPx() * 2f
        val availableWidth = (placementBounds.width - margins).toInt().coerceAtLeast(0)
        val availableHeight = (placementBounds.height - margins).toInt().coerceAtLeast(0)
        val widest = sizing.maxWidth.roundToPx().coerceAtMost(availableWidth)
        val narrowest = sizing.minWidth.roundToPx().coerceAtMost(widest)
        val tallest = sizing.maxHeight.roundToPx().coerceAtMost(availableHeight)
        val width = intrinsics.width(contentToken, widest, tallest, measurables.size) {
            measurables[1].maxIntrinsicWidth(tallest)
        }.coerceIn(narrowest, widest)
        val viewportHeight = intrinsics.height(contentToken, width, tallest, measurables.size) {
            measurables[1].minIntrinsicHeight(width)
        }.coerceAtMost(tallest)
        val foreground = measurables[1].measure(
            Constraints(minWidth = width, maxWidth = width, minHeight = 0, maxHeight = viewportHeight),
        )
        measured.end = Size(foreground.width.toFloat(), foreground.height.toFloat())
        onMeasured?.invoke(measured.end)
        val current = frame(measured.end, placementBounds)
        measured.rect = current.rect
        measured.cornerRadius = current.cornerRadius
        val panelWidth = current.rect.width.fastRoundToInt().coerceAtLeast(0)
        val panelHeight = current.rect.height.fastRoundToInt().coerceAtLeast(0)
        val localLeft = current.rect.left - origin.x
        val localTop = current.rect.top - origin.y
        // Material and rim follow the animated silhouette; rows retain their settled size.
        val background = measurables[0].measure(Constraints.fixed(panelWidth, panelHeight))
        layout(panelWidth, panelHeight) {
            background.place(0, 0)
            foreground.placeWithLayer(0, 0) {
                transformOrigin = TransformOrigin(0f, 0f)
                contentLayer(measured.end)
                // Use this frame's bounds, including the scroll viewport, without rounding its motion.
                translationX = localLeft - localLeft.fastRoundToInt()
                translationY = localTop - localTop.fastRoundToInt()
            }
        }
    }
}

/** A background layer that follows the panel without transforming its foreground content. */
@Composable
internal fun BoxScope.GlassPopupBackground(
    backdrop: Backdrop?,
    shape: GlassShape,
    visuals: GlassPopupVisuals,
    modifier: Modifier = Modifier,
    underlayMaterial: GlassMaterial? = null,
) {
    Box(
        modifier = Modifier.matchParentSize().then(modifier).then(
            if (backdrop == null || !isRuntimeShaderSupported()) {
                Modifier.background(visuals.containerColor).drawWithContent {
                    drawContent()
                    visuals.stroke?.let { drawEdgeStroke(shape, it, visuals.alpha) }
                }
            } else if (underlayMaterial != null) {
                Modifier.glassOnActionBar(
                    backdrop = backdrop,
                    shape = shape,
                    alpha = visuals.alpha,
                    material = visuals.material,
                    underlayMaterial = underlayMaterial,
                    stroke = visuals.stroke,
                )
            } else {
                Modifier.glass(
                    backdrop = backdrop,
                    shape = shape,
                    style = visuals.style,
                    alpha = visuals.alpha,
                    material = visuals.material,
                    stroke = visuals.stroke,
                    shading = false,
                )
            },
        ),
    )
}

/** Match the published navigation transition's shadow and self-blur buffer. */
internal fun Density.barTransitionOutsets(shadow: GlassShadow?): LayerOutsets {
    val bounds = popupShadowOutsets(shadow)
    val blur = GlassMotion.NAV_HIDE_BLUR_DP.dp
    return LayerOutsets(
        left = bounds.left + blur,
        top = bounds.top + blur,
        right = bounds.right + blur,
        bottom = bounds.bottom + blur,
    )
}

/** Match drawGlassShadow's bounds, including its density conversion and offset. */
internal fun Density.popupShadowOutsets(shadow: GlassShadow?): LayerOutsets {
    if (shadow == null) return LayerOutsets.Zero
    val sourceScale = density / GlassDefaults.SourceDensity
    val reach = (shadow.radius * sourceScale).coerceAtLeast(1f)
    val x = shadow.offsetX * sourceScale
    val y = shadow.offsetY * sourceScale
    return LayerOutsets(
        left = (reach - x).coerceAtLeast(0f).toDp(),
        top = (reach - y).coerceAtLeast(0f).toDp(),
        right = (reach + x).coerceAtLeast(0f).toDp(),
        bottom = (reach + y).coerceAtLeast(0f).toDp(),
    )
}

/** Cache only the intrinsic content dimensions; animated panel placement is always remeasured. */
private class PopupIntrinsicCache {
    private var token: Any? = null
    private var widest = -1
    private var tallest = -1
    private var children = -1
    private var intrinsicWidth = 0
    private var heightWidth = -1
    private var intrinsicHeight = 0

    fun width(token: Any?, widest: Int, tallest: Int, children: Int, compute: () -> Int): Int {
        if (token === this.token && widest == this.widest && tallest == this.tallest && children == this.children) {
            return intrinsicWidth
        }
        this.token = token
        this.widest = widest
        this.tallest = tallest
        this.children = children
        intrinsicWidth = compute()
        heightWidth = -1
        return intrinsicWidth
    }

    fun height(token: Any?, width: Int, tallest: Int, children: Int, compute: () -> Int): Int {
        if (token === this.token && width == heightWidth && tallest == this.tallest && children == this.children) {
            return intrinsicHeight
        }
        heightWidth = width
        intrinsicHeight = compute()
        return intrinsicHeight
    }
}

/**
 * Geometry shared within the measurement pass. Not snapshot state: writes during measurement
 * must not invalidate that pass or defer geometry updates to the next frame.
 */
private class MeasuredPanel {
    var end: Size = Size.Zero
    var rect: Rect = Rect.Zero
    var cornerRadius: Dp = 0.dp
}

/** Resolves the animated radius at draw time to avoid a one-frame delay. */
private class MeasuredCorner(private val measured: MeasuredPanel) : CornerSize {
    override fun toPx(shapeSize: Size, density: Density): Float = with(density) { measured.cornerRadius.toPx() }

    override fun toString(): String = "MeasuredCorner"
}
