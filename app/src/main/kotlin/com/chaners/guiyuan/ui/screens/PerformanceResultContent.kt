package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.CpuOutcome
import com.chaners.guiyuan.system.PerformanceMode
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.system.cpuRepeatability
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent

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

internal fun formatPercent(value: Double): String = String.format(Locale.getDefault(), "%.2f%%", value)
