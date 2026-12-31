package com.chaners.guiyuan.ui.screens

import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.annotation.StringRes
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.ui.components.UiOverlayDialog
import com.chaners.guiyuan.ui.components.UiDialogButton
import com.chaners.guiyuan.ui.components.dialogActionGap
import com.chaners.guiyuan.update.DOWNLOAD_FOLDER
import com.chaners.guiyuan.update.DownloadPhase
import com.chaners.guiyuan.update.DownloadProgress
import com.chaners.guiyuan.update.ReleaseDownloadState
import com.chaners.guiyuan.update.StableRelease
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole

/** Observe only the system-owned transfer while the foreground sheet is open. */
@Composable
internal fun ObserveReleaseDownload(download: ReleaseDownloadState, show: Boolean) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(show, download.activeId, download.observationRequest, lifecycle) {
        if (show) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (download.refresh()) delay(750)
        }
    }
}

/** The selected footer task is independent of the displayed release article. */
internal data class DownloadSelection(
    val phase: DownloadPhase,
    val candidate: StableRelease?,
    val separateActive: StableRelease?,
)

@Composable
internal fun ReleaseDownloadActions(
    download: ReleaseDownloadState,
    selection: DownloadSelection,
    onCheck: (() -> Unit)?,
    onDownload: (StableRelease) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = download.progress
    val (phase, candidate, separateActive) = selection
    val install = rememberReleaseInstallAction(download)
    if (!phase.ownsAction && phase != DownloadPhase.AssetUnavailable && candidate == null) return
    val context = LocalContext.current
    val app = context.applicationContext as GyApplication
    val performanceBusy = app.performanceSession.busy.collectAsState().value
    val scope = rememberCoroutineScope()
    val activeId = download.activeId
    var confirmCancel by remember(activeId) { mutableStateOf(false) }
    val cancelable = phase.canCancel
    CancelDownloadDialog(
        show = confirmCancel && cancelable,
        onDismiss = { confirmCancel = false },
        onCancel = {
            confirmCancel = false
            if (activeId != null && download.progress.phase.canCancel) scope.launch { download.cancel(activeId) }
        },
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (separateActive != null) {
            ReleaseStatusSummary(stringResource(R.string.update_download_identity, fullAppVersion(separateActive.version, separateActive.build.toString())))
        }
        when (phase) {
            DownloadPhase.Pending, DownloadPhase.Running, DownloadPhase.Paused, DownloadPhase.Verifying -> {
                ReleaseDownloadStatus(state)
                TaskStageButton(
                    text = stringResource(R.string.update_cancel_download),
                    enabled = cancelable,
                    primary = false,
                    onClick = { confirmCancel = true },
                )
            }
            DownloadPhase.Ready -> {
                ReleaseDownloadStatus(state)
                TaskStageActionPair(
                    secondary = TaskStageAction(stringResource(R.string.update_later), onDismiss),
                    primary = TaskStageAction(stringResource(R.string.update_install_now), install, enabled = !performanceBusy),
                )
            }
            DownloadPhase.StatusUnknown -> {
                ReleaseDownloadStatus(state)
                TaskStageButton(
                    text = stringResource(R.string.update_retry_download_status),
                    onClick = download::retryStatus,
                )
            }
            DownloadPhase.AssetUnavailable -> ReleaseStatusMessage(R.string.update_asset_unavailable, R.string.update_recheck_hint)
            DownloadPhase.Idle, DownloadPhase.Failed, DownloadPhase.Missing, DownloadPhase.Unreadable,
            DownloadPhase.VerificationFailed -> {
                if (phase.canRetry) ReleaseDownloadStatus(state)
                if (candidate != null) {
                    val secondary = if (onCheck != null) TaskStageAction(stringResource(R.string.update_check), onCheck)
                        else TaskStageAction(stringResource(R.string.update_later), onDismiss)
                    ReleaseDownloadButton(candidate, !performanceBusy, phase.canRetry, secondary, onDownload)
                }
            }
        }
    }
}

/** Keep explicit install feedback attached to the sheet, even after the tracked task is cleared. */
@Composable
private fun rememberReleaseInstallAction(download: ReleaseDownloadState): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installProblem by remember { mutableStateOf(R.string.update_download_missing) }
    var showInstallProblem by remember { mutableStateOf(false) }
    UiOverlayDialog(
        show = showInstallProblem,
        title = stringResource(installProblem),
        summary = stringResource(R.string.update_retry_download_hint),
        onDismissRequest = { showInstallProblem = false },
    ) {
        UiDialogButton(
            text = stringResource(R.string.confirm),
            modifier = Modifier.fillMaxWidth(),
            onClick = { showInstallProblem = false },
            role = GlassDialogButtonRole.Primary,
        )
    }
    return {
        scope.launch {
            download.install()?.let { message ->
                if (message in installValidationMessages) {
                    installProblem = message
                    showInstallProblem = true
                } else Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

private val installValidationMessages = setOf(
    R.string.update_download_missing, R.string.update_download_unreadable, R.string.update_verification_failed,
)

@Composable
private fun CancelDownloadDialog(show: Boolean, onDismiss: () -> Unit, onCancel: () -> Unit) {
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
                onClick = onCancel,
            )
        }
    }
}

@Composable
private fun ReleaseDownloadButton(
    release: StableRelease,
    enabled: Boolean,
    retry: Boolean,
    secondary: TaskStageAction,
    onDownload: (StableRelease) -> Unit,
) {
    val context = LocalContext.current
    val asset = release.asset
    if (release.downloadUrl() == null || asset == null) {
        ReleaseStatusTitle(stringResource(R.string.update_asset_unverified))
        return
    }
    val label = if (retry) R.string.update_redownload else R.string.update_download
    val text = stringResource(label, Formatter.formatShortFileSize(context, asset.size))
    TaskStageActionPair(
        secondary = secondary,
        primary = TaskStageAction(text, { onDownload(release) }, enabled),
    )
}

/** Terminal status details stay grouped; transfer phases retain their progress track. */
@Composable
private fun ReleaseDownloadStatus(progress: DownloadProgress) {
    val context = LocalContext.current
    val phase = progress.phase
    val showingProgress = phase.canCancel || phase == DownloadPhase.Verifying
    val percent = progress.percent?.takeIf { showingProgress }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (showingProgress) 10.dp else 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ReleaseStatusTitle(stringResource(phase.statusLabel()), modifier = Modifier.weight(1f))
            if (percent != null) ReleaseStatusTitle(stringResource(R.string.update_download_percent, percent), modifier = Modifier, textAlign = TextAlign.End)
        }
        if (showingProgress) {
            LinearProgressIndicator(progress = progress.fraction, modifier = Modifier.fillMaxWidth())
        }
        val detail = when {
            phase == DownloadPhase.Ready -> stringResource(R.string.update_saved_file, "Download/" + DOWNLOAD_FOLDER.trimEnd('/'))
            phase == DownloadPhase.StatusUnknown -> stringResource(R.string.update_download_status_hint)
            phase == DownloadPhase.Failed -> stringResource(R.string.update_retry_transfer_hint)
            phase.canRetry -> stringResource(R.string.update_retry_download_hint)
            progress.total > 0 && progress.downloaded >= 0 -> stringResource(
                R.string.update_download_bytes,
                Formatter.formatShortFileSize(context, progress.downloaded),
                Formatter.formatShortFileSize(context, progress.total),
            )
            else -> ""
        }
        ReleaseStatusSummary(detail)
    }
}

@StringRes
private fun DownloadPhase.statusLabel(): Int = when (this) {
    DownloadPhase.Pending -> R.string.update_download_pending
    DownloadPhase.Running -> R.string.update_downloading
    DownloadPhase.Paused -> R.string.update_download_paused
    DownloadPhase.Verifying -> R.string.update_verifying
    DownloadPhase.Ready -> R.string.update_download_complete
    DownloadPhase.StatusUnknown -> R.string.update_download_status_unknown
    DownloadPhase.Failed -> R.string.update_download_failed
    DownloadPhase.Unreadable -> R.string.update_download_unreadable
    DownloadPhase.VerificationFailed -> R.string.update_verification_failed
    DownloadPhase.AssetUnavailable -> R.string.update_asset_unavailable
    DownloadPhase.Idle, DownloadPhase.Missing -> error("Inactive phase has no download status")
}

@Composable
internal fun ReleaseStatusMessage(@StringRes title: Int, @StringRes detail: Int) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ReleaseStatusTitle(stringResource(title))
        ReleaseStatusSummary(stringResource(detail))
    }
}

@Composable
private fun ReleaseStatusTitle(text: String, modifier: Modifier = Modifier.fillMaxWidth(), textAlign: TextAlign = TextAlign.Start) {
    Text(
        text = text,
        modifier = modifier,
        style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
        color = MiuixTheme.colorScheme.onSurface,
        textAlign = textAlign,
    )
}

@Composable
private fun ReleaseStatusSummary(text: String) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        textAlign = TextAlign.Start,
    )
}
