package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.performance.ActivityPathTiming
import com.chaners.guiyuan.performance.ActivitySummary
import com.chaners.guiyuan.performance.OwnedWorkPath
import com.chaners.guiyuan.performance.StateReceiptEvidence
import com.chaners.guiyuan.performance.StatePathTimingEvidence

@Composable
internal fun ActivityPathTimingRows(summary: ActivitySummary) {
    ActivityPathTimingRow(R.string.performance_model_timing, summary.modelTiming)
    ActivityPathTimingRow(R.string.performance_draw_timing, summary.drawTiming)
    CheckNote(stringResource(R.string.performance_timing_scope_note))
}

internal val ownedPathLabels = mapOf(
    OwnedWorkPath.VISUAL_CONFIG to R.string.performance_owned_visual,
    OwnedWorkPath.FEATURE_CONFIG to R.string.performance_owned_feature,
    OwnedWorkPath.FONT_REFRESH to R.string.performance_owned_font,
    OwnedWorkPath.NATIVE_INVENTORY to R.string.performance_owned_inventory,
    OwnedWorkPath.HOME_LAYOUT to R.string.performance_path_home_layout,
    OwnedWorkPath.KEYGUARD_LAYOUT to R.string.performance_path_keyguard_layout,
    OwnedWorkPath.CC_LAYOUT to R.string.performance_path_cc_layout,
    OwnedWorkPath.CC_PRE_DRAW to R.string.performance_path_cc_pre_draw,
    OwnedWorkPath.CC_TRANSITION_DRAW to R.string.performance_path_cc_transition_draw,
)

@Composable
internal fun RenderBoundaryRows(summary: ActivitySummary) {
    val timing = summary.ownedWorkTiming?.takeIf { it.valid() }
    ownedPathLabels.forEach { (path, label) ->
        ActivityPathTimingRow(label, timing?.paths?.getOrNull(path.ordinal))
    }
    CheckNote(stringResource(R.string.performance_render_boundaries_note))
}

@Composable
internal fun ActivityPathTimingRow(titleRes: Int, timing: ActivityPathTiming?) {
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
