package com.chaners.guiyuan.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

import com.chaners.guiyuan.ui.LocalGlassBackdrop
import com.chaners.guiyuan.ui.LocalTopBarProgressiveBlur
import top.yukonga.miuix.kmp.glass.GlassBottomSheet

@Composable
internal fun UiOverlayBottomSheet(
    show: Boolean,
    modifier: Modifier,
    title: String?,
    backgroundColor: Color,
    startAction: @Composable ((Boolean) -> Unit)? = null,
    enableWindowDim: Boolean = true,
    allowDismiss: Boolean = true,
    defaultWindowInsetsPadding: Boolean = true,
    onDismissRequest: () -> Unit,
    onDismissFinished: (() -> Unit)? = null,
    headerBottomContent: @Composable () -> Unit = {},
    scrollOffset: (() -> Float)? = null,
    progressiveBlur: Boolean = false,
    endAction: @Composable ((Boolean) -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val useProgressiveBlur = progressiveBlur && LocalTopBarProgressiveBlur.current
    GlassBottomSheet(
        show = show,
        modifier = modifier,
        title = title,
        progressiveBlur = useProgressiveBlur,
        containerColor = backgroundColor,
        insideMargin = DpSize(0.dp, 0.dp),
        startAction = startAction?.let { action -> { action(useProgressiveBlur) } },
        endAction = endAction?.let { action -> { action(useProgressiveBlur) } },
        enableWindowDim = enableWindowDim,
        allowDismiss = allowDismiss,
        defaultWindowInsetsPadding = defaultWindowInsetsPadding,
        backdrop = LocalGlassBackdrop.current,
        onDismissRequest = onDismissRequest,
        onDismissFinished = onDismissFinished,
        headerBottomContent = headerBottomContent,
        scrollOffset = scrollOffset,
        content = content,
    )
}
