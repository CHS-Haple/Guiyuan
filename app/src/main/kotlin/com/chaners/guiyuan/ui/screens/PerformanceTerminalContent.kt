package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.system.TraceCaptureStatus
import top.yukonga.miuix.kmp.basic.Card
import androidx.compose.foundation.layout.PaddingValues
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
internal fun PerformanceTerminalContent(
    state: PerformanceState,
    onDetails: () -> Unit,
) {
    val title = when (state) {
        is PerformanceState.Interrupted -> R.string.performance_interrupted
        is PerformanceState.Cancelled -> R.string.performance_cancelled
        else -> R.string.performance_finished
    }
    val isTrace = state.plan.scenario == PerformanceScenario.JANK_TRACE
    val traceFailed = state is PerformanceState.Finished && isTrace &&
        state.recordedRounds().firstOrNull()?.trace?.takeIf { it.valid() }?.status != TraceCaptureStatus.SAVED
    val icon = if (traceFailed) R.drawable.ic_material_symbol_warning else performanceTerminalIcon(state)
    val displayTitle = if (state is PerformanceState.Finished && isTrace) {
        R.string.performance_trace_finished
    } else title
    TaskStageHeading(stringResource(displayTitle), icon, state.plan.taskSummary())
    if (state is PerformanceState.Interrupted) CheckNote(stringResource(state.reason.summaryRes()))
    if (state.recordedRounds().any { it.hasEnvironmentVariation }) {
        CheckNote(stringResource(R.string.performance_environment_recorded_note))
    }
    SmallTitle(
        stringResource(if (isTrace) R.string.performance_capture_results else R.string.performance_results),
        modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp, 8.dp),
    )
    Card(modifier = Modifier.fillMaxWidth()) {
        PerformanceModuleSummary(state)
    }
    if (state.plan.requestsTrace) {
        SmallTitle(stringResource(R.string.performance_system_trace), modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(16.dp, 8.dp))
        Card(modifier = Modifier.fillMaxWidth()) { PerformanceTraceSummary(state) }
    }
    if (state.recordedRounds().isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        Card(modifier = Modifier.fillMaxWidth()) {
            ArrowPreference(
                title = stringResource(R.string.performance_details),
                summary = stringResource(R.string.performance_details_summary),
                startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_format_list_bulleted) },
                onClick = onDetails,
            )
        }
    }
}

@Composable
internal fun PerformanceTerminalFooter(state: PerformanceState, onRetry: () -> Unit, onBack: () -> Unit) {
    if (state is PerformanceState.Finished) {
        TaskStageButton(stringResource(R.string.performance_done), onClick = onBack)
    } else {
        TaskStageActionPair(
            secondaryText = stringResource(R.string.performance_back),
            primaryText = stringResource(R.string.performance_repeat),
            onSecondary = onBack,
            onPrimary = onRetry,
        )
    }
}
