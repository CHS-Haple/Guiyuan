package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.chaners.guiyuan.ui.components.UiOverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class IntegerInputModel(
    val title: String,
    val summary: String,
    val range: IntRange,
    val suffix: String? = null,
)

/** The host owns the edit session; the overlay only presents its draft. */
internal class IntegerEditor(
    val draft: TextFieldState,
    visible: MutableState<Boolean>,
) {
    var editing by visible
        private set

    fun open(value: Int) {
        if (editing) return
        draft.setTextAndPlaceCursorAtEnd(value.toString())
        editing = true
    }

    fun dismiss() {
        editing = false
    }
}

@Composable
internal fun rememberIntegerEditor(): IntegerEditor {
    val draft = rememberTextFieldState()
    val visible = rememberSaveable { mutableStateOf(false) }
    return remember(draft, visible) { IntegerEditor(draft, visible) }
}

@Composable
internal fun IntegerInputDialog(
    editor: IntegerEditor,
    model: IntegerInputModel,
    onConfirm: (Int) -> Unit,
    confirmEnabled: Boolean = true,
) {
    val (title, summary, range, suffix) = model
    val show = editor.editing
    val input = editor.draft
    UiOverlayDialog(
        title = title,
        summary = summary,
        show = show,
        onDismissRequest = editor::dismiss,
    ) {
        val validValue = integerInputValue(input.text.toString(), range)
        Column {
            IntegerValueField(input, range, suffix, enabled = show)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(dialogActionGap()),
            ) {
                UiDialogButton(
                    text = stringResource(R.string.cancel),
                    modifier = Modifier.weight(1f),
                    enabled = show,
                    onClick = editor::dismiss,
                )
                UiDialogButton(
                    text = stringResource(R.string.confirm),
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = show && confirmEnabled && validValue != null,
                    onClick = {
                        if (editor.editing && confirmEnabled) integerInputValue(input.text.toString(), range)?.let { value ->
                            editor.dismiss()
                            onConfirm(value)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun IntegerValueField(input: TextFieldState, range: IntRange, suffix: String?, enabled: Boolean) {
    GlassTextField(
        state = input,
        enabled = enabled,
        lineLimits = TextFieldLineLimits.SingleLine,
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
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
}

internal fun integerInputValue(text: String, range: IntRange): Int? =
    text.toIntOrNull()?.takeIf { it in range }
