package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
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
import com.chaners.guiyuan.system.PerformanceReportContext
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.ui.LocalGlassBackdrop
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.basic.SnackbarHost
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
    val plan = remember(attempt) { session.proposedPlan() }
    val terminal = if (viewingLast && !busy) last?.state else if (started && !busy && state !is PerformanceState.Idle) state else null
    val reportContext = last?.takeIf { it.state === terminal }?.reportContext
    val running = busy && state.isObservationActive()
    if (running && state.scenario == PerformanceScenario.IDLE_APP) {
        AppIdleScreenLease(session, state is PerformanceState.Running)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycle = lifecycleOwner.lifecycle
    val help = rememberPerformanceCheckHelp()
    val snackbar = remember { SnackbarHostState() }
    val report = rememberPerformanceReportActions(terminal, reportContext, snackbar)
    val nav = LocalNavTransitionScope.current
    var details by remember { mutableStateOf(false) }

    fun retry() {
        if (session.busy.value) return
        val previous = terminal?.plan
        if (previous != null) {
            session.select(previous.scenario)
            session.selectMode(previous.mode)
        }
        viewingLast = false
        started = false
        attempt++
    }

    fun startPreparedTest() {
        if (session.busy.value || session.historyBusy.value || help.show || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
            nav.role != NavRole.Top || nav.isRunning
        ) return
        val issue = session.preflightIssue(plan)
        if (issue != null && session.proposedPlan() != plan) {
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
        display = PerformanceTaskDisplay(state, busy, terminal, plan, attempt, reportContext),
        help = help,
        report = report,
        snackbar = snackbar,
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
    val reportContext: PerformanceReportContext?,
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
    report: PerformanceReportActions,
    snackbar: SnackbarHostState,
    actions: PerformanceTaskActions,
) {
    val nav = LocalNavTransitionScope.current
    val (state, busy, terminal, plan, attempt) = display
    val (details, onDetailsChange, onRetry, onRefresh, onStart, onBack) = actions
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
        bottomBar = {
            PerformanceStageFooter {
                when {
                    busy -> PerformanceExecutionFooter(state, session::cancel)
                    terminal != null -> PerformanceTerminalFooter(terminal, onRetry, onBack)
                    check != null -> PerformancePreparationFooter(check, onRefresh, onStart)
                }
            }
        },
        overlay = {
            if (!busy && terminal == null) GuidePermissionHelpPopups(help, LocalGlassBackdrop.current)
            if (terminal != null) {
                PerformanceDetailsSheet(
                    show = details,
                    state = terminal,
                    reportContext = display.reportContext,
                    onDismiss = { onDetailsChange(false) },
                    onDismissFinished = {},
                    report = report,
                )
            }
        },
        scrollContent = {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            ) {
                when {
                    busy -> PerformanceExecutionContent(state, session)
                    terminal != null -> PerformanceTerminalContent(
                        state = terminal,
                        report = report,
                        onDetails = { onDetailsChange(true) },
                    )
                    check != null -> PerformancePreparationContent(plan, check, help)
                }
                Spacer(Modifier.height(24.dp))
            }
        },
    )
}

private fun PerformanceState.isObservationActive(): Boolean =
    this is PerformanceState.Preparing || this is PerformanceState.Running || this is PerformanceState.Collecting

@Composable
internal fun PerformancePlan.taskSummary(): String {
    val scenarioLabel = stringResource(scenario.titleRes())
    return if (scenario == PerformanceScenario.IDLE_APP) {
        stringResource(
            R.string.performance_task_summary,
            scenarioLabel,
            stringResource(if (mode == PerformanceMode.STANDARD) R.string.performance_mode_standard else R.string.performance_mode_quick),
        )
    } else scenarioLabel
}
