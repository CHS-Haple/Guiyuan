package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.performance.ActivitySummary
import com.chaners.guiyuan.performance.ModelSurface
import com.chaners.guiyuan.performance.ModelField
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
internal fun ModelLocationRows(summary: ActivitySummary) {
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
internal fun RedrawEvidenceRows(summary: ActivitySummary) {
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
