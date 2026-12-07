package com.chaners.guiyuan.ui.screens

import android.text.format.DateFormat
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.ModuleActivityOutcome
import com.chaners.guiyuan.system.PerformanceMode
import com.chaners.guiyuan.system.PerformanceReportContext
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.ui.LocalGlassBackdrop
import com.chaners.guiyuan.ui.components.UiOverlayBottomSheet
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class PerformanceDetailsData(
    val state: PerformanceState,
    val reportContext: PerformanceReportContext?,
    val report: PerformanceReportActions,
    val deletion: ReportMenuDeletion?,
)

/** One overview and one page per recorded round, following the upstream sheet/pager pattern. */
@Composable
internal fun PerformanceDetailsSheet(
    show: Boolean,
    data: PerformanceDetailsData,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    val (state, reportContext, report, deletion) = data
    val rounds = state.recordedRounds()
    val sharedModuleBuild = commonRuntimeBuild(rounds)
    val titles = listOf(stringResource(R.string.performance_details_overview)) + rounds.mapIndexed { index, _ ->
        if (state.plan.mode == PerformanceMode.QUICK) stringResource(R.string.performance_details_data)
        else stringResource(R.string.performance_round_number, index + 1)
    }
    val pager = rememberPagerState { titles.size }
    val scrolls = titles.indices.map { index -> key(index) { rememberScrollState() } }
    val scope = rememberCoroutineScope()
    var selection by remember(state) { mutableStateOf<DetailSelection?>(null) }
    var showCategory by remember(state) { mutableStateOf(false) }
    val sheetColor = MiuixTheme.colorScheme.surface
    val sheetBackdrop = if (isRuntimeShaderSupported()) {
        rememberLayerBackdrop(onDrawUnderlay = { drawRect(sheetColor) })
    } else null
    val detailBackdrop = if (sheetBackdrop != null) {
        rememberLayerBackdrop(onDrawUnderlay = { drawRect(sheetColor) })
    } else null
    val openCategory: (DetailSelection) -> Unit = { request ->
        if (selection == null) {
            selection = request
            showCategory = true
        }
    }
    LaunchedEffect(show, state) {
        if (show) {
            selection = null
            showCategory = false
            pager.scrollToPage(0)
            scrolls.forEach { it.scrollTo(0) }
        } else {
            showCategory = false
        }
    }
    UiOverlayBottomSheet(
        show = show,
        modifier = Modifier.fillMaxHeight(0.85f)
            .then(if (sheetBackdrop != null) Modifier.layerBackdrop(sheetBackdrop) else Modifier),
        title = stringResource(R.string.performance_details),
        backgroundColor = MiuixTheme.colorScheme.surface,
        progressiveBlur = true,
        scrollOffset = {
            scrolls[pager.currentPage.coerceIn(scrolls.indices)].value.toFloat()
        },
        // Keep the parent mounted and protected until the native child sheet finishes hiding.
        allowDismiss = selection == null,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
        startAction = { progressive -> PerformanceDetailClose(progressive, onDismiss) },
        endAction = { progressive ->
            PerformanceDetailMore(
                progressive, report, sheetBackdrop,
                scrolls[pager.currentPage.coerceIn(scrolls.indices)].value > 0,
                deletion,
            )
        },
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
                if (page == 0) DetailOverview(state, reportContext, sharedModuleBuild) { category ->
                    openCategory(DetailSelection(0, category))
                }
                else DetailRoundMenu(rounds[page - 1], state.plan.requestsTrace) { category ->
                    openCategory(DetailSelection(page - 1, category))
                }
            }
        }
    }

    // Both sibling sheets sample the original page, not an already tinted sheet.
    // Each sheet still records its own local backdrop for its report menu.
    val selected = selection
    PerformanceCategorySheet(
        selected = selected?.let { request ->
            rounds.getOrNull(request.roundIndex)?.let { round ->
                PerformanceCategoryData(request.category, round, sharedModuleBuild == null, show && showCategory)
            }
        },
        data = data,
        detailBackdrop = detailBackdrop,
        onDismiss = { showCategory = false },
        onDismissFinished = {
            if (!showCategory && selection == selected) selection = null
        },
    )
}

@Composable
private fun DetailTabs(titles: List<String>, selected: Int, scrolled: Boolean, onSelect: (Int) -> Unit) {
    val backdrop = LocalGlassBackdrop.current
    val modifier = Modifier.fillMaxWidth().padding(horizontal = BottomSheetDefaults.insideMargin.width).padding(bottom = 12.dp)
    if (backdrop != null) {
        GlassSegmentedTabRow(
            tabs = titles, selectedIndex = selected, onSelect = onSelect, backdrop = backdrop,
            surfaceAlpha = if (scrolled) 1f else 0f,
            trackColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f), modifier = modifier,
        )
    } else {
        TabRow(tabs = titles, selectedTabIndex = selected, onTabSelected = onSelect, modifier = modifier)
    }
}

@Composable
internal fun DetailPage(scroll: ScrollState, padding: PaddingValues, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().fillMaxHeight().verticalScroll(scroll).padding(padding)
            .padding(horizontal = BottomSheetDefaults.insideMargin.width).navigationBarsPadding().padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

@Composable
private fun DetailOverview(
    state: PerformanceState,
    reportContext: PerformanceReportContext?,
    sharedModuleBuild: String?,
    onOpen: (RoundCategory) -> Unit,
) {
    OverviewStatus(state, reportContext)
    val single = state.recordedRounds().singleOrNull()
    OverviewModuleActivity(state, single, onOpen)
    DetailGroup(stringResource(R.string.performance_cpu_title)) {
        PerformanceResourceSummary(state)
        OverviewResourceRows(state)
        if (single != null) CategoryEntry(RoundCategory.RESOURCES, onOpen)
    }
    if (state.plan.requestsTrace) DetailGroup(stringResource(R.string.performance_system_trace)) { PerformanceTraceSummary(state) }
    OverviewTestInformation(state, reportContext, single)
    if (single != null) DetailGroup {
        CategoryEntry(RoundCategory.ENVIRONMENT, onOpen)
    }
    if (state.recordedRounds().any { it.hasEnvironmentVariation }) {
        CheckNote(stringResource(R.string.performance_environment_recorded_note))
    }
    DetailGroup(stringResource(R.string.section_device_system)) {
        DetailIdentityRows(reportContext, sharedModuleBuild)
    }
    Text(
        text = stringResource(R.string.performance_details_scope_note),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

@Composable
private fun OverviewStatus(state: PerformanceState, reportContext: PerformanceReportContext?) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        BasicComponent(
            title = state.plan.taskSummary(),
            startAction = { SemanticLeadingIcon(performanceTerminalIcon(state)) },
            summary = when (state) {
                is PerformanceState.Interrupted -> stringResource(state.reason.summaryRes())
                is PerformanceState.Cancelled -> stringResource(R.string.performance_cancelled)
                is PerformanceState.Finished -> stringResource(R.string.performance_finished)
                else -> null
            },
            endActions = {
                reportContext?.elapsedMs?.let {
                    Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                        Text(stringResource(R.string.performance_details_elapsed), style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        Text(stringResource(R.string.performance_metric_elapsed_seconds, it / 1000.0),
                            style = MiuixTheme.textStyles.title4)
                    }
                }
            },
        )
    }
}

@Composable
private fun OverviewModuleActivity(
    state: PerformanceState,
    single: PerformanceRound?,
    onOpen: (RoundCategory) -> Unit,
) {
    val summary = (single?.activity as? ModuleActivityOutcome.Measured)?.value?.summary
    DetailGroup(stringResource(R.string.performance_activity_title)) {
        if (summary != null) {
            OverviewActivityRows(summary)
            CategoryEntry(RoundCategory.TIMING, onOpen)
            val slow = summary.slowPaths?.takeIf {
                it.valid(summary.observedUntilElapsedMs - summary.observedFromElapsedMs)
            }
            CategoryEntry(RoundCategory.SLOW, onOpen, slow?.let {
                stringResource(R.string.performance_findings_count, it.eligibleCount)
            } ?: stringResource(R.string.performance_unavailable))
        } else {
            PerformanceModuleSummary(state)
        }
    }
}

@Composable
private fun OverviewTestInformation(
    state: PerformanceState,
    reportContext: PerformanceReportContext?,
    single: PerformanceRound?,
) {
    DetailGroup(stringResource(R.string.performance_details_information)) {
        DetailSummaryRow(
            titleRes = R.string.performance_details_started,
            summary = performanceTimestamp(reportContext?.startedAt),
        )
        DetailSummaryRow(
            titleRes = R.string.performance_details_ended,
            summary = performanceTimestamp(reportContext?.endedAt),
        )
        (single?.outcome as? com.chaners.guiyuan.system.CpuOutcome.Measured)?.value?.let { value ->
            DetailValueRow(R.string.performance_actual_window, stringResource(R.string.performance_milliseconds, value.elapsedMs))
        }
        state.plan.protocol?.let { protocol ->
            if (protocol.manual) {
                DetailSummaryRow(R.string.performance_completion_mode, stringResource(R.string.performance_manual_end))
            } else {
                DetailSummaryRow(
                    titleRes = R.string.performance_sampling_plan,
                    summary = stringResource(R.string.performance_round_duration, protocol.preparationSeconds, requireNotNull(protocol.duration).seconds, state.plan.mode.rounds),
                )
            }
        }
    }
}

@Composable
private fun DetailIdentityRows(context: PerformanceReportContext?, sharedModuleBuild: String?) {
    val unavailable = stringResource(R.string.performance_unavailable)
    val identity = context?.appIdentity
    DetailSummaryRow(
        titleRes = R.string.performance_details_app_build,
        summary = identity?.let { fullAppVersion(it.version, it.build) } ?: unavailable,
    )
    if (sharedModuleBuild != null && sharedModuleBuild != identity?.build) {
        DetailSummaryRow(
            titleRes = R.string.performance_activity_runtime,
            summary = sharedModuleBuild,
        )
    }
    val env = context?.device
    if (env == null) {
        BasicComponent(
            summary = stringResource(R.string.performance_details_device_unavailable),
            startAction = { SemanticLeadingIcon(performanceDetailIcon(R.string.device_name_label)) },
        )
    } else {
        DetailSummaryRow(
            titleRes = R.string.device_name_label,
            summary = deviceIdentityLabel(env, unavailable),
        )
        DetailSummaryRow(
            titleRes = R.string.android_version_label,
            summary = androidIdentityLabel(env, unavailable),
        )
        DetailSummaryRow(
            titleRes = R.string.os_version_label,
            summary = env.osVersion.ifBlank { unavailable },
        )
        DetailSummaryRow(
            titleRes = R.string.performance_details_systemui_version,
            summary = env.sysUiVersion.ifBlank { unavailable },
        )
    }
}

/** A missing round or mismatched runtime identity cannot be presented as a shared version. */
private fun commonRuntimeBuild(rounds: List<PerformanceRound>): String? {
    val builds = rounds.map { (it.activity as? ModuleActivityOutcome.Measured)?.value?.runtimeBuild?.takeIf(String::isNotBlank) }
    return builds.distinct().singleOrNull()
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

private data class DetailSelection(val roundIndex: Int, val category: RoundCategory)

@Composable
internal fun DetailGroup(title: String? = null, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column {
        if (title != null) {
            SmallTitle(title, modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp, 8.dp))
        }
        GlassCard(modifier = Modifier.fillMaxWidth(), content = content)
    }
}
