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
import com.chaners.guiyuan.settings.limitCustomSchemeName
import androidx.compose.foundation.text.input.InputTransformation
import com.chaners.guiyuan.ui.components.UiDialogButton
import com.chaners.guiyuan.ui.components.dialogActionGap
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassTextField
import com.chaners.guiyuan.ui.components.UiOverlayDialog

// Keep the persisted Unicode code-point limit without owning the IME selection.
internal val BatterySchemeNameInputTransformation = InputTransformation {
    val limited = limitCustomSchemeName(asCharSequence().toString())
    if (limited.length < length) replace(limited.length, length, "")
}

@Composable
internal fun BatteryCreateSchemeDialog(
    show: Boolean,
    nextId: Int?,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
    onCreate: (String) -> Unit,
) {
    val defaultName =
        nextId?.let {
            stringResource(R.string.battery_custom_scheme_default_name, it)
        }.orEmpty()
    val name = remember(nextId) { TextFieldState(defaultName) }
    LaunchedEffect(show, nextId) {
        if (show) name.setTextAndPlaceCursorAtEnd(defaultName)
    }

    UiOverlayDialog(
        title = stringResource(R.string.battery_custom_scheme_new),
        show = show && nextId != null,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) {
        BatterySchemeNameForm(
            name = name,
            confirmLabel = stringResource(R.string.battery_custom_scheme_create),
            canConfirmName = { show },
            onDismiss = onDismiss,
            onConfirm = onCreate,
        )
    }
}

@Composable
internal fun BatterySchemeNameForm(
    name: TextFieldState,
    confirmLabel: String,
    canConfirmName: (String) -> Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    fun validName(): String? = name.text.toString().trim()
        .takeIf { it.isNotEmpty() && canConfirmName(it) }

    val enabled = validName() != null
    val submit: () -> Unit = { validName()?.let(onConfirm) }
    Column {
        GlassTextField(
            state = name,
            inputTransformation = BatterySchemeNameInputTransformation,
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.battery_custom_scheme_name),
            useLabelAsPlaceholder = true,
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            onKeyboardAction = { submit() },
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
                text = confirmLabel,
                modifier = Modifier.weight(1f),
                enabled = enabled,
                role = GlassDialogButtonRole.Primary,
                onClick = submit,
            )
        }
    }
}
