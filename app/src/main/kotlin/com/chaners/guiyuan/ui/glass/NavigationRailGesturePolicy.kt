// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.chaners.guiyuan.ui.glass

import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs

/** Pure touch-axis classification shared by both rail orientations. */
internal enum class RailGestureDecision { Pending, Drag, Cancel }

internal fun railGestureDecision(
    movementX: Float,
    movementY: Float,
    touchSlop: Float,
    horizontal: Boolean,
): RailGestureDecision {
    if (abs(movementY) > touchSlop && abs(movementY) > abs(movementX)) {
        return RailGestureDecision.Cancel
    }
    if (abs(movementX) > touchSlop) {
        return if (horizontal) RailGestureDecision.Drag else RailGestureDecision.Cancel
    }
    return RailGestureDecision.Pending
}

/** Liquid keeps the native pointer owner, but follows X collapsed and Y expanded. */
internal fun liquidRailGestureDecision(
    movementX: Float,
    movementY: Float,
    touchSlop: Float,
    horizontal: Boolean,
    verticalScrollAvailable: Boolean = false,
): RailGestureDecision {
    if (horizontal) return railGestureDecision(movementX, movementY, touchSlop, true)
    if (abs(movementX) > touchSlop && abs(movementX) > abs(movementY)) return RailGestureDecision.Cancel
    if (abs(movementY) > touchSlop && abs(movementY) > abs(movementX)) {
        return if (verticalScrollAvailable) RailGestureDecision.Cancel else RailGestureDecision.Drag
    }
    return RailGestureDecision.Pending
}

/** The indicator travels continuously between the existing measured rows. */
internal inline fun liquidRailPreviewAt(y: Float, count: Int, centreAt: (Int) -> Float): Float {
    if (count == 0) return 0f
    var left = centreAt(0)
    if (y <= left) return 0f
    for (i in 0 until count - 1) {
        val right = centreAt(i + 1)
        if (y <= right) {
            val distance = (right - left).coerceAtLeast(1f)
            return i + ((y - left) / distance).coerceIn(0f, 1f)
        }
        left = right
    }
    return (count - 1).toFloat()
}

/** Pointer deltas must map through the active slot's logical width, including RTL. */
internal fun railLogicalDelta(
    physicalDeltaX: Float,
    slotScale: Float,
    direction: LayoutDirection,
): Float = (if (direction == LayoutDirection.Rtl) -physicalDeltaX else physicalDeltaX) * slotScale
