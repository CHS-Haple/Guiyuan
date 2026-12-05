package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.CpuFailure
import com.chaners.guiyuan.system.CpuMeasurement
import com.chaners.guiyuan.system.CpuOutcome
import com.chaners.guiyuan.system.ModuleActivityFailure
import com.chaners.guiyuan.system.ModuleActivityOutcome
import com.chaners.guiyuan.system.PerformanceMode
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.system.activityRate
import com.chaners.guiyuan.system.cpuRepeatability
import com.chaners.guiyuan.system.measuredWindowOverlap
import com.chaners.guiyuan.ui.components.UiOverlayBottomSheet
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal fun PerformanceState.recordedRounds(): List<PerformanceRound> = when (this) {
    is PerformanceState.Finished -> rounds
    is PerformanceState.Cancelled -> rounds
    is PerformanceState.Interrupted -> rounds
    else -> emptyList()
}

@Composable
internal fun PerformanceResultSummary(state: PerformanceState) {
    val rounds = state.recordedRounds()
    BasicComponent(
        title = stringResource(R.string.performance_recorded_rounds),
        summary = stringResource(R.string.performance_round_count, rounds.size, state.plan.mode.rounds),
        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_fact_check) },
    )
    val stats = if (state is PerformanceState.Finished) cpuRepeatability(state.plan, rounds) else null
    val single = rounds.singleOrNull()?.takeIf { it.issue == null }?.outcome as? CpuOutcome.Measured
    if (stats != null) {
        BasicComponent(
            title = stringResource(R.string.performance_cpu_equivalent),
            summary = stringResource(R.string.performance_repeatability_value, formatPercent(stats.median), formatPercent(stats.min), formatPercent(stats.max)),
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_speed) },
        )
    } else if (state.plan.mode == PerformanceMode.QUICK && single != null) {
        BasicComponent(
            title = stringResource(R.string.performance_cpu_equivalent),
            summary = single.value.coreEquivalentPercent?.let(::formatPercent) ?: stringResource(R.string.performance_unavailable),
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_speed) },
        )
    } else if (rounds.isNotEmpty()) {
        BasicComponent(
            title = stringResource(R.string.performance_cpu_equivalent),
            summary = stringResource(R.string.performance_unavailable),
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_speed) },
        )
    }
}

@Composable
internal fun PerformanceDetailsSheet(
    show: Boolean,
    rounds: List<PerformanceRound>,
    scenario: PerformanceScenario,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(show) { if (show) scroll.scrollTo(0) }
    val scrollOffset = remember(scroll) { { scroll.value.toFloat() } }
    UiOverlayBottomSheet(
        show = show,
        modifier = Modifier.fillMaxHeight(0.85f),
        title = stringResource(R.string.performance_details),
        backgroundColor = MiuixTheme.colorScheme.surface,
        progressiveBlur = true,
        scrollOffset = scrollOffset,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(scroll).padding(padding)
                .padding(horizontal = BottomSheetDefaults.insideMargin.width).padding(bottom = 12.dp),
        ) {
            rounds.forEachIndexed { index, round ->
                SmallTitle(stringResource(R.string.performance_round_number, index + 1))
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        title = stringResource(R.string.performance_round_status),
                        summary = round.issue?.let { stringResource(it.summaryRes()) }
                            ?: stringResource(if (round.outcome is CpuOutcome.Measured) R.string.performance_round_measured else R.string.performance_cpu_failed),
                    )
                }
                SmallTitle(stringResource(R.string.performance_cpu_title))
                Card(modifier = Modifier.fillMaxWidth()) { PerformanceFinishedOutcome(round.outcome) }
                SmallTitle(stringResource(R.string.performance_activity_title))
                Card(modifier = Modifier.fillMaxWidth()) { ModuleActivityRows(round.activity) }
                SmallTitle(stringResource(R.string.performance_environment_title))
                Card(modifier = Modifier.fillMaxWidth()) {
                    RoundEnvironmentRows(round)
                    if (scenario == PerformanceScenario.CONTROL_CENTER) CcVisibilityRow(round.activity)
                }
            }
        }
    }
}

@Composable
private fun CcVisibilityRow(activity: ModuleActivityOutcome) {
    val evidence = (activity as? ModuleActivityOutcome.Measured)?.value?.summary?.ccVisibility
    BasicComponent(
        title = stringResource(R.string.performance_cc_visibility),
        summary = if (evidence == null) stringResource(R.string.performance_cc_visibility_unavailable)
        else stringResource(R.string.performance_cc_visibility_value, evidence.visibleHiddenPairs, evidence.receipts),
    )
}

@Composable
private fun RoundEnvironmentRows(round: PerformanceRound) {
    val unavailable = stringResource(R.string.performance_unavailable)
    val before = round.before
    val after = round.after
    val config = when (round.configMatched) {
        true -> R.string.performance_endpoints_match
        false -> R.string.performance_environment_changed
        null -> R.string.performance_unavailable
    }
    BasicComponent(title = stringResource(R.string.performance_app_config), summary = stringResource(config))
    val endpointStatus = when (round.endpointConditionsMatched) {
        false -> R.string.performance_endpoints_changed
        true -> R.string.performance_endpoints_match
        null -> R.string.performance_environment_unverified
    }
    BasicComponent(
        title = stringResource(R.string.performance_environment_title),
        summary = stringResource(endpointStatus),
    )
    BasicComponent(
        title = stringResource(R.string.performance_battery_temperature),
        summary = pair(
            before?.temperatureTenths?.let { stringResource(R.string.performance_temperature_value, it / 10.0) } ?: unavailable,
            after?.temperatureTenths?.let { stringResource(R.string.performance_temperature_value, it / 10.0) } ?: unavailable,
        ),
    )
    BasicComponent(
        title = stringResource(R.string.performance_window_overlap),
        summary = measuredWindowOverlap(
            (round.outcome as? CpuOutcome.Measured)?.value,
            (round.activity as? ModuleActivityOutcome.Measured)?.value?.summary,
        )?.let { stringResource(R.string.performance_milliseconds, it) } ?: unavailable,
    )
}

@Composable
private fun PerformanceFinishedOutcome(outcome: CpuOutcome) {
    when (outcome) {
        is CpuOutcome.Measured -> CpuResultRows(outcome.value)
        is CpuOutcome.Unavailable -> BasicComponent(
            title = stringResource(R.string.performance_cpu_failed),
            summary = stringResource(
                when (outcome.reason) {
                    CpuFailure.READ_UNAVAILABLE -> R.string.performance_cpu_read_failed
                    CpuFailure.PROCESS_RESTARTED -> R.string.performance_cpu_restarted
                    CpuFailure.INVALID_COUNTERS -> R.string.performance_cpu_invalid
                    CpuFailure.TIMING_UNCERTAIN -> R.string.performance_timing_uncertain
                },
            ),
        )
    }
}

@Composable
private fun ModuleActivityRows(outcome: ModuleActivityOutcome) {
    when (outcome) {
        is ModuleActivityOutcome.Unavailable -> BasicComponent(
            title = stringResource(R.string.performance_activity_unavailable),
            summary = stringResource(
                when (outcome.reason) {
                    ModuleActivityFailure.SERVICE_UNAVAILABLE -> R.string.performance_activity_service_unavailable
                    ModuleActivityFailure.LOG_CAPTURE_FAILED -> R.string.performance_activity_log_failed
                    ModuleActivityFailure.LOG_OUTPUT_TRUNCATED -> R.string.performance_activity_log_truncated
                    ModuleActivityFailure.RESULT_NOT_OBSERVED -> R.string.performance_activity_no_evidence
                },
            ),
        )
        is ModuleActivityOutcome.Measured -> {
            val sample = outcome.value
            val summary = sample.summary
            BasicComponent(
                title = stringResource(R.string.performance_activity_runtime),
                summary = sample.runtimeBuild,
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_window),
                summary = stringResource(
                    R.string.performance_milliseconds,
                    sample.summary.observedUntilElapsedMs - sample.summary.observedFromElapsedMs,
                ),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_evaluations),
                summary = activityCount(summary.modelEvaluations, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_model_changes),
                summary = activityCount(summary.modelChanges, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_redraws),
                summary = activityCount(summary.redrawRequests, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_draws),
                summary = activityCount(summary.completedDraws, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
        }
    }
}

@Composable
private fun CpuResultRows(value: CpuMeasurement) {
    val unavailable = stringResource(R.string.performance_unavailable)
    BasicComponent(
        title = stringResource(R.string.performance_cpu_time),
        summary = value.processCpuMs?.let { stringResource(R.string.performance_milliseconds, it) } ?: unavailable,
    )
    BasicComponent(
        title = stringResource(R.string.performance_cpu_equivalent),
        summary = value.coreEquivalentPercent?.let(::formatPercent) ?: unavailable,
    )
    BasicComponent(
        title = stringResource(R.string.performance_cpu_share),
        summary = formatPercent(value.cpuSharePercent),
    )
    BasicComponent(
        title = stringResource(R.string.performance_rss),
        summary = memoryPair(value.rssBeforeBytes, value.rssAfterBytes, unavailable),
    )
    BasicComponent(
        title = stringResource(R.string.performance_threads),
        summary = pair(value.threadsBefore?.toString() ?: unavailable, value.threadsAfter?.toString() ?: unavailable),
    )
    BasicComponent(
        title = stringResource(R.string.performance_actual_window),
        summary = stringResource(R.string.performance_window_value, value.elapsedMs, value.readUncertaintyMs),
    )
}

@Composable
private fun activityCount(count: Long, start: Long, end: Long): String {
    val rate = activityRate(count, start, end) ?: return count.toString()
    return stringResource(R.string.performance_activity_count_rate, count, rate)
}

private fun formatPercent(value: Double): String = String.format(Locale.getDefault(), "%.2f%%", value)

@Composable
private fun memoryPair(before: Long?, after: Long?, unavailable: String): String =
    pair(
        before?.let { stringResource(R.string.performance_mebibytes, it / 1_048_576.0) } ?: unavailable,
        after?.let { stringResource(R.string.performance_mebibytes, it / 1_048_576.0) } ?: unavailable,
    )

@Composable
private fun pair(before: String, after: String): String =
    stringResource(R.string.performance_before_after, before, after)
