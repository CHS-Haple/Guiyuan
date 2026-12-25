package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.ui.components.UiDialogButton
import com.chaners.guiyuan.ui.components.UiOverlayDialog
import com.chaners.guiyuan.ui.components.dialogActionGap
import com.chaners.guiyuan.update.ReleaseUpdateState
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole

/** Hosted in MainHub's existing Scaffold/backdrop, not a separate dialog implementation. */
@Composable
internal fun ReleaseUpdateNotice(
    updates: ReleaseUpdateState,
    foreground: Boolean,
    canPresent: Boolean,
    onViewUpdate: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as GyApplication
    val performanceBusy = if (updates.automatic) app.performanceSession.busy.collectAsState().value else false
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    LaunchedEffect(updates.automatic, foreground, performanceBusy, lifecycle) {
        if (updates.automatic && foreground && !performanceBusy) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { updates.check(manual = false) }
        }
    }
    val release = updates.autoNotice
    val show = foreground && canPresent && !performanceBusy &&
        lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && updates.noticeVisible && release != null
    LaunchedEffect(show, release) {
        if (show && release != null) updates.markNoticeShown(release)
    }
    UiOverlayDialog(
        show = show,
        title = stringResource(R.string.update_available),
        summary = release?.let { stringResource(R.string.update_version_build, it.version, it.build.toString()) },
        onDismissRequest = updates::dismissNotice,
    ) {
        Row(Modifier.fillMaxWidth()) {
            UiDialogButton(
                text = stringResource(R.string.update_later),
                modifier = Modifier.weight(1f),
                onClick = updates::dismissNotice,
            )
            Spacer(Modifier.width(dialogActionGap()))
            UiDialogButton(
                text = stringResource(R.string.update_view),
                role = GlassDialogButtonRole.Primary,
                modifier = Modifier.weight(1f),
                onClick = {
                    updates.dismissNotice()
                    onViewUpdate()
                },
            )
        }
    }
}
