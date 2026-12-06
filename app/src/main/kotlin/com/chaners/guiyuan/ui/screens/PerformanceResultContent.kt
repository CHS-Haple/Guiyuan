package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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
import com.chaners.guiyuan.system.ModulePathFinding
import com.chaners.guiyuan.system.TraceCaptureStatus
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

/** Module-owned evidence first; the existing resource summary is retained in details. */
@Composable
internal fun PerformanceResultSummary(state: PerformanceState) {
    if (state.plan.requestsTrace) PerformanceTraceSummary(state)
    PerformanceModuleSummary(state)
}

@Composable
internal fun PerformanceTraceSummary(state: PerformanceState) {
    val rounds = state.recordedRounds()
    if (state.plan.mode == PerformanceMode.QUICK) {
        TraceResultRow(rounds.firstOrNull()?.trace)
    } else {
        val saved = rounds.count { it.trace?.takeIf { receipt -> receipt.valid() }?.status == TraceCaptureStatus.SAVED }
        DetailSummaryRow(R.string.performance_trace_result, stringResource(R.string.performance_trace_saved_count, saved, rounds.size))
    }
}

@Composable
internal fun PerformanceModuleSummary(state: PerformanceState) {
    val evidence = performanceFindings(state)
    if (evidence == null) {
        val failures = state.recordedRounds().mapNotNull { (it.activity as? ModuleActivityOutcome.Unavailable)?.reason }
        val sharedFailure = failures.distinct().singleOrNull()?.takeIf { failures.size == state.recordedRounds().size }
        DetailSummaryRow(
            R.string.performance_findings_unavailable,
            stringResource(sharedFailure?.summaryRes() ?: R.string.performance_findings_unavailable_note),
        )
        return
    }
    FindingTimingRow(R.string.performance_model_timing, evidence.model)
    FindingTimingRow(R.string.performance_draw_timing, evidence.draw)
    DetailValueRow(
        R.string.performance_avoided_visibility,
        evidence.avoidedVisibilityInvalidations?.let { stringResource(R.string.performance_findings_count, it) }
            ?: stringResource(R.string.performance_unavailable),
    )
    val summary = (state.recordedRounds().singleOrNull()?.activity as? ModuleActivityOutcome.Measured)?.value?.summary
    if (summary != null) {
        val slow = summary.slowPaths?.takeIf { it.valid(summary.observedUntilElapsedMs - summary.observedFromElapsedMs) }
        DetailValueRow(R.string.performance_slow_paths,
            slow?.let { stringResource(R.string.performance_findings_count, it.eligibleCount) }
                ?: stringResource(R.string.performance_unavailable))
    }
    if (state.plan.protocol?.manual != true) CheckNote(stringResource(R.string.performance_findings_scope, evidence.observedRounds))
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
            MetricPairs(listOf(R.string.performance_metric_samples to finding.samples.toString()))
        }
    }
}

@Composable
internal fun OverviewResourceRows(state: PerformanceState) {
    // Endpoint snapshots belong to one round; do not mix them into a multi-round aggregate.
    val round = state.recordedRounds().singleOrNull()?.takeIf { it.issue == null } ?: return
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
    val single = rounds.singleOrNull()?.takeIf { it.issue == null }?.outcome as? CpuOutcome.Measured
    val measured = if (state.plan.mode == PerformanceMode.QUICK) single?.value?.coreEquivalentPercent else null
    val value = stats?.median ?: measured
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SemanticLeadingIcon(performanceDetailIcon(R.string.performance_cpu_equivalent))
                    Text(
                        stringResource(R.string.performance_cpu_equivalent),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Text(
                    value?.let(::formatPercent) ?: stringResource(R.string.performance_unavailable),
                    style = if (value != null) MiuixTheme.textStyles.title1 else MiuixTheme.textStyles.headline1,
                )
                if (value != null) {
                    Text(
                        stringResource(if (stats != null) R.string.performance_result_median else R.string.performance_result_single),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            if (state.plan.protocol?.manual != true) {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.performance_recorded_rounds),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Text(
                        stringResource(R.string.performance_round_count, rounds.size, state.plan.mode.rounds),
                        style = MiuixTheme.textStyles.title3,
                    )
                }
            }
        }
        if (stats != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ResultRangeValue(stringResource(R.string.performance_result_min), formatPercent(stats.min))
                ResultRangeValue(stringResource(R.string.performance_result_max), formatPercent(stats.max), Alignment.End)
            }
        }
    }
}

@Composable
private fun ResultRangeValue(label: String, value: String, alignment: Alignment.Horizontal = Alignment.Start) {
    Column(horizontalAlignment = alignment, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        Text(value, style = MiuixTheme.textStyles.headline1)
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
    BasicComponent(
        title = stringResource(R.string.performance_trace_result),
        summary = if (failure == null) stringResource(R.string.performance_trace_saved_size,
            stringResource(R.string.performance_mebibytes, requireNotNull(accepted?.bytes) / 1_048_576.0))
            else stringResource(R.string.performance_trace_not_saved, stringResource(failure)),
        startAction = {
            SemanticLeadingIcon(
                if (failure == null) performanceDetailIcon(R.string.performance_trace_result)
                else R.drawable.ic_material_symbol_warning,
            )
        },
    )
    if (accepted?.status == TraceCaptureStatus.START_REJECTED) {
        CheckNote(stringResource(R.string.performance_trace_start_rejected_note))
    }
    if (accepted?.status == TraceCaptureStatus.SAVED) {
        CheckNote(stringResource(R.string.performance_trace_directory))
        if (detailed) CheckNote(stringResource(R.string.performance_trace_filename, requireNotNull(accepted.savedName)))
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
}

@Composable
private fun traceSpan(ms: Long?): String = ms?.let {
    stringResource(R.string.performance_metric_span_seconds, it / 1000.0)
} ?: stringResource(R.string.performance_unavailable)

@Composable
private fun TraceInspectionRows(evidence: com.chaners.guiyuan.system.PerfettoTraceInspection) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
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
