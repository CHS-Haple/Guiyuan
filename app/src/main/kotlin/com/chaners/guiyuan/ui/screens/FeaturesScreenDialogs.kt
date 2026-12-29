package com.chaners.guiyuan.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.chaners.guiyuan.settings.FontWeightSupport
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import com.chaners.guiyuan.ui.components.UiDialogButton
import com.chaners.guiyuan.ui.components.UiOverlayDialog
import com.chaners.guiyuan.ui.components.dialogActionGap

internal data class FeaturesConfirmText(
    @StringRes val titleRes: Int,
    @StringRes val summaryRes: Int,
)

/** Both restore and reset use the same MIUIX confirm/cancel layout and busy gate. */
@Composable
internal fun FeaturesConfirmationDialog(
    show: Boolean,
    labels: FeaturesConfirmText,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    UiOverlayDialog(
        title = stringResource(labels.titleRes),
        summary = stringResource(labels.summaryRes),
        show = show,
        onDismissRequest = { if (!busy) onDismiss() },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            UiDialogButton(
                text = stringResource(R.string.cancel),
                modifier = Modifier.weight(1f),
                enabled = !busy,
                onClick = onDismiss,
            )
            Spacer(Modifier.width(dialogActionGap()))
            UiDialogButton(
                text = stringResource(R.string.restore),
                modifier = Modifier.weight(1f),
                enabled = !busy,
                role = GlassDialogButtonRole.Primary,
                onClick = onConfirm,
            )
        }
    }
}

@Composable
internal fun FeaturesWeightDialog(
    editor: IntegerEditor,
    weight: FeatureWeightUi,
    onConfirmed: (Int) -> Unit,
) {
    val numericSupport = weight.support?.takeUnless { it is FontWeightSupport.Discrete }
    LaunchedEffect(editor.editing, weight.enabled, weight.pending, numericSupport) {
        if (editor.editing && (!weight.enabled || (!weight.pending && numericSupport == null))) {
            editor.dismiss()
        }
    }
    IntegerInputDialog(
        editor = editor,
        confirmEnabled = weight.enabled && numericSupport != null,
        model = IntegerInputModel(
            title = stringResource(weight.row.titleRes),
            summary = weight.rangeText,
            range = weight.inputRange,
        ),
        onConfirm = { value -> numericSupport?.let { onConfirmed(it.resolve(value)) } },
    )
}
