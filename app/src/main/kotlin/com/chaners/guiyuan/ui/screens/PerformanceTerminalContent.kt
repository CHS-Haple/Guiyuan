package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.system.PerformanceReport
import top.yukonga.miuix.kmp.basic.Card
import androidx.compose.foundation.layout.PaddingValues
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
internal fun PerformanceTerminalContent(
    state: PerformanceState,
    report: PerformanceReportActions,
    onDetails: () -> Unit,
) {
    val title = when (state) {
        is PerformanceState.Interrupted -> R.string.performance_interrupted
        is PerformanceState.Cancelled -> R.string.performance_cancelled
        else -> R.string.performance_finished
    }
    val icon = if (state is PerformanceState.Finished) R.drawable.ic_material_symbol_fact_check
        else R.drawable.ic_material_symbol_info
    TaskStageHeading(stringResource(title), icon, state.plan.taskSummary())
    if (state is PerformanceState.Interrupted) CheckNote(stringResource(state.reason.summaryRes()))
    SmallTitle(stringResource(R.string.performance_results), modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp, 8.dp))
    Card(modifier = Modifier.fillMaxWidth()) {
        PerformanceResultSummary(state)
    }
    if (state.recordedRounds().isNotEmpty() || PerformanceReport.canExport(state)) {
        Spacer(Modifier.height(12.dp))
        SmallTitle(stringResource(R.string.performance_details), modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp, 8.dp))
        Card(modifier = Modifier.fillMaxWidth()) {
            if (state.recordedRounds().isNotEmpty()) {
                ArrowPreference(
                    title = stringResource(R.string.performance_details),
                    summary = stringResource(R.string.performance_details_summary),
                    startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_format_list_bulleted) },
                    onClick = onDetails,
                )
            }
            if (PerformanceReport.canExport(state)) {
                ArrowPreference(
                    title = stringResource(R.string.performance_export),
                    startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_file_download, enabled = report.enabled) },
                    enabled = report.enabled,
                    onClick = report.onExport,
                )
                ArrowPreference(
                    title = stringResource(R.string.performance_share),
                    startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_file_upload, enabled = report.enabled) },
                    enabled = report.enabled,
                    onClick = report.onShare,
                )
            }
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
