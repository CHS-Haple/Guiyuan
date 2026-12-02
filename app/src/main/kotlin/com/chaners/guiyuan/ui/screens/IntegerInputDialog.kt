package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import androidx.compose.ui.res.stringResource
import top.yukonga.miuix.kmp.basic.Text
import com.chaners.guiyuan.ui.components.UiDialogButton
import com.chaners.guiyuan.ui.components.dialogActionGap
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTextFieldDefaults
import com.chaners.guiyuan.ui.components.UiOverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class IntegerInputModel(
    val title: String,
    val summary: String,
    val value: Int,
    val range: IntRange,
    val suffix: String? = null,
)

internal data class IntegerInputCallbacks(
    val onDismiss: () -> Unit,
    val onConfirm: (Int) -> Unit,
)

@Composable
internal fun IntegerInputDialog(
    show: Boolean,
    model: IntegerInputModel,
    callbacks: IntegerInputCallbacks,
) {
    val (title, summary, value, range, suffix) = model
    val (onDismiss, onConfirm) = callbacks
    UiOverlayDialog(
        title = title,
        summary = summary,
        show = show,
        onDismissRequest = onDismiss,
    ) {
        val initialText = value.toString()
        val input = remember {
            TextFieldState(initialText, initialSelection = TextRange(initialText.length))
        }
        // Reopening during the exit animation starts a fresh edit session.
        LaunchedEffect(show) {
            if (show) input.setTextAndPlaceCursorAtEnd(value.toString())
        }
        val validValue = integerInputValue(input.text.toString(), range)
        Column {
            GlassTextField(
                state = input,
                lineLimits = TextFieldLineLimits.SingleLine,
                colors = GlassTextFieldDefaults.textFieldColors(
                    borderColor = if (validValue == null) MiuixTheme.colorScheme.error
                        else MiuixTheme.colorScheme.primary,
                ),
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (range.first < 0) KeyboardType.Text else KeyboardType.Number,
                ),
                trailingIcon =
                    if (suffix != null) {
                        {
                            Text(
                                text = suffix,
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                            )
                        }
                    } else {
                        null
                    },
            )
            if (validValue == null) {
                Text(
                    text = stringResource(R.string.integer_input_invalid),
                    color = MiuixTheme.colorScheme.error,
                    style = MiuixTheme.textStyles.body2,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(dialogActionGap()),
            ) {
                UiDialogButton(
                    text = stringResource(R.string.cancel),
                    modifier = Modifier.weight(1f),
                    onClick = onDismiss,
                )
                UiDialogButton(
                    text = stringResource(R.string.confirm),
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = show && validValue != null,
                    onClick = {
                        if (show) integerInputValue(input.text.toString(), range)?.let(onConfirm)
                    },
                )
            }
        }
    }
}

internal fun integerInputValue(text: String, range: IntRange): Int? =
    text.toIntOrNull()?.takeIf { it in range }
