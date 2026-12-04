package com.chaners.guiyuan.ui.glass

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/** Intersect the window safe area with the actual offset popup host, retaining window coordinates. */
internal fun popupHostBounds(
    safeWindow: Rect,
    origin: Offset,
    hostWidth: Int,
    hostHeight: Int,
): Rect {
    val left = maxOf(safeWindow.left, origin.x)
    val top = maxOf(safeWindow.top, origin.y)
    return Rect(
        left = left,
        top = top,
        right = minOf(safeWindow.right, origin.x + hostWidth).coerceAtLeast(left),
        bottom = minOf(safeWindow.bottom, origin.y + hostHeight).coerceAtLeast(top),
    )
}
