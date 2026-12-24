package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.CpuOutcome
import com.chaners.guiyuan.system.ModuleActivityOutcome
import com.chaners.guiyuan.system.PerformanceMode
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.system.cpuRepeatability
import com.chaners.guiyuan.system.performanceFindings
import com.chaners.guiyuan.system.singleRoundFindings
import com.chaners.guiyuan.system.ModulePathFinding
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal fun PerformanceState.recordedRounds(): List<PerformanceRound> = when (this) {
    is PerformanceState.Finished -> rounds
    is PerformanceState.Cancelled -> rounds
    is PerformanceState.Interrupted -> rounds
    else -> emptyList()
}

@Composable
internal fun PerformanceModuleSummary(state: PerformanceState) {
    val rounds = state.recordedRounds()
    val summary = (rounds.singleOrNull()?.activity as? ModuleActivityOutcome.Measured)?.value?.summary
    val combined = performanceFindings(state)
    val evidence = combined ?: rounds.singleOrNull()?.let(::singleRoundFindings)
    if (evidence == null) {
        ModuleObservationAvailability(state, rounds)
        return
    }
    FindingTimingRow(R.string.performance_model_timing, evidence.model)
    FindingTimingRow(R.string.performance_draw_timing, evidence.draw)
    DetailValueRow(
        R.string.performance_avoided_visibility,
        evidence.avoidedVisibilityInvalidations?.let { stringResource(R.string.performance_findings_count, it) }
            ?: stringResource(R.string.performance_unavailable),
    )
    if (summary != null) SlowPathSummary(summary)
    if (combined == null) {
        CheckNote(stringResource(R.string.performance_findings_single_observation))
    } else if (state.plan.protocol?.manual != true) {
        CheckNote(stringResource(R.string.performance_findings_scope, evidence.observedRounds))
    }
}

@Composable
private fun ModuleObservationAvailability(state: PerformanceState, rounds: List<PerformanceRound>) {
    val measured = rounds.count { it.activity is ModuleActivityOutcome.Measured }
    if (measured > 0) {
        DetailSummaryRow(R.string.performance_activity_title,
            stringResource(R.string.performance_findings_partial, measured, state.plan.mode.rounds))
    } else {
        val failures = rounds.mapNotNull { (it.activity as? ModuleActivityOutcome.Unavailable)?.reason }
        val sharedFailure = failures.distinct().singleOrNull()?.takeIf { failures.size == rounds.size }
        DetailSummaryRow(R.string.performance_findings_unavailable,
            stringResource(sharedFailure?.summaryRes() ?: R.string.performance_findings_unavailable_note))
    }
}

@Composable
private fun SlowPathSummary(summary: com.chaners.guiyuan.performance.ActivitySummary) {
    val slow = summary.slowPaths?.takeIf { it.valid(summary.observedUntilElapsedMs - summary.observedFromElapsedMs) }
    DetailValueRow(R.string.performance_slow_paths,
        slow?.let { stringResource(R.string.performance_findings_count, it.eligibleCount) }
            ?: stringResource(R.string.performance_unavailable))
}

@Composable
private fun FindingTimingRow(titleRes: Int, finding: ModulePathFinding?) {
    if (finding == null || finding.samples == 0L) {
        DetailSummaryRow(titleRes, stringResource(
            if (finding == null) R.string.performance_unavailable else R.string.performance_timing_no_samples,
        ))
        return
    }
    MetricBlock(titleRes) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricGrid(listOf(
                R.string.performance_metric_total to timingMilliseconds(finding.totalNs.toDouble()),
                R.string.performance_metric_max to timingMilliseconds(finding.longestNs.toDouble()),
            ), prominent = true)
            MetricCaption(stringResource(R.string.performance_metric_sample_caption, finding.samples))
        }
    }
}

@Composable
internal fun OverviewResourceRows(state: PerformanceState) {
    // Endpoint snapshots belong to one round; do not mix them into a multi-round aggregate.
    val round = state.recordedRounds().singleOrNull() ?: return
    val value = (round.outcome as? CpuOutcome.Measured)?.value ?: return
    MemoryMetricBlock(value)
    DetailValueRow(R.string.performance_threads, stringResource(R.string.performance_before_after,
        value.threadsBefore?.toString() ?: stringResource(R.string.performance_unavailable),
        value.threadsAfter?.toString() ?: stringResource(R.string.performance_unavailable)))
}

/** Display only supported CPU aggregate evidence; incomplete series never imply repeatability. */
@Composable
internal fun PerformanceResourceSummary(state: PerformanceState) {
    val rounds = state.recordedRounds()
    val stats = if (state is PerformanceState.Finished) cpuRepeatability(state.plan, rounds) else null
    val single = rounds.singleOrNull()?.outcome as? CpuOutcome.Measured
    val measured = single?.value?.coreEquivalentPercent
    val value = stats?.median ?: measured
    MetricBlock(R.string.performance_cpu_equivalent) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(value?.let(::formatPercent) ?: stringResource(R.string.performance_unavailable),
                style = if (value != null) MiuixTheme.textStyles.title1 else MiuixTheme.textStyles.body1)
            if (stats != null) {
                MetricNote(R.string.performance_result_median)
                MetricGrid(listOf(
                    R.string.performance_result_min to formatPercent(stats.min),
                    R.string.performance_result_max to formatPercent(stats.max),
                ))
            }
            if (stats == null && state.plan.mode == PerformanceMode.STANDARD && rounds.any { it.outcome is CpuOutcome.Measured }) {
                MetricNote(R.string.performance_cpu_series_not_combined)
            }
            if (state.plan.protocol?.manual != true) {
                MetricPairs(listOf(R.string.performance_recorded_rounds to
                    stringResource(R.string.performance_round_count, rounds.size, state.plan.mode.rounds)))
            }
        }
    }
}
