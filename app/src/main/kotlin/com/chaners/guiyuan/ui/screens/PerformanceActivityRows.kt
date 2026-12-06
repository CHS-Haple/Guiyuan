package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.performance.ActivityPathTiming
import com.chaners.guiyuan.performance.ActivitySummary
import com.chaners.guiyuan.performance.StateReceiptEvidence
import com.chaners.guiyuan.performance.StatePathTimingEvidence
import com.chaners.guiyuan.performance.StateReceiptCount
import com.chaners.guiyuan.performance.SlowPathEvidence
import com.chaners.guiyuan.system.ModuleActivityFailure
import com.chaners.guiyuan.system.ModuleActivityOutcome
import com.chaners.guiyuan.system.activityRate
import com.chaners.guiyuan.system.activityRelationships

@Composable
internal fun CcVisibilityRow(activity: ModuleActivityOutcome) {
    val evidence = (activity as? ModuleActivityOutcome.Measured)?.value?.summary?.ccVisibility
    DetailSummaryRow(
        titleRes = R.string.performance_cc_visibility,
        summary = if (evidence == null) stringResource(R.string.performance_cc_visibility_unavailable)
        else stringResource(R.string.performance_cc_visibility_value, evidence.visibleHiddenPairs, evidence.receipts),
    )
    val fractions = (activity as? ModuleActivityOutcome.Measured)?.value?.summary?.ccExpansionEvidence
    DetailSummaryRow(
        titleRes = R.string.performance_cc_native_fraction,
        summary = if (fractions == null) stringResource(R.string.performance_cc_native_fraction_unavailable)
        else stringResource(
            R.string.performance_cc_native_fraction_value,
            fractions.fullRangeVisibleHiddenPairs, fractions.fractionReceipts,
        ),
    )
    if (fractions != null) CheckNote(stringResource(R.string.performance_cc_native_fraction_note))
}

@Composable
internal fun ModuleActivityRows(outcome: ModuleActivityOutcome, showRuntimeBuild: Boolean = true, installedBuild: String? = null) {
    when (outcome) {
        is ModuleActivityOutcome.Unavailable -> DetailSummaryRow(
            titleRes = R.string.performance_activity_unavailable,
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
            if (showRuntimeBuild && sample.runtimeBuild != installedBuild) {
                DetailSummaryRow(
                    titleRes = R.string.performance_activity_runtime,
                    summary = sample.runtimeBuild,
                )
            }
            DetailValueRow(
                titleRes = R.string.performance_activity_window,
                value = stringResource(
                    R.string.performance_milliseconds,
                    sample.summary.observedUntilElapsedMs - sample.summary.observedFromElapsedMs,
                ),
            )
            DetailSummaryRow(
                titleRes = R.string.performance_activity_evaluations,
                summary = activityCount(summary.modelEvaluations, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            DetailSummaryRow(
                titleRes = R.string.performance_activity_model_changes,
                summary = activityCount(summary.modelChanges, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            DetailSummaryRow(
                titleRes = R.string.performance_activity_redraws,
                summary = activityCount(summary.redrawRequests, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            DetailSummaryRow(
                titleRes = R.string.performance_activity_draws,
                summary = activityCount(summary.completedDraws, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            ActivityRelationshipRows(summary)
            RedrawEvidenceRows(summary)
            StateReceiptRow(summary.stateReceipts, summary.statePathTiming, summary.observedUntilElapsedMs - summary.observedFromElapsedMs)
            ActivityPathTimingRows(summary)
            SlowPathRow(summary)
            LifecycleStageRow(sample.lifecycleStages?.size)
        }
    }
}

@Composable
private fun RedrawEvidenceRows(summary: ActivitySummary) {
    val evidence = summary.redrawEvidence ?: return
    DetailSummaryRow(
        titleRes = R.string.performance_redraw_sources,
        summary = stringResource(
            R.string.performance_redraw_sources_value,
            evidence.model, evidence.tint, evidence.visual, evidence.viewport, evidence.other,
        ),
    )
    DetailSummaryRow(
        titleRes = R.string.performance_redraw_direct,
        summary = stringResource(
            R.string.performance_redraw_direct_value,
            evidence.nativeTransition, evidence.visibilityRevealed, evidence.redundantVisible,
        ),
    )
    CheckNote(stringResource(R.string.performance_redraw_evidence_note))
}

@Composable
private fun activityCount(count: Long, start: Long, end: Long): String {
    val rate = activityRate(count, start, end) ?: return count.toString()
    return stringResource(R.string.performance_activity_count_rate, count, rate)
}

@Composable
private fun ActivityRelationshipRows(summary: ActivitySummary) {
    val ratios = activityRelationships(summary)
    val unavailable = stringResource(R.string.performance_unavailable)
    DetailValueRow(
        titleRes = R.string.performance_activity_model_change_ratio,
        value = ratios.modelChangePercent?.let(::formatPercent) ?: unavailable,
    )
    DetailValueRow(
        titleRes = R.string.performance_activity_draw_request_ratio,
        value = ratios.drawsPerRequest?.let { stringResource(R.string.performance_activity_draw_request_value, it) } ?: unavailable,
    )
    CheckNote(stringResource(R.string.performance_activity_ratio_note))
}

@Composable
private fun ActivityPathTimingRows(summary: ActivitySummary) {
    ActivityPathTimingRow(R.string.performance_model_timing, summary.modelTiming)
    ActivityPathTimingRow(R.string.performance_draw_timing, summary.drawTiming)
    CheckNote(stringResource(R.string.performance_timing_scope_note))
}

@Composable
private fun ActivityPathTimingRow(titleRes: Int, timing: ActivityPathTiming?) {
    val value = when {
        timing == null -> stringResource(R.string.performance_unavailable)
        timing.samples == 0L -> stringResource(R.string.performance_timing_no_samples)
        else -> timingSummary(timing)
    }
    DetailSummaryRow(
        titleRes = titleRes,
        summary = value,
    )
}

@Composable
private fun timingSummary(timing: ActivityPathTiming): String {
    val aggregate = stringResource(
        R.string.performance_timing_value,
        timing.samples, timing.totalNs / 1_000_000.0, requireNotNull(timing.meanNs) / 1_000_000.0, timing.maxNs / 1_000_000.0,
    )
    val bands = timing.verifiedBands()
    val distribution = if (bands == null) stringResource(R.string.performance_timing_bands_unavailable)
        else stringResource(R.string.performance_timing_bands_value, bands[0], bands[1], bands[2], bands[3])
    return "$aggregate\n$distribution"
}

@Composable
private fun StateReceiptRow(evidence: StateReceiptEvidence?, timing: StatePathTimingEvidence?, windowMs: Long) {
    val summary = if (evidence?.valid() != true) stringResource(R.string.performance_unavailable)
        else listOf(
            stateReceiptLine(R.string.section_battery, evidence.battery),
            stateReceiptLine(R.string.performance_receipts_wifi, evidence.wifi),
            stateReceiptLine(R.string.performance_receipts_mobile, evidence.mobileSignal),
        ).joinToString("\n")
    DetailSummaryRow(R.string.performance_state_receipts, summary)
    val paths = timing?.takeIf { it.valid(evidence, windowMs) }?.paths
    if (paths != null) {
        val labels = listOf(R.string.section_battery, R.string.performance_receipts_wifi, R.string.performance_receipts_mobile)
        val lines = labels.mapIndexed { index, label ->
            stringResource(
                R.string.performance_state_path_timing_value, stringResource(label),
                paths[index * 2].timing.totalNs / 1_000_000.0,
                paths[index * 2 + 1].timing.totalNs / 1_000_000.0,
            )
        }
        DetailSummaryRow(R.string.performance_state_path_timing, lines.joinToString("\n"))
    }
    CheckNote(stringResource(R.string.performance_state_receipts_note))
}

@Composable
private fun stateReceiptLine(labelRes: Int, count: StateReceiptCount): String =
    stringResource(R.string.performance_state_receipts_value, stringResource(labelRes), count.completed, count.published)

@Composable
private fun SlowPathRow(summary: ActivitySummary) {
    val evidence = summary.slowPaths?.takeIf { it.valid(summary.observedUntilElapsedMs - summary.observedFromElapsedMs) }
    DetailSummaryRow(
        R.string.performance_slow_paths,
        if (evidence == null) stringResource(R.string.performance_unavailable)
        else stringResource(R.string.performance_slow_paths_value, evidence.events.size, evidence.eligibleCount),
    )
    if (evidence != null) CheckNote(stringResource(R.string.performance_slow_paths_note))
}

@Composable
private fun LifecycleStageRow(count: Int?) {
    DetailSummaryRow(
        R.string.performance_lifecycle_stages,
        if (count == null) stringResource(R.string.performance_unavailable)
        else stringResource(R.string.performance_lifecycle_stage_count, count),
    )
    if (count != null) CheckNote(stringResource(R.string.performance_lifecycle_stage_note))
}
