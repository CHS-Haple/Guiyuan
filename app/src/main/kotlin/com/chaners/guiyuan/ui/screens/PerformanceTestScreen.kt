package com.chaners.guiyuan.ui.screens

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.CpuFailure
import com.chaners.guiyuan.system.CpuMeasurement
import com.chaners.guiyuan.system.CpuOutcome
import com.chaners.guiyuan.system.DiagFiles
import com.chaners.guiyuan.system.ModuleActivityOutcome
import com.chaners.guiyuan.system.ModuleActivityFailure
import com.chaners.guiyuan.system.PerformanceDuration
import com.chaners.guiyuan.system.PerformanceReport
import com.chaners.guiyuan.system.PerformanceSession
import com.chaners.guiyuan.system.PerformanceState
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import kotlinx.coroutines.launch

@Composable
internal fun PerformanceTestScreen(onBack: () -> Unit) {
    val session = (LocalContext.current.applicationContext as GyApplication).performanceSession
    val state by session.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var pendingReport by rememberSaveable { mutableStateOf<String?>(null) }
    val successText = stringResource(R.string.performance_exported)
    val failureText = stringResource(R.string.performance_export_failed)

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        val report = pendingReport
        pendingReport = null
        if (uri != null && report != null) {
            scope.launch {
                val success = DiagFiles.write(context, uri, report)
                snackbar.showSnackbar(if (success) successText else failureText)
            }
        }
    }

    fun exportReport() {
        val finished = state as? PerformanceState.Finished ?: return
        if (pendingReport != null) return
        pendingReport = PerformanceReport.build(finished)
        try {
            exportLauncher.launch(PerformanceReport.fileName())
        } catch (_: ActivityNotFoundException) {
            pendingReport = null
            scope.launch { snackbar.showSnackbar(failureText) }
        }
    }
    SettingsPage(
        title = stringResource(R.string.performance_test_title),
        onBack = onBack,
        snackbarHost = { SnackbarHost(state = snackbar) },
    ) {
        Section(titleRes = R.string.performance_guide, key = "performance-guide") {
            PerformanceGuide(state)
        }
        Section(titleRes = R.string.performance_configuration, key = "performance-config") {
            PerformanceConfiguration(state, session)
        }
        Section(titleRes = R.string.performance_results, key = "performance-results") {
            PerformanceResult(state, onExport = ::exportReport, exportEnabled = pendingReport == null)
        }
        val finished = state as? PerformanceState.Finished
        if (finished != null) {
            Section(titleRes = R.string.performance_activity_title, key = "performance-activity") {
                ModuleActivityRows(finished.activity)
            }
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
private fun PerformanceGuide(state: PerformanceState) {
    when (state) {
        is PerformanceState.Idle, is PerformanceState.Cancelled -> {
            BasicComponent(
                title = stringResource(R.string.performance_guide_idle_title),
                summary = stringResource(R.string.performance_guide_idle_summary),
            )
            BasicComponent(
                title = stringResource(R.string.performance_guide_interaction_title),
                summary = stringResource(R.string.performance_guide_interaction_summary),
            )
            BasicComponent(
                title = stringResource(R.string.performance_guide_common_title),
                summary = stringResource(R.string.performance_guide_common_summary),
            )
        }
        is PerformanceState.Running -> {
            BasicComponent(
                title = stringResource(R.string.performance_guide_running_title),
                summary = stringResource(R.string.performance_guide_running_summary),
            )
            BasicComponent(
                title = stringResource(R.string.performance_guide_running_finish_title),
                summary = stringResource(R.string.performance_guide_running_finish_summary, state.duration.seconds),
            )
        }
        is PerformanceState.Cancelling -> BasicComponent(
            title = stringResource(R.string.performance_cancelling),
            summary = stringResource(R.string.performance_guide_cancelling_summary),
        )
        is PerformanceState.Finished -> BasicComponent(
            title = stringResource(R.string.performance_guide_finished_title),
            summary = stringResource(R.string.performance_guide_finished_summary),
        )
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
private fun PerformanceResult(state: PerformanceState, onExport: () -> Unit, exportEnabled: Boolean) {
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
        is PerformanceState.Finished -> {
            PerformanceFinishedOutcome(state.outcome)
            TextButton(
                text = stringResource(R.string.performance_export),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                colors = ButtonDefaults.textButtonColors(),
                enabled = exportEnabled,
                onClick = onExport,
            )
        }
    }
}

@Composable
private fun PerformanceFinishedOutcome(outcome: CpuOutcome) {
    when (outcome) {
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

@Composable
private fun ModuleActivityRows(outcome: ModuleActivityOutcome) {
    when (outcome) {
        is ModuleActivityOutcome.Unavailable -> BasicComponent(
            title = stringResource(R.string.performance_activity_unavailable),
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
            BasicComponent(
                title = stringResource(R.string.performance_activity_runtime),
                summary = sample.runtimeBuild,
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_window),
                summary = stringResource(
                    R.string.performance_milliseconds,
                    sample.summary.observedUntilElapsedMs - sample.summary.observedFromElapsedMs,
                ),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_evaluations),
                summary = sample.summary.modelEvaluations.toString(),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_model_changes),
                summary = sample.summary.modelChanges.toString(),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_redraws),
                summary = sample.summary.redrawRequests.toString(),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_draws),
                summary = sample.summary.completedDraws.toString(),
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
