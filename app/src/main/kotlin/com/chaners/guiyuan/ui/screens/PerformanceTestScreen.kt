package com.chaners.guiyuan.ui.screens

import android.content.ActivityNotFoundException
import android.view.ViewTreeObserver
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.system.PerformancePlan
import com.chaners.guiyuan.system.PerformanceMode
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.cpuRepeatability
import com.chaners.guiyuan.system.PerformanceInterruption
import com.chaners.guiyuan.system.SystemUiCpuSampler
import com.chaners.guiyuan.ui.components.UiOverlayBottomSheet
import com.chaners.guiyuan.system.PerformanceReport
import com.chaners.guiyuan.system.PerformanceSession
import com.chaners.guiyuan.system.PerformanceState
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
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
    var preparation by remember { mutableStateOf(PreparationOverlay.CLOSED) }
    var proposedPlan by remember { mutableStateOf<PerformancePlan?>(null) }
    var preparationRequest by remember { mutableStateOf(0) }
    val appIdle = state.scenario == PerformanceScenario.IDLE_APP &&
        (state is PerformanceState.Preparing || state is PerformanceState.Running)
    if (appIdle) AppIdleScreenLease(session, state is PerformanceState.Running)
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
        val finished = state
        if (finished !is PerformanceState.Finished && finished !is PerformanceState.Interrupted && finished !is PerformanceState.Cancelled) return
        if (finished.plan.protocol == null) return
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
        userScrollEnabled = !appIdle,
        keepCompactTitle = appIdle,
        snackbarHost = { SnackbarHost(state = snackbar) },
        overlay = {
            PerformancePreparationSheet(
                show = preparation == PreparationOverlay.OPEN,
                plan = proposedPlan ?: state.plan,
                requestId = preparationRequest,
                onDismiss = {
                    if (preparation == PreparationOverlay.OPEN) preparation = PreparationOverlay.DISMISSING
                },
                onConfirm = {
                    if (preparation == PreparationOverlay.OPEN) preparation = PreparationOverlay.CONFIRMED
                },
                onDismissFinished = {
                    val confirmed = preparation == PreparationOverlay.CONFIRMED
                    preparation = PreparationOverlay.CLOSED
                    val plan = proposedPlan
                    proposedPlan = null
                    if (confirmed && plan != null) session.start(plan)
                },
            )
        },
    ) {
        if (appIdle) {
            Section(key = "performance-app-idle") {
                AppIdleContent(state, session::cancel)
            }
            return@SettingsPage
        }
        Section(titleRes = R.string.performance_configuration, key = "performance-config") {
            PerformanceConfiguration(
                state, session,
                preparingOverlay = preparation != PreparationOverlay.CLOSED,
                onPrepare = {
                    proposedPlan = session.proposedPlan()
                    preparationRequest++
                    preparation = PreparationOverlay.OPEN
                },
            )
        }
        Section(titleRes = R.string.performance_results, key = "performance-results") {
            PerformanceResult(state, onExport = ::exportReport, exportEnabled = pendingReport == null)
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

/** View-owned native keep-screen-on; leaving this scene invalidates the app-idle sample. */
@Composable
private fun AppIdleScreenLease(session: PerformanceSession, sampling: Boolean) {
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(view, sampling) {
        if (sampling && !view.hasWindowFocus()) session.interrupt(PerformanceInterruption.WINDOW_FOCUS_LOST)
    }
    DisposableEffect(view, lifecycle, session) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) session.interrupt(PerformanceInterruption.SCENE_LEFT)
        }
        val treeObserver = view.viewTreeObserver
        val focusObserver = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (!focused) session.interrupt(PerformanceInterruption.WINDOW_FOCUS_LOST)
        }
        treeObserver.addOnWindowFocusChangeListener(focusObserver)
        lifecycle.addObserver(observer)
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            session.interrupt(PerformanceInterruption.SCENE_LEFT)
        }
        onDispose {
            lifecycle.removeObserver(observer)
            if (treeObserver.isAlive) treeObserver.removeOnWindowFocusChangeListener(focusObserver)
            else view.viewTreeObserver.removeOnWindowFocusChangeListener(focusObserver)
            view.keepScreenOn = previous
            session.interrupt(PerformanceInterruption.SCENE_LEFT)
        }
    }
}

@Composable
private fun AppIdleContent(state: PerformanceState, onCancel: () -> Unit) {
    val round = when (state) {
        is PerformanceState.Preparing -> state.round
        is PerformanceState.Running -> state.round
        else -> 1
    }
    BasicComponent(
        title = stringResource(R.string.performance_cpu_sampling),
        summary = stringResource(R.string.performance_round_active, round, state.plan.mode.rounds),
    )
    TextButton(
        text = stringResource(R.string.performance_cancel),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        onClick = onCancel,
    )
}

@Composable
private fun PerformancePlanRow(plan: PerformancePlan) {
    val protocol = plan.protocol
    BasicComponent(
        title = stringResource(R.string.performance_duration),
        summary = if (protocol == null) stringResource(R.string.performance_protocol_unavailable)
        else stringResource(R.string.performance_round_duration, protocol.preparationSeconds, protocol.duration.seconds, plan.mode.rounds),
    )
}

private fun PerformanceInterruption.summaryRes(): Int = when (this) {
    PerformanceInterruption.SCREEN_NONINTERACTIVE -> R.string.performance_screen_interrupted
    PerformanceInterruption.SCENE_LEFT -> R.string.performance_scene_interrupted
    PerformanceInterruption.MONITOR_UNAVAILABLE -> R.string.performance_monitor_unavailable
    PerformanceInterruption.PLAN_CHANGED -> R.string.performance_plan_changed
    PerformanceInterruption.PROTOCOL_UNAVAILABLE -> R.string.performance_protocol_unavailable
    PerformanceInterruption.ENVIRONMENT_CHANGED -> R.string.performance_environment_changed
    PerformanceInterruption.ENVIRONMENT_UNAVAILABLE -> R.string.performance_environment_unavailable
    PerformanceInterruption.PROCESS_CHANGED -> R.string.performance_cpu_restarted
    PerformanceInterruption.RUNTIME_CHANGED -> R.string.performance_runtime_changed
    PerformanceInterruption.CHARGING_CHANGED -> R.string.performance_charging_changed
    PerformanceInterruption.POWER_MODE_CHANGED -> R.string.performance_power_mode_changed
    PerformanceInterruption.ORIENTATION_CHANGED -> R.string.performance_orientation_changed
    PerformanceInterruption.CONFIGURATION_CHANGED -> R.string.performance_config_changed
    PerformanceInterruption.WINDOW_FOCUS_LOST -> R.string.performance_focus_lost
    PerformanceInterruption.THERMAL_LIMIT -> R.string.performance_thermal_limit
}

private enum class PreparationOverlay { CLOSED, OPEN, DISMISSING, CONFIRMED }

private fun PerformanceScenario.titleRes(): Int = when (this) {
    PerformanceScenario.IDLE_APP -> R.string.performance_app_idle
    PerformanceScenario.IDLE_HOME -> R.string.performance_guide_idle_title
    PerformanceScenario.CONTROL_CENTER -> R.string.performance_guide_interaction_title
}

private fun PerformanceScenario.guideRes(): Int = when (this) {
    PerformanceScenario.IDLE_APP -> R.string.performance_app_idle_guide
    PerformanceScenario.IDLE_HOME -> R.string.performance_guide_idle_summary
    PerformanceScenario.CONTROL_CENTER -> R.string.performance_guide_interaction_summary
}

@Composable
private fun PerformancePreparationSheet(
    show: Boolean,
    plan: PerformancePlan,
    requestId: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    val scroll = rememberScrollState()
    val context = LocalContext.current.applicationContext
    var access by remember(requestId) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(show, requestId) {
        if (show && plan.protocol != null) access = SystemUiCpuSampler.canRead(context)
    }
    UiOverlayBottomSheet(
        show = show,
        modifier = Modifier,
        title = stringResource(R.string.performance_prepare_title),
        backgroundColor = MiuixTheme.colorScheme.surface,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxWidth()
                .verticalScroll(scroll)
                .padding(padding)
                .padding(horizontal = BottomSheetDefaults.insideMargin.width)
                .padding(bottom = 12.dp),
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    title = stringResource(plan.scenario.titleRes()),
                    summary = stringResource(plan.scenario.guideRes()),
                )
                PerformancePlanRow(plan)
                if (plan.protocol != null) {
                    BasicComponent(
                        title = stringResource(R.string.performance_preflight_access),
                        summary = stringResource(
                            when (access) {
                                true -> R.string.performance_preflight_ready
                                false -> R.string.performance_preflight_failed
                                null -> R.string.performance_preflight_checking
                            },
                        ),
                        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_admin_panel_settings) },
                    )
                }
                BasicComponent(
                    title = stringResource(R.string.performance_guide_common_title),
                    summary = stringResource(R.string.performance_guide_common_summary),
                )
            }
            TextButton(
                text = stringResource(R.string.performance_start),
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                enabled = show && plan.protocol != null && access == true,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = onConfirm,
            )
        }
    }
}

@Composable
private fun PerformanceConfiguration(
    state: PerformanceState,
    session: PerformanceSession,
    preparingOverlay: Boolean,
    onPrepare: () -> Unit,
) {
    val active = state is PerformanceState.Preparing || state is PerformanceState.Running
    val cancelling = state is PerformanceState.Cancelling
    UiDropdownPreference(
        items = PerformanceScenario.entries.map { stringResource(it.titleRes()) },
        selectedIndex = state.scenario.ordinal,
        title = stringResource(R.string.performance_scenario),
        startAction = {
            SemanticLeadingIcon(
                R.drawable.ic_material_symbol_format_list_bulleted,
                enabled = !active && !cancelling && !preparingOverlay,
            )
        },
        enabled = !active && !cancelling && !preparingOverlay,
        onSelectedIndexChange = { session.select(PerformanceScenario.entries[it]) },
    )
    if (state.scenario == PerformanceScenario.IDLE_APP) {
        UiDropdownPreference(
            items = listOf(stringResource(R.string.performance_mode_quick), stringResource(R.string.performance_mode_standard)),
            selectedIndex = state.plan.mode.ordinal,
            title = stringResource(R.string.performance_mode),
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_fact_check, enabled = !active && !cancelling && !preparingOverlay) },
            enabled = !active && !cancelling && !preparingOverlay,
            onSelectedIndexChange = { session.selectMode(PerformanceMode.entries[it]) },
        )
    }
    PerformancePlanRow(state.plan)
    TextButton(
        text = stringResource(
            when {
                cancelling -> R.string.performance_cancelling
                active -> R.string.performance_cancel
                state is PerformanceState.Finished -> R.string.performance_repeat
                else -> R.string.performance_start
            },
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        enabled = !cancelling && !preparingOverlay,
        colors = if (active || cancelling) ButtonDefaults.textButtonColors() else ButtonDefaults.textButtonColorsPrimary(),
        onClick = { if (active) session.cancel() else onPrepare() },
    )
}

@Composable
private fun PerformanceResult(state: PerformanceState, onExport: () -> Unit, exportEnabled: Boolean) {
    when (state) {
        is PerformanceState.Idle -> BasicComponent(
            title = stringResource(R.string.performance_empty),
            summary = stringResource(R.string.performance_empty_summary),
        )
        is PerformanceState.Preparing -> BasicComponent(
            title = stringResource(R.string.performance_prepare_running),
            summary = stringResource(state.scenario.guideRes()),
        )
        is PerformanceState.Running -> BasicComponent(
            title = stringResource(R.string.performance_cpu_sampling),
            summary = stringResource(R.string.performance_guide_running_finish_summary, requireNotNull(state.plan.protocol).duration.seconds),
        )
        is PerformanceState.Cancelling -> BasicComponent(title = stringResource(R.string.performance_cancelling))
        is PerformanceState.Cancelled -> {
            BasicComponent(title = stringResource(R.string.performance_cancelled))
            RoundResults(state.rounds)
        }
        is PerformanceState.Interrupted -> {
            BasicComponent(title = stringResource(R.string.performance_interrupted), summary = stringResource(state.reason.summaryRes()))
            RoundResults(state.rounds)
        }
        is PerformanceState.Finished -> {
            BasicComponent(title = stringResource(state.scenario.titleRes()), summary = stringResource(R.string.performance_scenario_unverified))
            cpuRepeatability(state.plan, state.rounds)?.let { stats ->
                BasicComponent(
                    title = stringResource(R.string.performance_repeatability),
                    summary = stringResource(R.string.performance_repeatability_value, formatPercent(stats.median), formatPercent(stats.min), formatPercent(stats.max)),
                )
            }
            BasicComponent(
                title = stringResource(R.string.performance_recorded_rounds),
                summary = stringResource(R.string.performance_round_count, state.rounds.size, state.plan.mode.rounds),
            )
            RoundResults(state.rounds)
        }
    }
    val hasReport = when (state) {
        is PerformanceState.Finished -> true
        is PerformanceState.Cancelled -> state.rounds.isNotEmpty()
        is PerformanceState.Interrupted -> state.rounds.isNotEmpty()
        else -> false
    }
    if (hasReport) {
        TextButton(
            text = stringResource(R.string.performance_export),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            colors = ButtonDefaults.textButtonColors(),
            enabled = exportEnabled,
            onClick = onExport,
        )
    }
}

@Composable
private fun RoundResults(rounds: List<PerformanceRound>) {
    rounds.forEachIndexed { index, round ->
        BasicComponent(
            title = stringResource(R.string.performance_round_number, index + 1),
            summary = round.issue?.let { stringResource(it.summaryRes()) }
                ?: stringResource(
                    if (round.outcome is CpuOutcome.Measured) R.string.performance_round_measured
                    else R.string.performance_cpu_failed,
                ),
        )
        PerformanceFinishedOutcome(round.outcome)
        BasicComponent(title = stringResource(R.string.performance_activity_title))
        ModuleActivityRows(round.activity)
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
