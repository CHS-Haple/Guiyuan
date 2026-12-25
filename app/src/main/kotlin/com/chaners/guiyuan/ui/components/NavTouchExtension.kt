package com.chaners.guiyuan.ui.components

import android.view.View
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.withTimeoutOrNull

// Read the actual window-space safe area at both ends of the tap, not a host-relative inset.
private class NavTouchSafeArea(
    private val view: View,
    private val insets: WindowInsets,
) {
    var host: LayoutCoordinates? = null

    fun contains(position: Offset, density: Density, direction: LayoutDirection): Boolean {
        val decor = view.rootView
        if (decor.width <= 0 || decor.height <= 0) return false
        val location = IntArray(2)
        decor.getLocationInWindow(location)
        val window = Rect(
            location[0].toFloat(), location[1].toFloat(),
            location[0] + decor.width.toFloat(), location[1] + decor.height.toFloat(),
        )
        val bounds = navTouchSafeBounds(
            window, insets.getLeft(density, direction), insets.getTop(density),
            insets.getRight(density, direction), insets.getBottom(density),
            with(density) { 4.dp.toPx() },
        )
        return bounds.contains(position)
    }
}

internal fun navTouchSafeBounds(window: Rect, left: Int, top: Int, right: Int, bottom: Int, safety: Float): Rect =
    Rect(window.left + left, window.top + top, window.right - right, window.bottom - bottom - safety)

/** The upstream action slot remains composed throughout its exit; do not infer its absence from the page. */
internal class NavTouchActionBounds {
    private var coordinates: LayoutCoordinates? = null
    private var presented = false

    @Composable
    fun modifier(): Modifier {
        DisposableEffect(this) {
            presented = true
            onDispose {
                presented = false
                coordinates = null
            }
        }
        return Modifier.onPlaced { coordinates = it }
    }

    fun matches(host: LayoutCoordinates, width: Float, padding: Float, actionSize: Float, rtl: Boolean): Boolean {
        if (actionSize <= 0f) return !presented
        if (!presented) return false
        val action = coordinates?.takeIf { it.isAttached } ?: return false
        val bounds = host.localBoundingBoxOf(action, clipBounds = false)
        return navTouchActionSettled(bounds, width, padding, actionSize, rtl)
    }
}

internal fun navTouchActionSettled(bounds: Rect, width: Float, padding: Float, actionSize: Float, rtl: Boolean): Boolean {
    // A partially reserved or scaled action does not certify the upstream capsule's steady slots.
    val outer = if (rtl) bounds.left else bounds.right
    val expected = if (rtl) padding else width - padding
    return abs(bounds.width - actionSize) <= 0.01f && abs(bounds.height - actionSize) <= 0.01f &&
        abs(outer - expected) <= 0.01f
}

// The existing empty bottom margin is hit-test space; the bar and system gestures keep their geometry.
internal data class NavTouchStripGeometry(
    val bottomPadding: Dp,
    val horizontalPadding: Dp,
    val contentPadding: Dp,
    val itemCount: Int,
    val rtl: Boolean,
)

internal data class NavTouchTrailingAction(
    val width: Dp = 0.dp,
    val size: Dp = 0.dp,
    val onTap: (() -> Unit)? = null,
)

@Composable
internal fun Modifier.navTouchExtension(
    geometry: NavTouchStripGeometry,
    onSelect: (Int) -> Unit,
    trailing: NavTouchTrailingAction = NavTouchTrailingAction(),
    actionBounds: NavTouchActionBounds,
    ready: () -> Boolean = { true },
): Modifier {
    val (bottomPadding, horizontalPadding, contentPadding, itemCount, rtl) = geometry
    val onTrailingAction = trailing.onTap
    if (itemCount <= 0) return this

    return navTouchTap(
        keys = listOf(geometry, trailing.width, trailing.size, onTrailingAction, actionBounds),
        target = { position, size, host ->
            val top = size.height - bottomPadding.toPx()
            val bottom = top + minOf(bottomPadding, 12.dp).toPx()
            if (position.y < top || position.y >= bottom || !ready() ||
                !actionBounds.matches(host, size.width.toFloat(), horizontalPadding.roundToPx().toFloat(),
                    trailing.size.roundToPx().toFloat(), rtl)
            ) null else {
                val actionSize = trailing.size.roundToPx().toFloat()
                val reserved = actionSize + (trailing.width - trailing.size).toPx().toInt()
                val bounds = navTouchHorizontalBounds(
                    size.width.toFloat(), horizontalPadding.roundToPx().toFloat(), reserved, rtl,
                )
                val slots = NavTouchIndexGeometry(bounds.first, bounds.second, contentPadding.toPx(), itemCount, rtl)
                navTouchIndex(position.x, slots) ?: TrailingActionTarget.takeIf {
                    onTrailingAction != null && navTouchActionHit(position.x, bounds, reserved, actionSize, rtl)
                }
            }
        },
        onTap = { if (it == TrailingActionTarget) onTrailingAction?.invoke() else onSelect(it) },
    )
}

private const val TrailingActionTarget = -1

/** Both floating styles share a single release-committed tap and live window-safety check. */
@Composable
private fun Modifier.navTouchTap(
    keys: List<Any?>,
    target: Density.(Offset, IntSize, LayoutCoordinates) -> Int?,
    onTap: (Int) -> Unit,
): Modifier {
    val insets = WindowInsets.safeContent
    val view = LocalView.current
    val direction = LocalLayoutDirection.current
    val safeArea = remember(insets, view) { NavTouchSafeArea(view, insets) }
    val resolve = rememberUpdatedState(target)
    val tap = rememberUpdatedState(onTap)
    return this.onPlaced { safeArea.host = it }.pointerInput(keys, safeArea, direction) {
        awaitEachGesture {
            fun hit(position: Offset): Int? {
                val coordinates = safeArea.host?.takeIf { it.isAttached } ?: return null
                val index = resolve.value(this, position, size, coordinates) ?: return null
                return index.takeIf { safeArea.contains(coordinates.localToWindow(position), this, direction) }
            }
            val down = awaitFirstDown(requireUnconsumed = false)
            val startSize = size
            val index = if (!down.isConsumed) hit(down.position) else null
            val up = if (index != null) awaitShortTapUp(down) else null
            if (up != null && index != null && size == startSize && hit(up.position) == index) {
                up.consume()
                tap.value(index)
            }
        }
    }
}

/** Exclude the independent navigation action from the destination-only bottom hit strip. */
internal fun navTouchHorizontalBounds(
    width: Float,
    padding: Float,
    trailingActionWidth: Float,
    rtl: Boolean,
): Pair<Float, Float> {
    val exclusion = trailingActionWidth.coerceAtLeast(0f)
    return if (rtl) {
        (padding + exclusion) to (width - padding)
    } else {
        padding to (width - padding - exclusion)
    }
}

/** The trailing control shares the safe tap strip, but never the destination hit region. */
internal fun navTouchActionHit(
    x: Float,
    destinationBounds: Pair<Float, Float>,
    reservedWidth: Float,
    actionSize: Float,
    rtl: Boolean,
): Boolean {
    if (actionSize <= 0f || reservedWidth < actionSize ||
        destinationBounds.second <= destinationBounds.first
    ) return false
    val edge = if (rtl) destinationBounds.first - reservedWidth
        else destinationBounds.second + reservedWidth
    return if (rtl) x >= edge && x < edge + actionSize
    else x >= edge - actionSize && x < edge
}

internal data class NavTouchIndexGeometry(
    val left: Float,
    val right: Float,
    val contentPadding: Float,
    val count: Int,
    val rtl: Boolean,
)

internal fun navTouchIndex(x: Float, geometry: NavTouchIndexGeometry): Int? {
    val (left, right, contentPadding, count, rtl) = geometry
    val width = right - left - contentPadding * 2f
    if (count <= 0 || x < left || x >= right || width <= 0f) return null
    val relative = if (rtl) right - contentPadding - x else x - left - contentPadding
    return (relative / width * count).toInt().coerceIn(0, count - 1)
}

/**
 * MIUIX's published floating bar positions each destination at its measured width.
 * Use those bounds instead of dividing the host width into equal slots.
 */
@Composable
internal fun Modifier.measuredNavTouchExtension(
    hostBounds: Rect?,
    barBounds: Rect?,
    itemBounds: List<Rect?>,
    onSelect: (Int) -> Unit,
): Modifier {
    if (hostBounds == null || barBounds == null || itemBounds.isEmpty() ||
        itemBounds.any { it == null }
    ) return this

    val measuredItems = itemBounds.filterNotNull()
    return navTouchTap(
        keys = listOf(hostBounds, barBounds, measuredItems),
        target = { position, _, host ->
            val safeBottom = minOf(barBounds.bottom + 12.dp.toPx(), hostBounds.bottom)
            measuredNavTouchTarget(host.localToRoot(position), barBounds, measuredItems, safeBottom)
        },
        onTap = onSelect,
    )
}

internal fun measuredNavTouchTarget(
    position: Offset,
    bar: Rect,
    items: List<Rect>,
    safeBottom: Float,
): Int? {
    if (items.isEmpty() || position.x < bar.left || position.x >= bar.right ||
        position.y < bar.bottom || position.y >= safeBottom
    ) return null
    return items.indices.firstOrNull {
        position.x >= items[it].left && position.x < items[it].right
    }
}

/** Accept one short stationary tap. A long hold, drag excursion or second finger cancels. */
private suspend fun AwaitPointerEventScope.awaitShortTapUp(down: PointerInputChange): PointerInputChange? =
    withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        var up: PointerInputChange? = null
        while (up == null) {
            val event = awaitPointerEvent()
            if (event.changes.any { it.id != down.id && it.pressed }) break
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (change.isConsumed ||
                (change.position - down.position).getDistance() > viewConfiguration.touchSlop
            ) break
            if (!change.pressed) up = change
        }
        up
    }
