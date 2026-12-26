package com.chaners.guiyuan.ui.screens

import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.ui.components.UiOverlayDialog
import com.chaners.guiyuan.ui.components.UiDialogButton
import com.chaners.guiyuan.ui.components.dialogActionGap
import com.chaners.guiyuan.update.DownloadPhase
import com.chaners.guiyuan.update.DownloadProgress
import com.chaners.guiyuan.update.ReleaseDownloadState
import com.chaners.guiyuan.update.StableRelease
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole

/** Observe only the system-owned transfer while the foreground sheet is open. */
@Composable
internal fun ObserveReleaseDownload(download: ReleaseDownloadState, show: Boolean) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    LaunchedEffect(show, download.activeId, lifecycle) {
        if (show) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (download.refresh()) delay(750)
            if (download.markSavedNotice()) {
                Toast.makeText(context, R.string.update_saved_toast, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@Composable
internal fun ReleaseDownloadActions(download: ReleaseDownloadState, candidate: StableRelease?, onDismiss: () -> Unit) {
    val active = download.activeRelease
    val state = download.progress
    if (active == null && candidate == null) return
    val context = LocalContext.current
    val app = context.applicationContext as GyApplication
    val performanceBusy = app.performanceSession.busy.collectAsState().value
    val scope = rememberCoroutineScope()
    var confirmCancel by remember(download.activeId) { mutableStateOf(false) }
    val cancelable = state.phase.canCancel()
    CancelReleaseDownloadDialog(
        show = confirmCancel && cancelable,
        onDismiss = { confirmCancel = false },
        onCancel = {
            confirmCancel = false
            if (download.progress.phase.canCancel()) download.cancel()
        },
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (active != null && active.asset != candidate?.asset && state.phase != DownloadPhase.Idle) {
            Text(
                stringResource(R.string.update_download_identity, fullAppVersion(active.version, active.build.toString())),
                style = MiuixTheme.textStyles.body2,
            )
        }
        when (state.phase) {
            DownloadPhase.Pending, DownloadPhase.Running, DownloadPhase.Paused, DownloadPhase.Verifying -> {
                ReleaseDownloadProgress(state)
                TaskStageButton(
                    text = stringResource(R.string.update_cancel_download),
                    enabled = cancelable,
                    primary = false,
                    onClick = { confirmCancel = true },
                )
            }
            DownloadPhase.Ready -> ReleaseInstallButtons(
                savedPath = download.savedPath,
                enabled = !performanceBusy,
                onLater = onDismiss,
                onInstall = {
                    scope.launch {
                        download.install()?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                    }
                },
            )
            DownloadPhase.Idle, DownloadPhase.Failed -> {
                if (state.phase == DownloadPhase.Failed) {
                    Text(stringResource(R.string.update_download_failed), style = MiuixTheme.textStyles.body2)
                }
                val target = candidate ?: active
                if (target != null) ReleaseDownloadButton(target, !performanceBusy, download::start)
            }
        }
    }
}

private fun DownloadPhase.canCancel(): Boolean =
    this == DownloadPhase.Pending || this == DownloadPhase.Running || this == DownloadPhase.Paused

@Composable
private fun CancelReleaseDownloadDialog(show: Boolean, onDismiss: () -> Unit, onCancel: () -> Unit) {
    UiOverlayDialog(
        show = show,
        title = stringResource(R.string.update_cancel_title),
        summary = stringResource(R.string.update_cancel_confirm),
        onDismissRequest = onDismiss,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(dialogActionGap())) {
            UiDialogButton(
                text = stringResource(R.string.update_continue_download),
                modifier = Modifier.weight(1f),
                onClick = onDismiss,
                role = GlassDialogButtonRole.Primary,
            )
            UiDialogButton(
                text = stringResource(R.string.update_cancel_download),
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Destructive,
                onClick = onCancel,
            )
        }
    }
}

@Composable
private fun ReleaseDownloadButton(release: StableRelease, enabled: Boolean, onDownload: (StableRelease) -> Unit) {
    val context = LocalContext.current
    val asset = release.asset
    if (release.downloadUrl() == null || asset == null) {
        Text(stringResource(R.string.update_asset_unverified), style = MiuixTheme.textStyles.body2)
        return
    }
    TaskStageButton(
        text = stringResource(R.string.update_download, Formatter.formatShortFileSize(context, asset.size)),
        enabled = enabled,
        onClick = { onDownload(release) },
    )
}

@Composable
private fun ReleaseDownloadProgress(progress: DownloadProgress) {
    val context = LocalContext.current
    val label = when (progress.phase) {
        DownloadPhase.Pending -> R.string.update_download_pending
        DownloadPhase.Paused -> R.string.update_download_paused
        DownloadPhase.Verifying -> R.string.update_verifying
        else -> R.string.update_downloading
    }
    val fraction = if (progress.phase == DownloadPhase.Verifying) null else progress.fraction
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), modifier = Modifier.weight(1f), style = MiuixTheme.textStyles.body2)
        if (fraction != null) {
            Text(stringResource(R.string.update_download_percent, progress.percent ?: 0), style = MiuixTheme.textStyles.body1)
        }
    }
    LinearProgressIndicator(progress = fraction, modifier = Modifier.fillMaxWidth())
    if (progress.total > 0 && progress.downloaded >= 0 && progress.phase != DownloadPhase.Verifying) {
        Text(
            stringResource(R.string.update_download_bytes, Formatter.formatShortFileSize(context, progress.downloaded),
                Formatter.formatShortFileSize(context, progress.total)),
            modifier = Modifier.fillMaxWidth(),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun ReleaseInstallButtons(savedPath: String?, enabled: Boolean, onLater: () -> Unit, onInstall: () -> Unit) {
    Text(stringResource(R.string.update_download_complete), modifier = Modifier.fillMaxWidth(),
        style = MiuixTheme.textStyles.body2)
    if (savedPath != null) Text(
        stringResource(R.string.update_saved_file, savedPath),
        modifier = Modifier.fillMaxWidth(),
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(
            text = stringResource(R.string.update_install_later),
            modifier = Modifier.weight(1f).heightIn(min = GuideActionDefaults.MinHeight),
            textStyle = MiuixTheme.textStyles.button,
            onClick = onLater,
        )
        TextButton(
            text = stringResource(R.string.update_install_now),
            colors = ButtonDefaults.textButtonColorsPrimary(),
            modifier = Modifier.weight(1f).heightIn(min = GuideActionDefaults.MinHeight),
            textStyle = MiuixTheme.textStyles.button,
            enabled = enabled,
            onClick = onInstall,
        )
    }
}
