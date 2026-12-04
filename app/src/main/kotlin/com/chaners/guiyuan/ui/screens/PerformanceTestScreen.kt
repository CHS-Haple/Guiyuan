package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.CpuFailure
import com.chaners.guiyuan.system.CpuMeasurement
import com.chaners.guiyuan.system.CpuOutcome
import com.chaners.guiyuan.system.PerformanceDuration
import com.chaners.guiyuan.system.PerformanceSession
import com.chaners.guiyuan.system.PerformanceState
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton

@Composable
internal fun PerformanceTestScreen(onBack: () -> Unit) {
    val session = (LocalContext.current.applicationContext as GyApplication).performanceSession
    val state by session.state.collectAsState()
    SettingsPage(
        title = stringResource(R.string.performance_test_title),
        onBack = onBack,
    ) {
        Section(titleRes = R.string.performance_configuration, key = "performance-config") {
            PerformanceConfiguration(state, session)
        }
        Section(titleRes = R.string.performance_results, key = "performance-results") {
            PerformanceResult(state)
        }
        Section(key = "performance-scope") {
            BasicComponent(
                title = stringResource(R.string.performance_cpu_scope_title),
                summary = stringResource(R.string.performance_cpu_scope_summary),
                startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_info) },
            )
        }
    }
}

@Composable
private fun PerformanceConfiguration(state: PerformanceState, session: PerformanceSession) {
    val running = state is PerformanceState.Running
    val cancelling = state is PerformanceState.Cancelling
    UiDropdownPreference(
        items = PerformanceDuration.entries.map { stringResource(R.string.performance_seconds, it.seconds) },
        selectedIndex = state.duration.ordinal,
        title = stringResource(R.string.performance_duration),
        enabled = !running && !cancelling,
        onSelectedIndexChange = { session.select(PerformanceDuration.entries[it]) },
    )
    BasicComponent(
        title = stringResource(R.string.performance_cpu_title),
        summary = stringResource(R.string.performance_cpu_description),
        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_speed) },
    )
    TextButton(
        text = stringResource(
            when {
                cancelling -> R.string.performance_cancelling
                running -> R.string.performance_cancel
                state is PerformanceState.Finished -> R.string.performance_repeat
                else -> R.string.performance_start
            },
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        enabled = !cancelling,
        colors = if (running || cancelling) ButtonDefaults.textButtonColors() else ButtonDefaults.textButtonColorsPrimary(),
        onClick = { if (running) session.cancel() else session.start() },
    )
}

@Composable
private fun PerformanceResult(state: PerformanceState) {
    when (state) {
        is PerformanceState.Idle -> BasicComponent(
            title = stringResource(R.string.performance_empty),
            summary = stringResource(R.string.performance_empty_summary),
        )
        is PerformanceState.Running -> BasicComponent(
            title = stringResource(R.string.performance_cpu_sampling),
            summary = stringResource(R.string.performance_cpu_sampling_info),
        )
        is PerformanceState.Cancelling -> BasicComponent(title = stringResource(R.string.performance_cancelling))
        is PerformanceState.Cancelled -> BasicComponent(title = stringResource(R.string.performance_cancelled))
        is PerformanceState.Finished -> when (val outcome = state.outcome) {
            is CpuOutcome.Measured -> CpuResultRows(outcome.value)
            is CpuOutcome.Unavailable -> BasicComponent(
                title = stringResource(R.string.performance_cpu_failed),
                summary = stringResource(
                    when (outcome.reason) {
                        CpuFailure.READ_UNAVAILABLE -> R.string.performance_cpu_read_failed
                        CpuFailure.PROCESS_RESTARTED -> R.string.performance_cpu_restarted
                        CpuFailure.INVALID_COUNTERS -> R.string.performance_cpu_invalid
                        CpuFailure.TIMING_UNCERTAIN -> R.string.performance_timing_uncertain
                    },
                ),
            )
        }
    }
}

@Composable
private fun CpuResultRows(value: CpuMeasurement) {
    val unavailable = stringResource(R.string.performance_unavailable)
    BasicComponent(
        title = stringResource(R.string.performance_cpu_time),
        summary = value.processCpuMs?.let { stringResource(R.string.performance_milliseconds, it) } ?: unavailable,
    )
    BasicComponent(
        title = stringResource(R.string.performance_cpu_equivalent),
        summary = value.coreEquivalentPercent?.let(::formatPercent) ?: unavailable,
    )
    BasicComponent(
        title = stringResource(R.string.performance_cpu_share),
        summary = formatPercent(value.cpuSharePercent),
    )
    BasicComponent(
        title = stringResource(R.string.performance_rss),
        summary = memoryPair(value.rssBeforeBytes, value.rssAfterBytes, unavailable),
    )
    BasicComponent(
        title = stringResource(R.string.performance_threads),
        summary = pair(value.threadsBefore?.toString() ?: unavailable, value.threadsAfter?.toString() ?: unavailable),
    )
    BasicComponent(
        title = stringResource(R.string.performance_actual_window),
        summary = stringResource(R.string.performance_window_value, value.elapsedMs, value.readUncertaintyMs),
    )
}

private fun formatPercent(value: Double): String = String.format(Locale.getDefault(), "%.2f%%", value)

@Composable
private fun memoryPair(before: Long?, after: Long?, unavailable: String): String =
    pair(
        before?.let { stringResource(R.string.performance_mebibytes, it / 1_048_576.0) } ?: unavailable,
        after?.let { stringResource(R.string.performance_mebibytes, it / 1_048_576.0) } ?: unavailable,
    )

@Composable
private fun pair(before: String, after: String): String =
    stringResource(R.string.performance_before_after, before, after)
