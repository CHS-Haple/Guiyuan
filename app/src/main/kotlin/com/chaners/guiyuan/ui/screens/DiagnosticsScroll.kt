package com.chaners.guiyuan.ui.screens

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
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
    if (!animated) {
        if (target >= 0 && layoutInfo.totalItemsCount > 0) scrollToItem(target)
        behavior.state.syncDiagnosticScrollEndpoint(
            atTop = !canScrollBackward,
            offset = scrollIndicatorState?.scrollOffset ?: 0,
            pinned = behavior.isPinned,
        )
        return
    }
    coroutineScope {
        // Observe only while this list mutation runs; do not install another page
        // scroll observer or modify the blur progress directly.
        val follow = launch {
            snapshotFlow { !canScrollBackward }.collectLatest { atTop ->
                animateDiagnosticBar(behavior, atTop)
            }
        }
        try {
            if (target >= 0 && layoutInfo.totalItemsCount > 0) animateScrollToItem(target)
        } finally {
            follow.cancelAndJoin()
        }
        // The list mutation owns final settlement too: user input may cancel it.
        scroll { animateDiagnosticBar(behavior, !canScrollBackward) }
    }
}

internal fun TopAppBarState.syncDiagnosticScrollEndpoint(atTop: Boolean, offset: Int, pinned: Boolean) {
    contentOffset = if (atTop) 0f else -offset.coerceAtLeast(1).toFloat()
    if (!pinned) heightOffset = if (atTop) 0f else heightOffsetLimit
}

/** Match the pinned MIUIX ScrollBar height spring; the top bar owns its blur. */
private suspend fun LazyListState.animateDiagnosticBar(behavior: ScrollBehavior, atTop: Boolean) {
    val state = behavior.state
    val offset = scrollIndicatorState?.scrollOffset ?: 0
    state.contentOffset = if (atTop) 0f else -offset.coerceAtLeast(1).toFloat()
    if (behavior.isPinned || state.heightOffsetLimit >= 0f || state.heightOffsetLimit == -Float.MAX_VALUE) return
    val target = if (atTop) 0f else state.heightOffsetLimit
    if (kotlin.math.abs(state.heightOffset - target) < 0.5f) {
        state.heightOffset = target
        return
    }
    AnimationState(initialValue = state.heightOffset).animateTo(
        targetValue = target,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
    ) {
        state.heightOffset = value
    }
}
