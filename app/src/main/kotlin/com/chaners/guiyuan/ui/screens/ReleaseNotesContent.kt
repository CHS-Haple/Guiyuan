package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.chaners.guiyuan.BuildConfig
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.update.HistoricalReleaseNote
import com.chaners.guiyuan.update.ReleaseComparison
import com.chaners.guiyuan.update.combineReleaseHistoryNotes
import com.chaners.guiyuan.update.compareInstalledRelease
import com.chaners.guiyuan.update.needsReleaseHistory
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
    checking: Boolean,
    title: String,
    show: Boolean,
    allowHistoryFetch: Boolean,
) {
    val chinese = LocalConfiguration.current.locales[0].language == "zh"
    val app = LocalContext.current.applicationContext as GyApplication
    val installed = BuildConfig.VERSION_NAME
    val requiresHistory = release != null && compareInstalledRelease(release) == ReleaseComparison.UpdateAvailable &&
        needsReleaseHistory(installed, release.version)
    var history by remember(release?.identity) { mutableStateOf<List<HistoricalReleaseNote>?>(null) }
    var loading by remember(release?.identity) { mutableStateOf(requiresHistory) }
    LaunchedEffect(show, release?.identity, allowHistoryFetch) {
        if (show && requiresHistory && release != null) {
            loading = true
            history = app.releaseUpdates.historyNotes(installed, release, allowHistoryFetch)
            loading = false
        }
    }
    val combined = remember(release, history, chinese) {
        if (requiresHistory && release != null) history?.let { combineReleaseHistoryNotes(release, it, chinese) }
        else null
    }
    ReleaseNotesHeading(
        if (combined != null && release != null) stringResource(R.string.update_range_changelog, installed, release.version)
        else title,
    )
    if (release != null) {
        if (requiresHistory && combined == null) {
            Text(
                stringResource(if (loading) R.string.update_history_loading else R.string.update_history_unavailable),
                modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        val paragraphs = combined ?: remember(release, chinese) {
            releaseNoteParagraphs(localizedReleaseNotes(release.notes, chinese)).map(::formatTitledNote)
        }
        ReleaseNotesArticle(paragraphs)
    } else if (!checking) {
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
    val isHeading = paragraph.startsWith("#") && !paragraph.contains('\n')
    val isBullet = paragraph.startsWith("- ") || paragraph.startsWith("• ")
    val text = if (isHeading) paragraph.trimStart('#').trimStart() else if (isBullet) paragraph.drop(2) else paragraph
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
    if (isHeading) {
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
            if (isBullet) Text("•", style = bodyStyle, color = bodyColor)
            Text(spans, modifier = Modifier.weight(1f), style = bodyStyle, color = bodyColor)
        }
    }
}
