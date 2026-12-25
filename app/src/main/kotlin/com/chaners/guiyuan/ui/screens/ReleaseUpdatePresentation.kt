package com.chaners.guiyuan.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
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
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.VerticalScrollBar
import top.yukonga.miuix.kmp.basic.rememberScrollBarAdapter
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

private fun comparisonOf(result: ReleaseCheck?): ReleaseComparison? =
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
                result = result,
                scroll = scroll,
                modifier = Modifier.fillMaxSize().padding(padding)
                    .padding(horizontal = BottomSheetDefaults.insideMargin.width)
                    .navigationBarsPadding().padding(bottom = 16.dp),
                footer = { ReleaseSheetActionSlot(download, result, onDismiss, onRetry) },
            )
        }
    }
}

/** Choose the constrained-window layout from the full sheet viewport, not the
 * changing height of progress or install controls. */
@Composable
private fun ReleaseSheetLayout(
    result: ReleaseCheck?,
    scroll: ScrollState,
    modifier: Modifier,
    footer: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier) {
        val compact = maxHeight < 660.dp || LocalDensity.current.fontScale > 1.2f
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ReleaseSheetBody(result, scroll, compact, Modifier.weight(1f))
            footer()
        }
    }
}

/** The OOBE-style overview stays above the scrolling notes. A constrained window can
 * scroll the entire overview instead, without moving the download/install controls. */
@OptIn(ExperimentalScrollBarApi::class)
@Composable
private fun ReleaseSheetBody(result: ReleaseCheck?, scroll: ScrollState, compact: Boolean, modifier: Modifier) {
    Column(modifier.widthIn(max = 440.dp).fillMaxWidth()) {
        if (!compact) {
            ReleaseSheetOverview(result)
            ReleaseNotesHeading()
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier.fillMaxSize().verticalScroll(scroll)
                    .padding(bottom = 12.dp),
            ) {
                if (compact) {
                    ReleaseSheetOverview(result)
                    ReleaseNotesHeading()
                }
                ReleaseSheetNotes(result)
            }
            VerticalScrollBar(
                adapter = rememberScrollBarAdapter(scroll),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun ReleaseSheetOverview(result: ReleaseCheck?) {
    val status = if (result == null) R.string.update_checking else checkResultLabel(result, comparisonOf(result))
    Column(Modifier.fillMaxWidth().animateContentSize(GlassMotion.default())) {
        TaskStageHeading(
            title = stringResource(R.string.update_title),
            illustration = R.drawable.ic_material_symbol_refresh,
            summary = stringResource(status),
        )
        ReleaseVersionCard(result)
    }
}

@Composable
private fun ReleaseVersionCard(result: ReleaseCheck?) {
    val release = (result as? ReleaseCheck.Success)?.release
    val comparison = comparisonOf(result)
    Card(modifier = Modifier.fillMaxWidth()) {
        BasicComponent(
            title = stringResource(R.string.update_installed_identity),
            summary = fullAppVersion(BuildConfig.VERSION_NAME, BuildConfig.BUILD_ID),
        )
        if (release != null && comparison != ReleaseComparison.Current) {
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            BasicComponent(
                title = stringResource(
                    if (comparison == ReleaseComparison.UpdateAvailable) R.string.update_new_identity
                    else R.string.update_release_identity,
                ),
                summary = fullAppVersion(release.version, release.build.toString()),
            )
        }
        if (result is ReleaseCheck.Failed && result.httpStatus != null) {
            BasicComponent(title = stringResource(R.string.update_http_status, result.httpStatus))
        }
    }
}

@Composable
private fun ReleaseNotesHeading() {
    Spacer(Modifier.height(24.dp))
    HorizontalDivider(modifier = Modifier.padding(horizontal = 8.dp))
    Spacer(Modifier.height(20.dp))
    Text(
        text = stringResource(R.string.update_changelog),
        modifier = Modifier.padding(horizontal = 12.dp).semantics { heading() },
        style = MiuixTheme.textStyles.headline1.copy(fontWeight = FontWeight.SemiBold),
        color = MiuixTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun ReleaseSheetNotes(result: ReleaseCheck?) {
    val release = (result as? ReleaseCheck.Success)?.release
    if (release != null) {
        ReleaseNotesArticle(release)
    } else if (result != null) {
        Text(
            stringResource(R.string.update_notes_unavailable),
            modifier = Modifier.padding(horizontal = 12.dp),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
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
    val candidate = release?.takeIf { comparisonOf(result) == ReleaseComparison.UpdateAvailable }
    // The footer owns changes in download/install state, never the scrolling article.
    Column(
        Modifier.widthIn(max = GuideActionDefaults.MaxWidth).fillMaxWidth()
            .padding(top = GuideActionDefaults.ActionGap)
            .animateContentSize(GlassMotion.default(), alignment = Alignment.BottomCenter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GuideActionDefaults.ActionGap),
    ) {
        ReleaseDownloadActions(download, candidate, onDismiss)
        if (onRetry != null && download.activeId == null && candidate?.downloadUrl() == null) {
            TaskStageButton(
                text = stringResource(R.string.update_check),
                enabled = result != null,
                onClick = onRetry,
            )
        }
    }
}

/** GitHub release notes are inert text, not remote HTML, images or active links. */
@Composable
private fun ReleaseNotesArticle(release: StableRelease) {
    val chinese = LocalConfiguration.current.locales[0].language == "zh"
    val notes = remember(release, chinese) { localizedReleaseNotes(release.notes, chinese) }
    val paragraphs = remember(notes) { releaseNoteParagraphs(notes) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (paragraphs.isEmpty()) {
            Text(stringResource(R.string.update_no_notes), style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        } else {
            paragraphs.forEach { paragraph -> ReleaseNoteParagraph(paragraph) }
        }
    }
}

@Composable
private fun ReleaseNoteParagraph(paragraph: String) {
    val heading = paragraph.startsWith("#") && !paragraph.contains('\n')
    val bullet = paragraph.startsWith("- ") || paragraph.startsWith("• ")
    val text = if (heading) paragraph.trimStart('#').trimStart() else if (bullet) paragraph.drop(2) else paragraph
    val emphasisWeight = FontWeight.SemiBold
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
    val bodyStyle = MiuixTheme.textStyles.body2.copy(lineHeight = 1.5f.em)
    val bodyColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    if (heading) {
        Text(
            spans,
            modifier = Modifier.semantics { heading() },
            style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold),
            color = MiuixTheme.colorScheme.onSurface,
        )
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (bullet) Text("•", style = bodyStyle, color = bodyColor)
            Text(spans, modifier = Modifier.weight(1f), style = bodyStyle, color = bodyColor)
        }
    }
}
