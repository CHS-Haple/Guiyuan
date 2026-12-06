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
    val evidence = performanceFindings(state)
    if (state.plan.requestsTrace) {
        val rounds = state.recordedRounds()
        if (state.plan.mode == PerformanceMode.QUICK) {
            TraceResultRow(rounds.firstOrNull()?.trace)
        } else {
            val saved = rounds.count { it.trace?.takeIf { receipt -> receipt.valid() }?.status == TraceCaptureStatus.SAVED }
            DetailSummaryRow(R.string.performance_trace_result, stringResource(R.string.performance_trace_saved_count, saved, rounds.size))
        }
    }
    if (evidence == null) {
        val failures = state.recordedRounds().mapNotNull { (it.activity as? ModuleActivityOutcome.Unavailable)?.reason }
        val sharedFailure = failures.distinct().singleOrNull()?.takeIf { failures.size == state.recordedRounds().size }
        DetailSummaryRow(
            R.string.performance_findings_unavailable,
            stringResource(sharedFailure?.summaryRes() ?: R.string.performance_findings_unavailable_note),
        )
        return
    }
    DetailSummaryRow(R.string.performance_model_timing, findingTiming(evidence.model))
    DetailSummaryRow(R.string.performance_draw_timing, findingTiming(evidence.draw))
    DetailSummaryRow(
        R.string.performance_avoided_visibility,
        evidence.avoidedVisibilityInvalidations?.let { stringResource(R.string.performance_findings_count, it) }
            ?: stringResource(R.string.performance_unavailable),
    )
    if (state.plan.protocol?.manual != true) CheckNote(stringResource(R.string.performance_findings_scope, evidence.observedRounds))
}

@Composable
private fun findingTiming(finding: ModulePathFinding?): String = when {
    finding == null -> stringResource(R.string.performance_unavailable)
    finding.samples == 0L -> stringResource(R.string.performance_timing_no_samples)
    else -> stringResource(
        R.string.performance_findings_timing, finding.samples,
        finding.totalNs / 1_000_000.0, finding.longestNs / 1_000_000.0,
    )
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
        summary = if (failure == null) stringResource(R.string.performance_trace_saved, requireNotNull(accepted?.savedName))
            else stringResource(R.string.performance_trace_not_saved, stringResource(failure)),
        startAction = {
            SemanticLeadingIcon(
                if (failure == null) R.drawable.ic_material_symbol_file_open
                else R.drawable.ic_material_symbol_warning,
            )
        },
    )
    if (accepted?.status == TraceCaptureStatus.START_REJECTED) {
        CheckNote(stringResource(R.string.performance_trace_start_rejected_note))
    }
    if (accepted?.status == TraceCaptureStatus.SAVED) {
        CheckNote(stringResource(R.string.performance_trace_directory))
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
        if (detailed) {
            evidence?.ftraceEventSpanMs?.let {
                CheckNote(stringResource(R.string.performance_trace_ftrace_span, it.toDouble() / 1_000.0))
            }
            evidence?.framePacketSpanMs?.let {
                CheckNote(stringResource(R.string.performance_trace_frame_span, it.toDouble() / 1_000.0))
            }
        }
        if (evidence?.lossReported == true) CheckNote(stringResource(R.string.performance_trace_loss_detected))
        if (evidence?.scanComplete == true && (evidence.ftraceBundles == 0L || evidence.frameTimelinePackets == 0L)) {
            CheckNote(stringResource(R.string.performance_trace_sources_missing))
        }
        if (evidence?.scanComplete != true) CheckNote(stringResource(R.string.performance_trace_completeness_unverified))
    }
}
