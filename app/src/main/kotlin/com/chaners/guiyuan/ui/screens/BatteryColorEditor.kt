package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.BatteryCustomColorScheme
import com.chaners.guiyuan.ui.components.UiDialogButton
import top.yukonga.miuix.kmp.glass.GlassTextField
import com.chaners.guiyuan.ui.components.dialogActionGap
import com.chaners.guiyuan.ui.components.UiOverlayDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole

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
            Column {
                GlassTextField(
                    state = name,
                    inputTransformation = BatterySchemeNameInputTransformation,
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.battery_custom_scheme_name),
                    useLabelAsPlaceholder = true,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    onKeyboardAction = {
                        val next = name.text.toString().trim()
                        if (show && next.isNotEmpty() && next != currentName) onRename(scheme.id, next)
                    },
                )
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    UiDialogButton(
                        text = stringResource(R.string.cancel),
                        modifier = Modifier.weight(1f),
                        onClick = onDismiss,
                    )
                    Spacer(Modifier.width(dialogActionGap()))
                    UiDialogButton(
                        text = stringResource(R.string.confirm),
                        modifier = Modifier.weight(1f),
                        enabled =
                            show && name.text.toString().trim().isNotEmpty() &&
                                name.text.toString().trim() != currentName,
                        role = GlassDialogButtonRole.Primary,
                        onClick = {
                            val next = name.text.toString().trim()
                            if (show && next.isNotEmpty() && next != currentName) onRename(scheme.id, next)
                        },
                    )
                }
            }
        }
    }
}
