package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.BuildConfig
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.update.ReleaseCheck
import com.chaners.guiyuan.update.ReleaseComparison
import com.chaners.guiyuan.update.ReleaseUpdateState
import com.chaners.guiyuan.update.StableRelease
import com.chaners.guiyuan.update.UpdateFailure
import com.chaners.guiyuan.update.localizedReleaseNotes
import com.chaners.guiyuan.update.releaseNoteParagraphs
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ReleaseUpdateScreen(updates: ReleaseUpdateState, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val release = updates.latest
    val app = LocalContext.current.applicationContext as GyApplication
    val performanceBusy = app.performanceSession.busy.collectAsState().value
    SettingsPage(
        title = stringResource(R.string.update_title),
        onBack = onBack,
    ) {
        Section {
            ReleaseVersionRows(updates)
            ReleaseCheckRows(updates, performanceBusy) {
                if (!app.performanceSession.busy.value) scope.launch { updates.check(manual = true) }
            }
        }
        if (release != null) {
            Section {
                ArrowPreference(
                    title = stringResource(R.string.update_open_release),
                    summary = stringResource(R.string.update_open_release_summary),
                    startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_file_download) },
                    onClick = { uriHandler.openUri(release.pageUrl) },
                )
            }
            item(key = release.identity) { ReleaseNotesCard(release) }
        }
    }
}

@Composable
private fun ReleaseVersionRows(updates: ReleaseUpdateState) {
    val release = updates.latest
    BasicComponent(
        title = stringResource(R.string.update_current),
        summary = stringResource(R.string.update_version_build, BuildConfig.VERSION_NAME, BuildConfig.BUILD_ID),
        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_tag) },
    )
    BasicComponent(
        title = stringResource(R.string.update_status_title),
        summary = updateStatus(updates),
        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_info) },
        endActions = {
            if (updates.checking) CircularProgressIndicator(size = 22.dp, strokeWidth = 2.dp)
        },
    )
    if (release != null) {
        BasicComponent(
            title = stringResource(R.string.update_latest),
            summary = stringResource(R.string.update_version_build, release.version, release.build.toString()),
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_tag) },
        )
    }
}

@Composable
private fun ReleaseCheckRows(updates: ReleaseUpdateState, performanceBusy: Boolean, onCheck: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    ArrowPreference(
        title = stringResource(R.string.update_check),
        summary = when {
            performanceBusy -> stringResource(R.string.update_performance_busy)
            updates.lastChecked > 0L -> stringResource(
                R.string.update_last_checked,
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
                    .format(Date(updates.lastChecked)),
            )
            else -> stringResource(R.string.update_never_checked)
        },
        enabled = !updates.checking && !performanceBusy,
        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_refresh, enabled = !updates.checking && !performanceBusy) },
        onClick = onCheck,
    )
    SwitchPreference(
        title = stringResource(R.string.update_auto),
        summary = stringResource(R.string.update_auto_summary),
        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_schedule) },
        checked = updates.automatic,
        onCheckedChange = updates::setAutomaticEnabled,
    )
}

@Composable
private fun updateStatus(updates: ReleaseUpdateState): String {
    val result = updates.result
    val text = when {
        updates.checking -> R.string.update_checking
        result is ReleaseCheck.Success -> when (updates.comparison(result.release)) {
            ReleaseComparison.UpdateAvailable -> R.string.update_available
            ReleaseComparison.Current -> R.string.update_up_to_date
            ReleaseComparison.InstalledNewer -> R.string.update_installed_newer
            ReleaseComparison.Unknown -> R.string.update_unknown_comparison
        }
        result is ReleaseCheck.Failed -> when (result.reason) {
            UpdateFailure.NoRelease -> R.string.update_no_release
            UpdateFailure.RateLimited -> R.string.update_rate_limited
            UpdateFailure.Network -> R.string.update_failed
            UpdateFailure.InvalidRelease -> R.string.update_invalid_release
        }
        else -> R.string.update_not_checked
    }
    return stringResource(text)
}

/** GitHub release notes are inert text, not remote HTML, images or active links. */
@Composable
private fun ReleaseNotesCard(release: StableRelease) {
    val chinese = LocalConfiguration.current.locales[0].language == "zh"
    val notes = remember(release, chinese) { localizedReleaseNotes(release.notes, chinese) }
    val paragraphs = remember(notes) { releaseNoteParagraphs(notes) }
    PreferenceSection(R.string.update_changelog) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (paragraphs.isEmpty()) {
                Text(stringResource(R.string.update_no_notes), style = MiuixTheme.textStyles.body2)
            } else {
                paragraphs.forEach { paragraph -> ReleaseNoteParagraph(paragraph) }
            }
        }
    }
}

@Composable
private fun ReleaseNoteParagraph(paragraph: String) {
    val heading = paragraph.startsWith("#") && !paragraph.contains('\n')
    val text = if (heading) paragraph.trimStart('#').trimStart() else paragraph.replace(Regex("(?m)^- "), "• ")
    val spans = remember(text) {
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
    Text(spans, style = if (heading) MiuixTheme.textStyles.title4 else MiuixTheme.textStyles.body2)
}
