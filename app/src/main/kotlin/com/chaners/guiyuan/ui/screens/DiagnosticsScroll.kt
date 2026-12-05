package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.lazy.LazyListState
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.TopAppBarState

/**
 * LazyListState's programmatic jumps bypass the nested-scroll connection.
 * Synchronize the existing MIUIX bar owner at the actual destination, following
 * the endpoint contract used by upstream ScrollBar.syncTopAppBarOnScroll.
 */
internal suspend fun LazyListState.scrollDiagnosticsToEdge(
    behavior: ScrollBehavior,
    top: Boolean,
    animated: Boolean = true,
) {
    val target = if (top) 0 else layoutInfo.totalItemsCount - 1
    if (target >= 0 && layoutInfo.totalItemsCount > 0) {
        if (animated) animateScrollToItem(target) else scrollToItem(target)
    }
    behavior.state.syncDiagnosticScrollEndpoint(
        atTop = !canScrollBackward,
        offset = scrollIndicatorState?.scrollOffset ?: 0,
        pinned = behavior.isPinned,
    )
}

internal fun TopAppBarState.syncDiagnosticScrollEndpoint(atTop: Boolean, offset: Int, pinned: Boolean) {
    contentOffset = if (atTop) 0f else -offset.coerceAtLeast(1).toFloat()
    if (!pinned) heightOffset = if (atTop) 0f else heightOffsetLimit
}
