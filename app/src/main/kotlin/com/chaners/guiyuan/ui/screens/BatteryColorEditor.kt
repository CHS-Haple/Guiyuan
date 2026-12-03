package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.BatteryCustomColorScheme
import com.chaners.guiyuan.ui.components.UiOverlayDialog

/** Renaming is one transaction; the dialog never owns the persistent color library. */
internal class BatteryRenameActions(
    val onDismissFinished: () -> Unit,
    val onDismiss: () -> Unit,
    val onRename: (Int, String) -> Unit,
)

@Composable
internal fun BatteryRenameSchemeDialog(
    scheme: BatteryCustomColorScheme?,
    originalName: String,
    show: Boolean,
    actions: BatteryRenameActions,
) {
    val onDismissFinished = actions.onDismissFinished
    val onDismiss = actions.onDismiss
    val onRename = actions.onRename
    val currentName = originalName
    val name = remember(scheme?.id, currentName) { TextFieldState(currentName) }
    LaunchedEffect(show, scheme?.id, currentName) {
        if (show) name.setTextAndPlaceCursorAtEnd(currentName)
    }
    UiOverlayDialog(
        title = stringResource(R.string.battery_custom_scheme_rename),
        show = show && scheme != null,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) {
        if (scheme != null) {
            BatterySchemeNameForm(
                name = name,
                confirmLabel = stringResource(R.string.battery_custom_scheme_rename),
                canConfirmName = { show && it != currentName },
                onDismiss = onDismiss,
                onConfirm = { onRename(scheme.id, it) },
            )
        }
    }
}
