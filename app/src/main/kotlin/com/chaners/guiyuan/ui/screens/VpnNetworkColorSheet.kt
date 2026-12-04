package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.ui.components.UiOverlayBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun VpnNetworkColorSheet(
    show: Boolean,
    color: Int?,
    onColorChange: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val scrollState = rememberScrollState()
    val scrollOffset = remember(scrollState) { { scrollState.value.toFloat() } }
    UiOverlayBottomSheet(
        show = show,
        modifier = Modifier.fillMaxHeight(BATTERY_COLOR_SHEET_HEIGHT_FRACTION),
        title = stringResource(R.string.vpn_network_color),
        backgroundColor = MiuixTheme.colorScheme.surface,
        progressiveBlur = true,
        scrollOffset = scrollOffset,
        onDismissRequest = onDismiss,
    ) { padding ->
        val state = rememberColorEditorState(color)
        ColorEditorLayout(padding, scrollState) {
            ColorEditorFields(
                state = state,
                selected = { it == state.wheel.editing.value },
                onColorChange = { onColorChange(it) },
                onForeground = { onColorChange(null) },
            )
        }
    }
}
