package com.chaners.guiyuan.ui.screens

import android.content.Context
import android.text.format.DateFormat
import java.util.Date
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.BuildConfig
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.ui.LocalGlassBackdrop
import com.chaners.guiyuan.ui.components.UiOverlayBottomSheet
import com.chaners.guiyuan.update.ReleaseCheck
import com.chaners.guiyuan.update.CachedRelease
import com.chaners.guiyuan.update.DownloadPhase
import com.chaners.guiyuan.update.ReleaseDownloadState
import com.chaners.guiyuan.update.downloadActionPhase
import com.chaners.guiyuan.update.ReleaseComparison
import com.chaners.guiyuan.update.StableRelease
import com.chaners.guiyuan.update.UpdateFailure
import com.chaners.guiyuan.update.compareInstalledRelease
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.basic.VerticalScrollBar
import top.yukonga.miuix.kmp.basic.rememberScrollBarAdapter
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private fun comparisonOf(result: ReleaseCheck?): ReleaseComparison? =
    (result as? ReleaseCheck.Success)?.release?.let {
        compareInstalledRelease(it)
    }

internal fun showReleaseCheckToast(context: Context, result: ReleaseCheck) {
    if (result is ReleaseCheck.Success) Toast.makeText(context, checkResultLabel(result, comparisonOf(result)), Toast.LENGTH_SHORT).show()
}

private fun checkResultLabel(result: ReleaseCheck, comparison: ReleaseComparison?): Int = when (result) {
    is ReleaseCheck.Success -> when (comparison) {
        ReleaseComparison.UpdateAvailable -> R.string.update_available
        ReleaseComparison.Current -> R.string.update_up_to_date
        ReleaseComparison.InstalledNewer -> R.string.update_installed_newer
        else -> R.string.update_unknown_comparison
    }
    is ReleaseCheck.Failed -> when (result.reason) {
        UpdateFailure.NoRelease -> R.string.update_no_release
        UpdateFailure.RateLimited -> R.string.update_rate_limited
        UpdateFailure.AccessDenied -> R.string.update_access_denied
        UpdateFailure.Network -> R.string.update_failed
        UpdateFailure.InvalidRelease -> R.string.update_invalid_release
    }
}

/** A cached result is visible only after a completed check failure. */
internal data class ReleaseSheetDisplay(val result: ReleaseCheck?, private val cachedRelease: CachedRelease?) {
    private val fallback = cachedRelease.takeIf { result is ReleaseCheck.Failed }
    val release = (result as? ReleaseCheck.Success)?.release ?: fallback?.release
    val cached = fallback != null
    val history = (result as? ReleaseCheck.Success)?.history ?: fallback?.history

    fun downloadCandidate(now: Long): StableRelease? {
        val candidate = (result as? ReleaseCheck.Success)?.release
            ?: fallback?.downloadCandidate(result as? ReleaseCheck.Failed, now)
        return candidate?.takeIf { compareInstalledRelease(it) == ReleaseComparison.UpdateAvailable }
    }
}

/** A manual check opens the sheet immediately; an automatic check opens it only for a newer release. */
@Composable
internal fun ReleaseUpdateSheet(
    result: ReleaseCheck?,
    show: Boolean,
    onDismiss: () -> Unit,
    onRetry: (() -> Unit)? = null,
    cachedRelease: CachedRelease? = null,
) {
    val display = ReleaseSheetDisplay(result, cachedRelease)
    val download = (LocalContext.current.applicationContext as GyApplication).releaseDownload
    ObserveReleaseDownload(download, show)
    val scroll = key(display.release?.identity) { rememberScrollState() }
    val sheetColor = MiuixTheme.colorScheme.background
    val sheetBackdrop = if (isRuntimeShaderSupported()) {
        rememberLayerBackdrop(onDrawUnderlay = { drawRect(sheetColor) })
    } else null
    UiOverlayBottomSheet(
        show = show,
        modifier = Modifier.fillMaxHeight(0.85f)
            .then(if (sheetBackdrop != null) Modifier.layerBackdrop(sheetBackdrop) else Modifier),
        title = null,
        backgroundColor = sheetColor,
        scrollOffset = { scroll.value.toFloat() },
        onDismissRequest = onDismiss,
    ) { padding ->
        CompositionLocalProvider(LocalGlassBackdrop provides sheetBackdrop) {
            ReleaseSheetLayout(
                display = display,
                scroll = scroll,
                modifier = Modifier.fillMaxSize().padding(padding)
                    .navigationBarsPadding().padding(bottom = 16.dp),
                footer = { ReleaseSheetActionSlot(download, display, onDismiss, onRetry) },
            )
        }
    }
}

/** A single scrolling body keeps the OOBE-style layout and the action slot fixed. */
@Composable
private fun ReleaseSheetLayout(
    display: ReleaseSheetDisplay,
    scroll: ScrollState,
    modifier: Modifier,
    footer: @Composable () -> Unit,
) {
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ReleaseSheetBody(display, scroll, Modifier.weight(1f))
        footer()
    }
}

@OptIn(ExperimentalScrollBarApi::class)
@Composable
private fun ReleaseSheetBody(display: ReleaseSheetDisplay, scroll: ScrollState, modifier: Modifier) {
    val canScroll = scroll.canScrollBackward || scroll.canScrollForward
    Box(modifier.fillMaxWidth()) {
        Column(
            Modifier.align(Alignment.TopCenter)
                .padding(horizontal = BottomSheetDefaults.insideMargin.width)
                .widthIn(max = 440.dp).fillMaxSize()
                .then(if (canScroll) Modifier.scrollEndHaptic() else Modifier)
                .verticalScroll(scroll)
                .padding(bottom = 12.dp),
        ) {
            ReleaseSheetOverview(display)
            if (display.result != null) {
                val comparison = comparisonOf(display.result)
                val notesTitle = when {
                    display.cached && display.release != null -> stringResource(R.string.update_cached_changelog, "v${display.release.version}")
                    comparison == ReleaseComparison.Current -> stringResource(R.string.update_current_changelog)
                    comparison == ReleaseComparison.UpdateAvailable -> stringResource(R.string.update_new_changelog)
                    comparison == ReleaseComparison.InstalledNewer -> stringResource(R.string.update_official_changelog)
                    else -> stringResource(R.string.update_changelog)
                }
                ReleaseSheetNotes(display.release, title = notesTitle, history = display.history)
            }
        }
        VerticalScrollBar(
            adapter = rememberScrollBarAdapter(scroll),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        )
    }
}

@Composable
private fun ReleaseSheetOverview(display: ReleaseSheetDisplay) {
    val result = display.result
    val status = if (result == null) R.string.update_checking else checkResultLabel(result, comparisonOf(result))
    Column(Modifier.fillMaxWidth().animateContentSize(GlassMotion.default())) {
        TaskStageHeading(
            title = stringResource(R.string.update_title),
            illustration = rememberReleaseUpdateIcon(),
            summary = stringResource(status),
        )
        ReleaseVersionCard(display)
    }
}

@Composable
private fun ReleaseVersionCard(display: ReleaseSheetDisplay) {
    val release = display.release
    val comparison = comparisonOf(display.result)
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        BasicComponent(
            title = stringResource(R.string.update_installed_identity),
            summary = fullAppVersion(BuildConfig.VERSION_NAME, BuildConfig.BUILD_ID),
        )
        if (release != null && (display.cached || comparison != ReleaseComparison.Current)) {
            ReleaseSectionDivider(Modifier.padding(horizontal = 16.dp))
            BasicComponent(
                title = stringResource(
                    when {
                        display.cached -> R.string.update_cached_identity
                        comparison == ReleaseComparison.UpdateAvailable -> R.string.update_new_identity
                        else -> R.string.update_release_identity
                    },
                ),
                summary = fullAppVersion(release.version, release.build.toString()),
            )
        }
        ReleaseRequestDetails(display.result as? ReleaseCheck.Failed)
    }
}

@Composable
private fun ReleaseRequestDetails(failure: ReleaseCheck.Failed?) {
    if (failure == null) return
    val retryAt = failure.retryAtMillis?.let { millis ->
        val context = LocalContext.current
        val date = Date(millis)
        stringResource(R.string.update_retry_at,
            DateFormat.getDateFormat(context).format(date), DateFormat.getTimeFormat(context).format(date))
    }
    val status = failure.httpStatus?.let { stringResource(R.string.update_http_status, it) }
    val detail = listOfNotNull(status, retryAt).joinToString(" · ")
    if (detail.isNotEmpty()) {
        Text(
            text = detail,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun ReleaseSheetActionSlot(
    download: ReleaseDownloadState,
    display: ReleaseSheetDisplay,
    onDismiss: () -> Unit,
    onRetry: (() -> Unit)?,
) {
    val scope = rememberCoroutineScope()
    val result = display.result
    val candidate = display.downloadCandidate(System.currentTimeMillis())
    val cachedCandidate = candidate != null && display.cached
    val canCheckAlongside = cachedCandidate && (result as? ReleaseCheck.Failed)?.reason == UpdateFailure.Network
    val active = download.activeRelease
    val phase = downloadActionPhase(
        phase = download.progress.phase,
        hasActive = active != null,
        matchesDownloadCandidate = candidate != null && candidate.downloadUrl() != null && (active == null || active.asset == candidate.asset),
    )
    val selection = DownloadSelection(
        phase, candidate, active?.takeIf { phase.ownsAction && it.identity != display.release?.identity },
    )
    // The footer owns changes in download/install state, never the scrolling article.
    Column(
        Modifier.padding(horizontal = BottomSheetDefaults.insideMargin.width)
            .widthIn(max = GuideActionDefaults.MaxWidth).fillMaxWidth()
            .padding(top = GuideActionDefaults.ActionGap)
            .animateContentSize(GlassMotion.default(), alignment = Alignment.BottomCenter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GuideActionDefaults.ActionGap),
    ) {
        ReleaseDownloadActions(
            download = download,
            selection = selection,
            onCheck = onRetry.takeIf { canCheckAlongside },
            onDownload = { selected ->
                // Recheck cache age and freshness at the action, not only when composing the sheet.
                if (display.downloadCandidate(System.currentTimeMillis()) == selected) scope.launch { download.start(selected) }
                else onRetry?.invoke()
            },
            onDismiss = onDismiss,
        )
        if (phase == DownloadPhase.Idle && display.cached && candidate == null && display.result is ReleaseCheck.Failed &&
            display.result.reason in setOf(UpdateFailure.Network, UpdateFailure.RateLimited) &&
            display.release?.let { compareInstalledRelease(it) == ReleaseComparison.UpdateAvailable } == true) {
            ReleaseStatusMessage(R.string.update_cached_unavailable, R.string.update_recheck_hint)
        }
        if (onRetry != null && !phase.ownsAction && (phase == DownloadPhase.AssetUnavailable || candidate?.downloadUrl() == null)) {
            TaskStageButton(
                text = stringResource(R.string.update_check),
                enabled = result != null,
                onClick = onRetry,
            )
        }
    }
}
