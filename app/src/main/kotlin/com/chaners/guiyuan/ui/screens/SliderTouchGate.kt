package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil
import kotlin.math.floor

/** Off-thumb track taps select; a drag remains available to the enclosing scroll or pager. */
@Composable
internal fun SliderTouchGate(
    fraction: Float,
    hitRadiusRatio: Float,
    onTrackTap: (Float) -> Unit,
    enabled: Boolean = true,
    slider: @Composable () -> Unit,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val onTap = { x: Float, width: Int, height: Int ->
        onTrackTap(sliderTrackFraction(x, width, height, rtl))
    }
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            Box { slider() }
            if (enabled) {
                TrackTapSurface(onTap)
                TrackTapSurface(onTap)
            }
        },
    ) { children, constraints ->
        val native = children.first().measure(constraints)
        val width = native.width
        val height = native.height
        val (left, right) = sliderThumbWindow(fraction, width, height, hitRadiusRatio, rtl)
        val leading = children.getOrNull(1)?.measure(Constraints.fixed(left, height))
        val trailing = children.getOrNull(2)?.measure(Constraints.fixed(width - right, height))
        layout(width, height) {
            native.place(0, 0)
            // The uncovered thumb still receives the native MIUIX drag and accessibility actions.
            if (left > 0) leading?.place(0, 0)
            if (right < width) trailing?.place(right, 0)
        }
    }
}

private class TrackPosition {
    var coordinates: LayoutCoordinates? = null
}

@Composable
private fun TrackTapSurface(onTap: (Float, Int, Int) -> Unit) {
    val position = remember { TrackPosition() }
    val latestTap by rememberUpdatedState(onTap)
    Box(
        Modifier.onPlaced { position.coordinates = it }.pointerInput(Unit) {
            awaitEachGesture {
                trackSliderTap(position) { x, width, height -> latestTap(x, width, height) }
            }
        },
    )
}

private suspend fun AwaitPointerEventScope.trackSliderTap(position: TrackPosition, onTap: (Float, Int, Int) -> Unit) {
    val down = awaitFirstDown()
    val coordinates = position.coordinates?.takeIf { it.isAttached } ?: return
    val parent = coordinates.parentLayoutCoordinates?.takeIf { it.isAttached } ?: return
    val measured = parent.size
    val downX = parent.localPositionOf(coordinates, down.position).x
    if (awaitTrackTap(down, consumeDown = true) != null && parent.isAttached && parent.size == measured) {
        onTap(downX, measured.width, measured.height)
    }
}

/** Let a parent claim movement; only a still-unconsumed release within native slop is a tap. */
internal suspend fun AwaitPointerEventScope.awaitTrackTap(
    down: PointerInputChange,
    consumeDown: Boolean = false,
): PointerInputChange? {
    if (consumeDown) down.consume()
    else {
        val initial = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: return null
        if (initial.isConsumed) return null
    }
    val slopSquared = viewConfiguration.touchSlop * viewConfiguration.touchSlop
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id } ?: return null
        if (event.changes.any { it.id != down.id && it.pressed } ||
            change.isConsumed || change.isOutOfBounds(size, extendedTouchPadding) ||
            (change.position - down.position).getDistanceSquared() > slopSquared
        ) return null
        if (change.changedToUp()) {
            change.consume()
            return change
        }
        if (!change.pressed) return null
        val final = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: return null
        if (final.isConsumed) return null
    }
}

// Match the pinned MIUIX Slider and ColorSlider track geometry, including physical RTL placement.
internal fun sliderThumbWindow(fraction: Float, width: Int, height: Int, hitRadiusRatio: Float, rtl: Boolean): Pair<Int, Int> {
    val visual = fraction.coerceIn(0f, 1f).let { if (rtl) 1f - it else it }
    val center = height / 2f + visual * (width - height).coerceAtLeast(0)
    val radius = height * hitRadiusRatio
    return floor(center - radius).toInt().coerceIn(0, width) to ceil(center + radius).toInt().coerceIn(0, width)
}

internal fun sliderTrackFraction(x: Float, width: Int, height: Int, rtl: Boolean): Float {
    val travel = (width - height).coerceAtLeast(0)
    val visual = if (travel == 0) 0f else ((x - height / 2f) / travel).coerceIn(0f, 1f)
    return if (rtl) 1f - visual else visual
}
