package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
import com.chaners.guiyuan.system.TraceCaptureStatus
import com.chaners.guiyuan.system.TraceFileStatus
import com.chaners.guiyuan.system.TraceStopReason
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal fun PerformanceState.recordedRounds(): List<PerformanceRound> = when (this) {
    is PerformanceState.Finished -> rounds
    is PerformanceState.Cancelled -> rounds
    is PerformanceState.Interrupted -> rounds
    else -> emptyList()
}

@Composable
internal fun PerformanceTraceSummary(state: PerformanceState) {
    val rounds = state.recordedRounds()
    if (state.plan.mode == PerformanceMode.QUICK) {
        TraceResultRow(rounds.firstOrNull()?.trace)
    } else {
        val saved = rounds.mapNotNull { it.trace?.takeIf { receipt -> receipt.valid() && receipt.status == TraceCaptureStatus.SAVED } }
        val statuses = rememberTraceStatuses(saved)
        val available = saved.count { statuses[requireNotNull(it.savedName)] == TraceFileStatus.PRESENT }
        val missing = saved.count { statuses[requireNotNull(it.savedName)] == TraceFileStatus.MISSING }
        MetricBlock(R.string.performance_trace_result) {
            MetricPairs(listOf(
                R.string.performance_metric_trace_saved_count to stringResource(R.string.performance_round_count, saved.size, rounds.size),
                R.string.performance_metric_trace_available_count to available.toString(),
                R.string.performance_metric_trace_missing_count to missing.toString(),
                R.string.performance_metric_trace_unknown_count to (saved.size - available - missing).toString(),
            ))
        }
    }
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

@Composable
internal fun TraceResultRow(receipt: com.chaners.guiyuan.system.PerfettoTraceReceipt?, detailed: Boolean = false) {
    val accepted = receipt?.takeIf { it.valid() }
    val failure = when (accepted?.status) {
        TraceCaptureStatus.SAVED -> null
        TraceCaptureStatus.START_FAILED -> R.string.performance_trace_start_failed
        TraceCaptureStatus.START_REJECTED -> R.string.performance_trace_start_rejected
        TraceCaptureStatus.PROCESS_FAILED -> R.string.performance_trace_process_failed
        TraceCaptureStatus.TIMED_OUT -> R.string.performance_trace_timed_out
        TraceCaptureStatus.INVALID_OUTPUT -> R.string.performance_trace_invalid
        TraceCaptureStatus.TOO_LARGE -> R.string.performance_trace_too_large
        TraceCaptureStatus.SAVE_FAILED -> R.string.performance_trace_save_failed
        null -> R.string.performance_trace_unavailable
    }
    if (accepted?.status == TraceCaptureStatus.SAVED) {
        SavedTraceFileRow(accepted, detailed)
        TraceEvidenceNotes(accepted, detailed)
    } else {
        BasicComponent(
            title = stringResource(R.string.performance_trace_result),
            summary = stringResource(R.string.performance_trace_not_saved, stringResource(requireNotNull(failure))),
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_warning) },
        )
        if (accepted?.status == TraceCaptureStatus.START_REJECTED) {
            CheckNote(stringResource(R.string.performance_trace_start_rejected_note))
        }
    }
}

@Composable
private fun TraceEvidenceNotes(accepted: com.chaners.guiyuan.system.PerfettoTraceReceipt, detailed: Boolean) {
    val evidence = accepted.inspection
    when (accepted.stopReason) {
        TraceStopReason.NATIVE_ENDED -> CheckNote(stringResource(R.string.performance_trace_native_ended))
        TraceStopReason.ATTACH_UNAVAILABLE -> CheckNote(stringResource(R.string.performance_trace_attach_unavailable))
        else -> Unit
    }
    if (accepted.stopReason == TraceStopReason.FLUSH_FAILED || evidence?.finalFlushFailed == true ||
        evidence?.slowFlushReported == true || (evidence?.failedFlushes ?: 0L) > 0L
    ) {
        CheckNote(stringResource(R.string.performance_trace_flush_failed))
    }
    if (detailed && evidence != null) {
        TraceInspectionRows(evidence)
    }
    if (!detailed && evidence?.lossReported == true) CheckNote(stringResource(R.string.performance_trace_loss_detected))
    if (evidence?.scanComplete == true && (evidence.ftraceBundles == 0L || evidence.frameTimelinePackets == 0L)) {
        CheckNote(stringResource(R.string.performance_trace_sources_missing))
    }
    if (evidence?.scanComplete != true) CheckNote(stringResource(R.string.performance_trace_completeness_unverified))
}

@Composable
private fun traceSpan(ms: Long?): String = ms?.let {
    stringResource(R.string.performance_metric_span_seconds, it / 1000.0)
} ?: stringResource(R.string.performance_unavailable)

@Composable
private fun TraceInspectionRows(evidence: com.chaners.guiyuan.system.PerfettoTraceInspection) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp + PerformanceMetricStart, end = 16.dp, top = 8.dp, bottom = 8.dp)) {
        MetricPairs(listOf(
            R.string.performance_metric_ftrace_span to traceSpan(evidence.ftraceEventSpanMs),
            R.string.performance_metric_frame_span to traceSpan(evidence.framePacketSpanMs),
            R.string.performance_metric_trace_loss to stringResource(
                when {
                    evidence.lossReported -> R.string.performance_metric_loss_detected
                    evidence.scanComplete -> R.string.performance_metric_loss_not_detected
                    else -> R.string.performance_unavailable
                },
            ),
        ))
    }
}
