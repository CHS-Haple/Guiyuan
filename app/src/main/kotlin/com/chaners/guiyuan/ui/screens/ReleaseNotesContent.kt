package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.BuildConfig
import com.chaners.guiyuan.R
import com.chaners.guiyuan.update.HistoricalReleaseNote
import com.chaners.guiyuan.update.ReleaseComparison
import com.chaners.guiyuan.update.combineReleaseHistoryNotes
import com.chaners.guiyuan.update.compareInstalledRelease
import com.chaners.guiyuan.update.needsReleaseHistory
import com.chaners.guiyuan.update.selectIntermediateReleaseNotes
import com.chaners.guiyuan.update.formatTitledNote
import com.chaners.guiyuan.update.StableRelease
import com.chaners.guiyuan.update.localizedReleaseNotes
import com.chaners.guiyuan.update.releaseNoteParagraphs
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** A visible theme-aware separator on translucent sheet/card backgrounds. */
@Composable
internal fun ReleaseSectionDivider(modifier: Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 1.dp,
        color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.24f),
    )
}

@Composable
internal fun ReleaseNotesHeading(title: String) {
    Spacer(Modifier.height(24.dp))
    ReleaseSectionDivider(Modifier.padding(horizontal = 8.dp))
    Spacer(Modifier.height(20.dp))
    Text(
        text = title,
        modifier = Modifier.padding(horizontal = 12.dp).semantics { heading() },
        style = MiuixTheme.textStyles.headline1.copy(fontWeight = FontWeight.SemiBold),
        color = MiuixTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(16.dp))
}

@Composable
internal fun ReleaseSheetNotes(
    release: StableRelease?,
    title: String,
    history: List<HistoricalReleaseNote>?,
) {
    val chinese = LocalConfiguration.current.locales[0].language == "zh"
    val installed = BuildConfig.VERSION_NAME
    val requiresHistory = release != null && compareInstalledRelease(release) == ReleaseComparison.UpdateAvailable &&
        needsReleaseHistory(installed, release.version)
    val combined = remember(release, history, chinese) {
        if (requiresHistory && release != null && history != null) {
            val entries = history + HistoricalReleaseNote(release.tag, release.notes)
            selectIntermediateReleaseNotes(installed, release, entries)?.let {
                combineReleaseHistoryNotes(release, it, chinese)
            }
        } else null
    }
    ReleaseNotesHeading(
        if (combined != null && release != null) stringResource(R.string.update_range_changelog, installed, release.version)
        else title,
    )
    if (release != null) {
        if (requiresHistory && combined == null) {
            Text(
                stringResource(R.string.update_history_unavailable),
                modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        val paragraphs = combined ?: remember(release, chinese) {
            releaseNoteParagraphs(localizedReleaseNotes(release.notes, chinese)).map(::formatTitledNote)
        }
        ReleaseNotesArticle(paragraphs)
    } else {
        Text(
            stringResource(R.string.update_notes_unavailable),
            modifier = Modifier.padding(horizontal = 12.dp),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

/** GitHub release notes are inert text, not remote HTML, images or active links. */
@Composable
private fun ReleaseNotesArticle(paragraphs: List<String>) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        if (paragraphs.isEmpty()) {
            Text(stringResource(R.string.update_no_notes), style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        } else {
            paragraphs.forEachIndexed { index, paragraph ->
                val gap = releaseNoteGap(paragraphs.getOrNull(index - 1), paragraph)
                if (gap > 0.dp) Spacer(Modifier.height(gap))
                ReleaseNoteParagraph(paragraph)
            }
        }
    }
}

private fun String.isReleaseNoteHeading(): Boolean = startsWith("#") && !contains('\n')

/** Keep category headings closer to their content than to the preceding category. */
internal fun releaseNoteGap(previous: String?, current: String): Dp = when {
    previous == null -> 0.dp
    current.isReleaseNoteHeading() -> 24.dp
    previous.isReleaseNoteHeading() -> 8.dp
    else -> 16.dp
}

internal val ReleaseNoteTitleGap = 8.dp
internal val ReleaseNoteBodyGap = 6.dp

internal data class ReleaseNoteBody(val title: String?, val paragraphs: List<String>)

/** Recognize the standalone bold title produced by formatTitledNote, not an arbitrary line break. */
internal fun releaseNoteBody(text: String): ReleaseNoteBody {
    val firstLine = text.substringBefore('\n')
    val remainder = text.substringAfter('\n', "")
    val titled = remainder.isNotBlank() && !remainder.startsWith('\n') &&
        firstLine.length > 4 && firstLine.startsWith("**") && firstLine.endsWith("**") &&
        firstLine.count { it == '*' } == 4
    return ReleaseNoteBody(
        title = firstLine.takeIf { titled },
        paragraphs = (if (titled) remainder else text).split("\n\n"),
    )
}

@Composable
private fun ReleaseNoteParagraph(paragraph: String) {
    val isHeading = paragraph.isReleaseNoteHeading()
    val isBullet = paragraph.startsWith("- ") || paragraph.startsWith("• ")
    val text = if (isHeading) paragraph.trimStart('#').trimStart() else if (isBullet) paragraph.drop(2) else paragraph
    val titleStyle = MiuixTheme.textStyles.body2
    val bodyStyle = titleStyle.copy(lineHeight = MiuixTheme.textStyles.paragraph.lineHeight)
    val bodyColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    if (isHeading) {
        Text(
            releaseNoteSpans(text),
            modifier = Modifier.semantics { heading() },
            style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold),
            color = MiuixTheme.colorScheme.onSurface,
        )
    } else {
        val body = remember(text) { releaseNoteBody(text) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isBullet) Text("•", style = if (body.title == null) bodyStyle else titleStyle, color = bodyColor)
            Column(Modifier.weight(1f)) {
                body.title?.let { title ->
                    Text(releaseNoteSpans(title), style = titleStyle, color = bodyColor)
                    Spacer(Modifier.height(ReleaseNoteTitleGap))
                }
                body.paragraphs.forEachIndexed { index, block ->
                    if (index > 0) Spacer(Modifier.height(ReleaseNoteBodyGap))
                    Text(releaseNoteSpans(block), style = bodyStyle, color = bodyColor)
                }
            }
        }
    }
}

@Composable
private fun releaseNoteSpans(text: String) = remember(text) {
    buildAnnotatedString {
        val emphasis = Regex("\\*\\*([^*]+)\\*\\*|`([^`]+)`")
        var offset = 0
        emphasis.findAll(text).forEach { token ->
            append(text.substring(offset, token.range.first))
            val bold = token.groups[1]?.value
            if (bold != null) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(bold) }
            else append(token.groups[2]?.value.orEmpty())
            offset = token.range.last + 1
        }
        append(text.substring(offset))
    }
}
