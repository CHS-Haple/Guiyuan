package com.chaners.guiyuan.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerformanceMode
import com.chaners.guiyuan.system.PerformancePlan
import com.chaners.guiyuan.system.PerformanceReport
import com.chaners.guiyuan.system.PerformanceResultSnapshot
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.ui.LocalGlassBackdrop
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.transition.NavRole

/** One task entry owns preparation, execution and terminal presentation. */
@Composable
internal fun PerformanceTaskScreen(showResult: Boolean, onBack: () -> Unit) {
    val session = (LocalContext.current.applicationContext as GyApplication).performanceSession
    val state by session.state.collectAsState()
    val busy by session.busy.collectAsState()
    val last by session.lastResult.collectAsState()
    var viewingLast by rememberSaveable { mutableStateOf(showResult) }
    var started by rememberSaveable { mutableStateOf(busy) }
    var attempt by remember { mutableIntStateOf(0) }
    val plan = remember(attempt) { session.checks.proposedPlan() }
    var retainedTerminal by remember { mutableStateOf(last) }
    val terminal = if (viewingLast && !busy) last?.state ?: retainedTerminal?.state
        else if (started && !busy && state !is PerformanceState.Idle) state else null
    val result = last?.takeIf { it.state === terminal }
    val displayedResult = result ?: retainedTerminal?.takeIf { it.state === terminal }
    SideEffect {
        if (result != null) retainedTerminal = result
        else if (terminal == null) retainedTerminal = null
    }
    val running = busy && state.isObservationActive()
    if (running && state.scenario.requiresVisibleHost) {
        PerformanceScreenLease(session, state is PerformanceState.Running, state.scenario == PerformanceScenario.IDLE_APP)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycle = lifecycleOwner.lifecycle
    val help = rememberPerformanceCheckHelp()
    val nav = LocalNavTransitionScope.current
    var details by remember { mutableStateOf(false) }

    fun retry() {
        if (session.busy.value) return
        val previous = terminal?.plan
        if (previous != null) {
            session.select(when (previous.scenario) {
                PerformanceScenario.JANK_TRACE -> PerformanceScenario.FREE_REPRODUCTION
                PerformanceScenario.IDLE_HOME -> PerformanceScenario.IDLE_APP
                else -> previous.scenario
            })
            session.selectMode(previous.mode)
            session.selectSystemTrace(previous.requestsTrace)
        }
        viewingLast = false
        started = false
        attempt++
    }

    fun startPreparedTest() {
        if (session.busy.value || session.historyAccess.historyBusy.value || help.show || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
            nav.role != NavRole.Top || nav.isRunning
        ) return
        val issue = session.checks.preflightIssue(plan)
        if (issue != null && session.checks.proposedPlan() != plan) {
            attempt++
            return
        }
        started = true
        viewingLast = false
        if (issue == null) session.start(plan)
        else session.rejectStart(plan, issue)
    }

    PerformanceTaskPage(
        session = session,
        display = PerformanceTaskDisplay(state, busy, terminal, plan, attempt, displayedResult, result != null),
        help = help,
        actions = PerformanceTaskActions(
            details, { details = it }, ::retry, { attempt++ }, ::startPreparedTest, onBack,
        ),
    )
}

private data class PerformanceTaskDisplay(
    val state: PerformanceState,
    val busy: Boolean,
    val terminal: PerformanceState?,
    val plan: PerformancePlan,
    val attempt: Int,
    val result: PerformanceResultSnapshot?,
    val resultAvailable: Boolean,
)

private data class PerformanceTaskActions(
    val details: Boolean,
    val onDetailsChange: (Boolean) -> Unit,
    val onRetry: () -> Unit,
    val onRefresh: () -> Unit,
    val onStart: () -> Unit,
    val onBack: () -> Unit,
)

@Composable
private fun PerformanceTaskPage(
    session: com.chaners.guiyuan.system.PerformanceSession,
    display: PerformanceTaskDisplay,
    help: GuidePermissionHelp,
    actions: PerformanceTaskActions,
) {
    val nav = LocalNavTransitionScope.current
    val (_, busy, terminal, plan, attempt, result) = display
    val snackbar = remember { SnackbarHostState() }
    val historyAccess = session.historyAccess
    val historyBusy by historyAccess.historyBusy.collectAsState()
    val report = rememberPerformanceReportActions(result?.state, result?.reportContext, snackbar)
        .let { it.copy(enabled = it.enabled && !historyBusy && display.resultAvailable) }
    val deletion = remember { HistoryOverlay<HistoryDeletion>() }
    var pendingDetailDeletion by remember { mutableStateOf<String?>(null) }
    val (details, onDetailsChange, _, _, _, onBack) = actions
    val check = if (!busy && terminal == null) {
        rememberPerformancePreparationCheck(plan, attempt, session) {
            snapshotFlow { nav.role == NavRole.Top && !nav.isRunning }.first { it }
        }
    } else null
    SettingsPage(
        title = "",
        keepCompactTitle = true,
        onBack = { if (busy) session.cancel() else onBack() },
        snackbarHost = { SnackbarHost(state = snackbar) },
        actions = if (result != null && PerformanceReport.canExport(result.state)) {
            { TerminalReportMenu(result, report, deletion) }
        } else null,
        bottomBar = { PerformanceTaskFooter(display, check, actions, session) },
        overlay = {
            if (!busy && terminal == null) GuidePermissionHelpPopups(help, LocalGlassBackdrop.current)
            if (terminal != null) {
                PerformanceDetailsSheet(
                    show = details,
                    data = PerformanceDetailsData(
                        terminal, result?.reportContext, report,
                        result?.let { snapshot ->
                            ReportMenuDeletion(report.enabled) {
                                pendingDetailDeletion = snapshot.id
                                onDetailsChange(false)
                            }
                        },
                    ),
                    onDismiss = { onDetailsChange(false) },
                    onDismissFinished = {
                        val id = pendingDetailDeletion
                        pendingDetailDeletion = null
                        if (id != null && result?.id == id && report.enabled) {
                            deletion.open(HistoryDeletion(setOf(id)))
                        }
                    },
                )
            }
            TerminalReportDeleteDialog(
                historyAccess, deletion, result?.id?.takeIf { report.enabled }, snackbar, onBack,
            )
        },
        scrollContent = {
            PerformanceTaskContent(display, check, help, session) { onDetailsChange(true) }
        },
    )
}

@Composable
private fun PerformanceTaskFooter(
    display: PerformanceTaskDisplay,
    check: PreparationCheck?,
    actions: PerformanceTaskActions,
    session: com.chaners.guiyuan.system.PerformanceSession,
) {
    PerformanceStageFooter {
        when {
            display.busy -> PerformanceExecutionFooter(display.state, session)
            display.terminal != null -> PerformanceTerminalFooter(display.terminal, actions.onRetry, actions.onBack)
            check != null -> PerformancePreparationFooter(check, actions.onRefresh, actions.onStart)
        }
    }
}

@Composable
private fun TerminalReportMenu(
    result: PerformanceResultSnapshot,
    report: PerformanceReportActions,
    deletion: HistoryOverlay<HistoryDeletion>,
) {
    PerformanceReportMenu(
        report = report,
        placement = ReportMenuPlacement.PAGE,
        deletion = ReportMenuDeletion(report.enabled) {
            if (report.enabled) deletion.open(HistoryDeletion(setOf(result.id)))
        },
    )
}

@Composable
private fun PerformanceTaskContent(
    display: PerformanceTaskDisplay,
    check: PreparationCheck?,
    help: GuidePermissionHelp,
    session: com.chaners.guiyuan.system.PerformanceSession,
    onDetails: () -> Unit,
) {
    val (state, busy, terminal, plan) = display
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).animateContentSize(GlassMotion.default())) {
        when {
            busy -> PerformanceExecutionContent(state, session)
            terminal != null -> PerformanceTerminalContent(terminal, onDetails)
            check != null -> PerformancePreparationContent(plan, check, help)
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun PerformanceState.isObservationActive(): Boolean =
    this is PerformanceState.Preparing || this is PerformanceState.Running || this is PerformanceState.Collecting

@Composable
internal fun PerformancePlan.taskSummary(): String {
    val scenarioLabel = stringResource(scenario.titleRes())
    val workload = if (scenario == PerformanceScenario.IDLE_APP) {
        stringResource(
            R.string.performance_task_summary,
            scenarioLabel,
            stringResource(if (mode == PerformanceMode.STANDARD) R.string.performance_mode_standard else R.string.performance_mode_quick),
        )
    } else scenarioLabel
    return if (systemTrace) stringResource(R.string.performance_task_with_trace, workload) else workload
}
