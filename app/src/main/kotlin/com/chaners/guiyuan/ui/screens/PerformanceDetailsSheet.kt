package com.chaners.guiyuan.ui.screens

import android.text.format.DateFormat
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.CpuOutcome
import com.chaners.guiyuan.system.PerformanceMode
import com.chaners.guiyuan.system.PerformanceReportContext
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.ui.LocalGlassBackdrop
import com.chaners.guiyuan.ui.components.UiOverlayBottomSheet
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** One overview and one page per recorded round, following the upstream sheet/pager pattern. */
@Composable
internal fun PerformanceDetailsSheet(
    show: Boolean,
    state: PerformanceState,
    reportContext: PerformanceReportContext?,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    val rounds = state.recordedRounds()
    val titles = listOf(stringResource(R.string.performance_details_overview)) + rounds.mapIndexed { index, _ ->
        if (state.plan.mode == PerformanceMode.QUICK) stringResource(R.string.performance_details_data)
        else stringResource(R.string.performance_round_number, index + 1)
    }
    val pager = rememberPagerState { titles.size }
    val scrolls = titles.indices.map { index -> key(index) { rememberScrollState() } }
    val scope = rememberCoroutineScope()
    LaunchedEffect(show, state) {
        if (show) {
            pager.scrollToPage(0)
            scrolls.forEach { it.scrollTo(0) }
        }
    }
    UiOverlayBottomSheet(
        show = show,
        modifier = Modifier.fillMaxHeight(0.85f),
        title = stringResource(R.string.performance_details),
        backgroundColor = MiuixTheme.colorScheme.surface,
        progressiveBlur = true,
        scrollOffset = { scrolls[pager.currentPage.coerceIn(scrolls.indices)].value.toFloat() },
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
        headerBottomContent = {
            if (titles.size > 1) {
                DetailTabs(titles, pager.targetPage.coerceIn(titles.indices), scrolls[pager.currentPage.coerceIn(scrolls.indices)].value > 0) { index ->
                    scope.launch { pager.animateScrollToPage(index) }
                }
            }
        },
    ) { padding ->
        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth()) { page ->
            DetailPage(scrolls[page], padding) {
                if (page == 0) DetailOverview(state, reportContext)
                else DetailRound(rounds[page - 1], state.scenario)
            }
        }
    }
}

@Composable
private fun DetailTabs(titles: List<String>, selected: Int, scrolled: Boolean, onSelect: (Int) -> Unit) {
    val backdrop = LocalGlassBackdrop.current
    val modifier = Modifier.fillMaxWidth().padding(horizontal = BottomSheetDefaults.insideMargin.width).padding(bottom = 12.dp)
    if (backdrop != null) {
        GlassSegmentedTabRow(
            tabs = titles, selectedIndex = selected, onSelect = onSelect, backdrop = backdrop,
            surfaceAlpha = if (scrolled) 1f else 0f, modifier = modifier,
        )
    } else {
        TabRow(tabs = titles, selectedTabIndex = selected, onTabSelected = onSelect, modifier = modifier)
    }
}

@Composable
private fun DetailPage(scroll: ScrollState, padding: PaddingValues, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().fillMaxHeight().verticalScroll(scroll).padding(padding)
            .padding(horizontal = BottomSheetDefaults.insideMargin.width).padding(bottom = 16.dp),
    ) { content() }
}

@Composable
private fun DetailOverview(state: PerformanceState, reportContext: PerformanceReportContext?) {
    DetailGroup(stringResource(R.string.performance_results)) {
        BasicComponent(
            title = state.plan.taskSummary(),
            summary = when (state) {
                is PerformanceState.Interrupted -> stringResource(state.reason.summaryRes())
                is PerformanceState.Cancelled -> stringResource(R.string.performance_cancelled)
                else -> null
            },
        )
        PerformanceResultSummary(state)
    }
    DetailGroup(stringResource(R.string.performance_details_information)) {
        BasicComponent(title = stringResource(R.string.performance_details_started), summary = performanceTimestamp(reportContext?.startedAt))
        BasicComponent(title = stringResource(R.string.performance_details_ended), summary = performanceTimestamp(reportContext?.endedAt))
        reportContext?.elapsedMs?.let { elapsed ->
            val seconds = elapsed / 1_000L
            BasicComponent(
                title = stringResource(R.string.performance_details_elapsed),
                summary = if (seconds >= 60) stringResource(R.string.performance_minutes_seconds, (seconds / 60).toInt(), (seconds % 60).toInt())
                    else stringResource(R.string.performance_seconds, seconds.toInt()),
            )
        }
        reportContext?.appIdentity?.let { identity ->
            BasicComponent(title = stringResource(R.string.performance_details_app_build), summary = "${identity.version} · ${identity.build}")
        }
        state.plan.protocol?.let { protocol ->
            BasicComponent(
                title = stringResource(R.string.performance_duration),
                summary = stringResource(R.string.performance_round_duration, protocol.preparationSeconds, protocol.duration.seconds, state.plan.mode.rounds),
            )
        }
    }
    DetailGroup(stringResource(R.string.performance_cpu_scope_title)) {
        BasicComponent(summary = stringResource(R.string.performance_cpu_scope_summary))
    }
}

@Composable
internal fun performanceTimestamp(raw: String?): String {
    val context = LocalContext.current
    val locale = Locale.getDefault()
    val skeleton = if (DateFormat.is24HourFormat(context)) "yMdHms" else "yMdhms"
    val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
    return raw?.let {
        runCatching { OffsetDateTime.parse(it).format(DateTimeFormatter.ofPattern(pattern, locale)) }.getOrNull()
    } ?: stringResource(R.string.performance_unavailable)
}

@Composable
private fun DetailRound(round: PerformanceRound, scenario: PerformanceScenario) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        BasicComponent(
            title = stringResource(R.string.performance_round_status),
            summary = round.issue?.let { stringResource(it.summaryRes()) }
                ?: stringResource(if (round.outcome is CpuOutcome.Measured) R.string.performance_round_measured else R.string.performance_cpu_failed),
        )
    }
    DetailGroup(stringResource(R.string.performance_cpu_title)) { PerformanceFinishedOutcome(round.outcome) }
    DetailGroup(stringResource(R.string.performance_activity_title)) {
        ModuleActivityRows(round.activity)
        if (scenario == PerformanceScenario.CONTROL_CENTER) CcVisibilityRow(round.activity)
    }
    DetailGroup(stringResource(R.string.performance_environment_title)) { RoundEnvironmentRows(round) }
}

@Composable
private fun DetailGroup(title: String, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    // The page already supplies the sheet's 12dp outer gutter; align to the card's content.
    SmallTitle(title, modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp, 8.dp))
    GlassCard(modifier = Modifier.fillMaxWidth(), content = content)
}
