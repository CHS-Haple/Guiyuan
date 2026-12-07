package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.performance.ActivityPathTiming
import com.chaners.guiyuan.performance.ActivitySummary
import com.chaners.guiyuan.performance.ModelSurface
import com.chaners.guiyuan.performance.ModelField
import com.chaners.guiyuan.performance.OwnedWorkPath
import com.chaners.guiyuan.performance.StateReceiptEvidence
import com.chaners.guiyuan.performance.StatePathTimingEvidence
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

internal fun ModuleActivityFailure.summaryRes(): Int = when (this) {
    ModuleActivityFailure.SERVICE_UNAVAILABLE -> R.string.performance_activity_service_unavailable
    ModuleActivityFailure.LOG_CAPTURE_FAILED -> R.string.performance_activity_log_failed
    ModuleActivityFailure.LOG_OUTPUT_TRUNCATED -> R.string.performance_activity_log_truncated
    ModuleActivityFailure.RESULT_NOT_OBSERVED -> R.string.performance_activity_no_evidence
}

@Composable
internal fun ModuleActivityRows(outcome: ModuleActivityOutcome, showRuntimeBuild: Boolean = true, installedBuild: String? = null) {
    when (outcome) {
        is ModuleActivityOutcome.Unavailable -> DetailSummaryRow(
            titleRes = R.string.performance_activity_unavailable,
            summary = stringResource(outcome.reason.summaryRes()),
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
            DetailValueRow(
                titleRes = R.string.performance_activity_evaluations,
                value = activityCount(summary.modelEvaluations, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            DetailValueRow(
                titleRes = R.string.performance_activity_model_changes,
                value = activityCount(summary.modelChanges, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            DetailValueRow(
                titleRes = R.string.performance_activity_redraws,
                value = activityCount(summary.redrawRequests, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            DetailValueRow(
                titleRes = R.string.performance_activity_draws,
                value = activityCount(summary.completedDraws, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            ActivityRelationshipRows(summary)
            ModelLocationRows(summary)
            RedrawEvidenceRows(summary)
        }
    }
}

private val modelSurfaceLabels = listOf(
    R.string.performance_model_surface_home, R.string.performance_model_surface_cc,
    R.string.performance_model_surface_keyguard, R.string.performance_model_surface_aod,
)
private val modelFieldLabels = listOf(
    R.string.performance_model_field_initial, R.string.section_battery,
    R.string.performance_model_field_center, R.string.performance_model_field_network_activity,
    R.string.performance_receipts_mobile, R.string.performance_model_field_subscription,
    R.string.performance_model_field_vpn, R.string.performance_model_field_preview,
    R.string.performance_model_field_other,
)

@Composable
private fun ModelLocationRows(summary: ActivitySummary) {
    val evidence = summary.modelLocations?.takeIf { it.valid(summary.modelChanges) }
    if (evidence == null) {
        DetailSummaryRow(R.string.performance_model_locations, stringResource(R.string.performance_unavailable))
        return
    }
    val located = evidence.surfaceCounts.sum()
    if (located == 0L) {
        DetailSummaryRow(
            R.string.performance_model_locations,
            if (summary.modelChanges == 0L) stringResource(R.string.performance_model_location_no_changes)
            else stringResource(R.string.performance_model_location_coverage, located, summary.modelChanges),
        )
        return
    }
    val surfaces = ModelSurface.entries.filter { evidence.surfaceCount(it) > 0L }
    val rows = surfaces.map { surface ->
        val fields = ModelField.entries.filter { evidence.fieldCount(surface, it) > 0L }
            .map { field -> stringResource(modelFieldLabels[field.ordinal]) + " ×" + evidence.fieldCount(surface, field) }
            .joinToString(" · ")
        listOf(stringResource(modelSurfaceLabels[surface.ordinal]), evidence.surfaceCount(surface).toString(), fields)
    }
    MetricBlock(R.string.performance_model_locations) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTable(listOf(
                R.string.performance_model_location_surface,
                R.string.performance_model_location_count,
                R.string.performance_model_location_fields,
            ), rows)
            if (located < summary.modelChanges) {
                MetricCaption(stringResource(R.string.performance_model_location_coverage, located, summary.modelChanges))
            }
            MetricNote(R.string.performance_model_location_note)
        }
    }
}

@Composable
private fun RedrawEvidenceRows(summary: ActivitySummary) {
    val evidence = summary.redrawEvidence ?: return
    MetricBlock(R.string.performance_redraw_sources) {
        MetricPairs(listOf(
            R.string.performance_metric_model to evidence.model.toString(),
            R.string.performance_metric_tint to evidence.tint.toString(),
            R.string.performance_metric_config to evidence.visual.toString(),
            R.string.performance_metric_viewport to evidence.viewport.toString(),
            R.string.performance_metric_other to evidence.other.toString(),
        ))
    }
    MetricBlock(R.string.performance_redraw_direct) {
        MetricPairs(listOf(
            R.string.performance_metric_animation to evidence.nativeTransition.toString(),
            R.string.performance_metric_shown to evidence.visibilityRevealed.toString(),
            R.string.performance_metric_skipped to evidence.redundantVisible.toString(),
        ))
    }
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
internal fun ActivityPathTimingRows(summary: ActivitySummary) {
    ActivityPathTimingRow(R.string.performance_model_timing, summary.modelTiming)
    ActivityPathTimingRow(R.string.performance_draw_timing, summary.drawTiming)
    RenderBoundaryRows(summary)
    CheckNote(stringResource(R.string.performance_timing_scope_note))
    SlowPathRow(summary)
}

private val renderBoundaryLabels = mapOf(
    OwnedWorkPath.HOME_LAYOUT to R.string.performance_path_home_layout,
    OwnedWorkPath.KEYGUARD_LAYOUT to R.string.performance_path_keyguard_layout,
    OwnedWorkPath.CC_LAYOUT to R.string.performance_path_cc_layout,
    OwnedWorkPath.CC_PRE_DRAW to R.string.performance_path_cc_pre_draw,
    OwnedWorkPath.CC_TRANSITION_DRAW to R.string.performance_path_cc_transition_draw,
)

@Composable
private fun RenderBoundaryRows(summary: ActivitySummary) {
    val timing = summary.ownedWorkTiming?.takeIf { it.valid() }
    if (timing == null || timing.paths.size != OwnedWorkPath.entries.size) {
        DetailSummaryRow(R.string.performance_render_boundaries, stringResource(R.string.performance_unavailable))
        return
    }
    MetricBlock(R.string.performance_render_boundaries) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTable(
                listOf(R.string.performance_model_location_surface, R.string.performance_metric_samples, R.string.performance_metric_max),
                renderBoundaryLabels.map { (path, label) ->
                    val value = timing.paths[path.ordinal]
                    listOf(stringResource(label), value.samples.toString(),
                        if (value.samples == 0L) stringResource(R.string.performance_metric_no_call)
                        else timingMilliseconds(value.maxNs.toDouble()))
                },
            )
            MetricNote(R.string.performance_render_boundaries_note)
        }
    }
}

@Composable
private fun ActivityPathTimingRow(titleRes: Int, timing: ActivityPathTiming?) {
    if (timing == null || !timing.valid() || timing.samples == 0L) {
        DetailSummaryRow(titleRes, stringResource(
            if (timing?.valid() == true) R.string.performance_timing_no_samples else R.string.performance_unavailable,
        ))
        return
    }
    MetricBlock(titleRes) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MetricGrid(listOf(
                R.string.performance_metric_mean to timingMilliseconds(requireNotNull(timing.meanNs)),
                R.string.performance_metric_max to timingMilliseconds(timing.maxNs.toDouble()),
            ), prominent = true)
            MetricGrid(listOf(
                R.string.performance_metric_total to timingMilliseconds(timing.totalNs.toDouble()),
                R.string.performance_metric_samples to timing.samples.toString(),
            ))
            TimingDistribution(timing)
        }
    }
}

private val stateLabels = listOf(R.string.section_battery, R.string.performance_receipts_wifi, R.string.performance_receipts_mobile)

@Composable
internal fun StateReceiptRow(evidence: StateReceiptEvidence?, timing: StatePathTimingEvidence?, windowMs: Long) {
    if (evidence?.valid() != true) {
        DetailSummaryRow(R.string.performance_state_receipts, stringResource(R.string.performance_unavailable))
        return
    }
    MetricBlock(R.string.performance_state_receipts) {
        val counts = listOf(evidence.battery, evidence.wifi, evidence.mobileSignal)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTable(
                listOf(R.string.performance_metric_state, R.string.performance_metric_callbacks, R.string.performance_metric_published_count),
                counts.mapIndexed { index, count ->
                    listOf(stringResource(stateLabels[index]), count.completed.toString(), count.published.toString())
                },
            )
            MetricNote(R.string.performance_state_receipts_note)
        }
    }
    val paths = timing?.takeIf { it.valid(evidence, windowMs) }?.paths
    if (paths == null) {
        DetailSummaryRow(R.string.performance_state_path_timing, stringResource(R.string.performance_unavailable))
        return
    }
    MetricBlock(R.string.performance_state_path_timing) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTable(
                listOf(R.string.performance_metric_state, R.string.performance_metric_published_ms, R.string.performance_metric_unpublished_ms),
                stateLabels.mapIndexed { index, label ->
                    listOf(stringResource(label), stateTimingValue(paths[index * 2].timing), stateTimingValue(paths[index * 2 + 1].timing))
                },
            )
            MetricNote(R.string.performance_state_timing_note)
        }
    }
}

@Composable
private fun stateTimingValue(timing: ActivityPathTiming): String =
    measuredTimingTotal(timing)?.let { stringResource(R.string.performance_metric_decimal, it / 1_000_000.0) }
        ?: stringResource(R.string.performance_metric_no_call)

@Composable
private fun SlowPathRow(summary: ActivitySummary) {
    val evidence = summary.slowPaths?.takeIf { it.valid(summary.observedUntilElapsedMs - summary.observedFromElapsedMs) }
    if (evidence == null) {
        DetailSummaryRow(R.string.performance_slow_paths, stringResource(R.string.performance_unavailable))
        return
    }
    MetricBlock(R.string.performance_slow_paths) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPairs(listOf(
                R.string.performance_metric_threshold_count to evidence.eligibleCount.toString(),
                R.string.performance_metric_retained_count to evidence.events.size.toString(),
            ))
            MetricNote(R.string.performance_slow_paths_note)
        }
    }
}

@Composable
internal fun LifecycleStageRow(count: Int?) {
    DetailSummaryRow(
        R.string.performance_lifecycle_stages,
        if (count == null) stringResource(R.string.performance_unavailable)
        else stringResource(R.string.performance_lifecycle_stage_count, count),
    )
    if (count != null) CheckNote(stringResource(R.string.performance_lifecycle_stage_note))
}
