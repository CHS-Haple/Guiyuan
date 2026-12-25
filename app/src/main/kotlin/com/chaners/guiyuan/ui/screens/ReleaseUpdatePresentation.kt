package com.chaners.guiyuan.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.BuildConfig
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.ui.LocalGlassBackdrop
import com.chaners.guiyuan.ui.components.UiOverlayBottomSheet
import com.chaners.guiyuan.update.ReleaseCheck
import com.chaners.guiyuan.update.ReleaseDownloadState
import com.chaners.guiyuan.update.ReleaseComparison
import com.chaners.guiyuan.update.StableRelease
import com.chaners.guiyuan.update.UpdateFailure
import com.chaners.guiyuan.update.compareRelease
import com.chaners.guiyuan.update.localizedReleaseNotes
import com.chaners.guiyuan.update.releaseNoteParagraphs
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

private fun comparisonOf(result: ReleaseCheck): ReleaseComparison? =
    (result as? ReleaseCheck.Success)?.release?.let {
        compareRelease(BuildConfig.VERSION_NAME, BuildConfig.BUILD_ID, it)
    }

internal fun showReleaseCheckToast(context: Context, result: ReleaseCheck) {
    Toast.makeText(context, checkResultLabel(result, comparisonOf(result)), Toast.LENGTH_SHORT).show()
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

/** A manual check opens the sheet immediately; an automatic check opens it only for a newer release. */
@Composable
internal fun ReleaseUpdateSheet(
    result: ReleaseCheck?,
    show: Boolean,
    onDismiss: () -> Unit,
    onRetry: (() -> Unit)? = null,
) {
    val release = (result as? ReleaseCheck.Success)?.release
    val download = (LocalContext.current.applicationContext as GyApplication).releaseDownload
    ObserveReleaseDownload(download, show)
    val scroll = key(release?.identity) { rememberScrollState() }
    val sheetColor = MiuixTheme.colorScheme.surface
    val sheetBackdrop = if (isRuntimeShaderSupported()) {
        rememberLayerBackdrop(onDrawUnderlay = { drawRect(sheetColor) })
    } else null
    UiOverlayBottomSheet(
        show = show,
        modifier = Modifier.fillMaxHeight(0.85f)
            .then(if (sheetBackdrop != null) Modifier.layerBackdrop(sheetBackdrop) else Modifier),
        title = stringResource(R.string.update_title),
        backgroundColor = sheetColor,
        scrollOffset = { scroll.value.toFloat() },
        onDismissRequest = onDismiss,
    ) { padding ->
        CompositionLocalProvider(LocalGlassBackdrop provides sheetBackdrop) {
        Column(
            modifier = Modifier.fillMaxWidth().fillMaxHeight().verticalScroll(scroll).padding(padding)
                .padding(horizontal = BottomSheetDefaults.insideMargin.width)
                .navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ReleaseSheetStatus(result)
            ReleaseSheetActionSlot(download, result, onDismiss, onRetry)
            if (release != null) {
                Text(stringResource(R.string.update_changelog), style = MiuixTheme.textStyles.title3)
                ReleaseNotesArticle(release)
            }
        }
        }
    }
}

@Composable
private fun ReleaseSheetStatus(result: ReleaseCheck?) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 80.dp).animateContentSize(GlassMotion.default()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (result == null) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
                Text(stringResource(R.string.update_checking), style = MiuixTheme.textStyles.body2)
            }
        } else {
            ReleaseSheetResult(result)
        }
    }
}

@Composable
private fun ReleaseSheetActionSlot(
    download: ReleaseDownloadState,
    result: ReleaseCheck?,
    onDismiss: () -> Unit,
    onRetry: (() -> Unit)?,
) {
    val release = (result as? ReleaseCheck.Success)?.release
    val candidate = release?.takeIf { result != null && comparisonOf(result) == ReleaseComparison.UpdateAvailable }
    // Keep the primary action and changeable download controls in the same reserved slot.
    Column(
        Modifier.fillMaxWidth().heightIn(min = 112.dp).animateContentSize(GlassMotion.default()),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
    ) {
        ReleaseDownloadActions(download, candidate, onDismiss)
        if (onRetry != null && download.activeId == null && candidate?.downloadUrl() == null) {
            TextButton(
                text = stringResource(R.string.update_check),
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
                enabled = result != null,
                onClick = onRetry,
            )
        }
    }
}

@Composable
private fun ReleaseSheetResult(result: ReleaseCheck) {
    val release = (result as? ReleaseCheck.Success)?.release
    val comparison = comparisonOf(result)
    Text(stringResource(checkResultLabel(result, comparison)), style = MiuixTheme.textStyles.title3)
    Text(
        stringResource(R.string.update_installed_identity, fullAppVersion(BuildConfig.VERSION_NAME, BuildConfig.BUILD_ID)),
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
    if (release != null && comparison != ReleaseComparison.Current) {
        Text(
            stringResource(
                if (comparison == ReleaseComparison.UpdateAvailable) R.string.update_new_identity else R.string.update_release_identity,
                fullAppVersion(release.version, release.build.toString()),
            ),
            style = if (comparison == ReleaseComparison.UpdateAvailable) MiuixTheme.textStyles.body1 else MiuixTheme.textStyles.body2,
            color = if (comparison == ReleaseComparison.UpdateAvailable) MiuixTheme.colorScheme.onSurface
                else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
    if (result is ReleaseCheck.Failed && result.httpStatus != null) {
        Text(
            stringResource(R.string.update_http_status, result.httpStatus),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

/** GitHub release notes are inert text, not remote HTML, images or active links. */
@Composable
private fun ReleaseNotesArticle(release: StableRelease) {
    val chinese = LocalConfiguration.current.locales[0].language == "zh"
    val notes = remember(release, chinese) { localizedReleaseNotes(release.notes, chinese) }
    val paragraphs = remember(notes) { releaseNoteParagraphs(notes) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (paragraphs.isEmpty()) {
            Text(stringResource(R.string.update_no_notes), style = MiuixTheme.textStyles.body2)
        } else {
            paragraphs.forEach { paragraph -> ReleaseNoteParagraph(paragraph) }
        }
    }
}

@Composable
private fun ReleaseNoteParagraph(paragraph: String) {
    val heading = paragraph.startsWith("#") && !paragraph.contains('\n')
    val text = if (heading) paragraph.trimStart('#').trimStart() else paragraph.replace(Regex("(?m)^- "), "• ")
    val emphasisWeight = MiuixTheme.textStyles.title4.fontWeight
    val spans = remember(text, emphasisWeight) {
        buildAnnotatedString {
            val emphasis = Regex("\\*\\*([^*]+)\\*\\*|`([^`]+)`")
            var offset = 0
            emphasis.findAll(text).forEach { token ->
                append(text.substring(offset, token.range.first))
                val bold = token.groups[1]?.value
                if (bold != null) withStyle(SpanStyle(fontWeight = emphasisWeight)) { append(bold) }
                else append(token.groups[2]?.value.orEmpty())
                offset = token.range.last + 1
            }
            append(text.substring(offset))
        }
    }
    Text(spans, style = if (heading) MiuixTheme.textStyles.title4 else MiuixTheme.textStyles.body2)
}
