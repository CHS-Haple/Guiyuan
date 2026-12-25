package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerformanceMode
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.system.TraceCaptureStatus
import com.chaners.guiyuan.system.TraceFileStatus
import com.chaners.guiyuan.system.TraceStopReason
import top.yukonga.miuix.kmp.basic.BasicComponent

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
