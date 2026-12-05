package com.chaners.guiyuan.ui.screens

import android.content.ActivityNotFoundException
import android.view.ViewTreeObserver
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.DiagFiles
import com.chaners.guiyuan.system.PerformanceInterruption
import com.chaners.guiyuan.system.PerformanceMode
import com.chaners.guiyuan.system.PerformancePlan
import com.chaners.guiyuan.system.PerformanceReport
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.system.PerformanceSession
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.system.SystemUiCpuSampler
import com.chaners.guiyuan.ui.LocalGlassBackdrop
import com.chaners.guiyuan.ui.components.UiOverlayBottomSheet
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    var detailRounds by remember { mutableStateOf<List<PerformanceRound>?>(null) }
    var detailsVisible by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scopeAnchor = rememberGlassPopupAnchor()
    var showScope by remember { mutableStateOf(false) }
    val appIdle = state.scenario == PerformanceScenario.IDLE_APP &&
        (state is PerformanceState.Preparing || state is PerformanceState.Running || state is PerformanceState.Collecting)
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
        if (!PerformanceReport.canExport(finished) || pendingReport != null) return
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
            Box(Modifier.fillMaxSize()) {
                GlassTransformPopup(
                    show = showScope,
                    onDismissRequest = { showScope = false },
                    anchor = scopeAnchor,
                    backdrop = LocalGlassBackdrop.current,
                    anchorContent = { AnchoredHelpIcon(description = null) },
                    horizontalAlignment = Alignment.Start,
                    contentPadding = PaddingValues(
                        horizontal = GlassPopupDefaults.ItemPaddingHorizontal,
                        vertical = GlassPopupDefaults.ItemPaddingVertical,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.performance_cpu_scope_summary),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            PerformancePreparationSheet(
                show = preparation == PreparationOverlay.OPEN,
                plan = proposedPlan ?: state.plan,
                requestId = preparationRequest,
                session = session,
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
                    if (confirmed && plan != null) {
                        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) session.start(plan)
                        else session.rejectStart(plan, PerformanceInterruption.SCENE_LEFT)
                    }
                },
            )
            PerformanceDetailsSheet(
                show = detailsVisible,
                rounds = detailRounds.orEmpty(),
                scenario = state.scenario,
                onDismiss = { detailsVisible = false },
                onDismissFinished = { if (!detailsVisible) detailRounds = null },
            )
        },
    ) {
        if (appIdle) {
            Section(key = "performance-app-idle") {
                AppIdleContent(state, session::cancel)
            }
        } else {
            Section(titleRes = R.string.performance_configuration, key = "performance-config") {
                PerformanceConfiguration(
                    state, session,
                    preparingOverlay = preparation != PreparationOverlay.CLOSED || detailRounds != null || showScope,
                    onPrepare = {
                        proposedPlan = session.proposedPlan()
                        preparationRequest++
                        preparation = PreparationOverlay.OPEN
                    },
                )
            }
            Section(titleRes = R.string.performance_results, key = "performance-results") {
                PerformanceResult(
                    state, onExport = ::exportReport,
                    exportEnabled = pendingReport == null && detailRounds == null,
                    onDetails = { rounds ->
                        if (detailRounds == null && preparation == PreparationOverlay.CLOSED && !showScope) {
                            detailRounds = rounds
                            detailsVisible = true
                        }
                    },
                )
            }
            Section(key = "performance-scope") {
                BasicComponent(
                    title = stringResource(R.string.performance_cpu_scope_title),
                    startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_info) },
                    endActions = {
                        AnchoredHelpButton(scopeAnchor, stringResource(R.string.performance_scope_help), showScope) { showScope = true }
                    },
                )
            }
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
        is PerformanceState.Collecting -> state.round
        else -> 1
    }
    val title = when (state) {
        is PerformanceState.Preparing -> R.string.performance_prepare_running
        is PerformanceState.Collecting -> R.string.performance_collecting
        else -> R.string.performance_cpu_sampling
    }
    BasicComponent(
        title = stringResource(title),
        summary = if (state is PerformanceState.Collecting) stringResource(
            if (state.round == state.plan.mode.rounds) R.string.performance_collecting_final else R.string.performance_collecting_next,
        ) else stringResource(R.string.performance_round_active, round, state.plan.mode.rounds),
    )
    if (state !is PerformanceState.Collecting || state.round < state.plan.mode.rounds) {
        TextButton(
            text = stringResource(if (state is PerformanceState.Collecting) R.string.performance_stop_after_round else R.string.performance_cancel),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            enabled = state !is PerformanceState.Collecting || !state.stopAfterRound,
            onClick = onCancel,
        )
    }
}

@Composable
private fun PerformancePlanRow(plan: PerformancePlan, enabled: Boolean = true) {
    val protocol = plan.protocol
    BasicComponent(
        title = stringResource(R.string.performance_duration),
        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_timer, enabled = enabled) },
        summary = if (protocol == null) stringResource(R.string.performance_protocol_unavailable)
        else stringResource(R.string.performance_round_duration, protocol.preparationSeconds, protocol.duration.seconds, plan.mode.rounds),
    )
}

internal fun PerformanceInterruption.summaryRes(): Int = when (this) {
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
    PerformanceInterruption.HOME_LAUNCH_FAILED -> R.string.performance_home_launch_failed
    PerformanceInterruption.HOST_STILL_VISIBLE -> R.string.performance_host_still_visible
    PerformanceInterruption.HOST_RETURNED -> R.string.performance_host_returned
}

private enum class PreparationOverlay { CLOSED, OPEN, DISMISSING, CONFIRMED }

internal fun PerformanceScenario.titleRes(): Int = when (this) {
    PerformanceScenario.IDLE_APP -> R.string.performance_app_idle
    PerformanceScenario.IDLE_HOME -> R.string.performance_guide_idle_title
    PerformanceScenario.CONTROL_CENTER -> R.string.performance_guide_interaction_title
}

@Composable
internal fun PerformancePlan.guideText(): String {
    val current = protocol
    return when (scenario) {
        PerformanceScenario.IDLE_APP -> stringResource(R.string.performance_app_idle_guide)
        PerformanceScenario.IDLE_HOME -> stringResource(R.string.performance_guide_idle_summary)
        PerformanceScenario.CONTROL_CENTER -> if (current == null) {
            stringResource(R.string.performance_protocol_unavailable)
        } else stringResource(
            R.string.performance_guide_interaction_summary,
            current.preparationSeconds, requireNotNull(current.guidedCycleSeconds), current.guidedCycles,
        )
    }
}

@Composable
private fun PerformancePreparationSheet(
    show: Boolean,
    plan: PerformancePlan,
    requestId: Int,
    session: PerformanceSession,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    val scroll = rememberScrollState()
    val context = LocalContext.current.applicationContext
    var access by remember(requestId) { mutableStateOf<Boolean?>(null) }
    var conditionIssue by remember(requestId) { mutableStateOf<PerformanceInterruption?>(null) }
    LaunchedEffect(show, requestId) {
        if (show) {
            scroll.scrollTo(0)
            if (plan.protocol != null) {
                conditionIssue = session.preflightIssue(plan)
                if (conditionIssue == null) {
                    access = SystemUiCpuSampler.canRead(context)
                    conditionIssue = session.preflightIssue(plan)
                }
            }
        }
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
                    summary = plan.guideText(),
                )
                PerformancePlanRow(plan)
                if (plan.protocol?.guidedCycles?.let { it > 0 } == true) {
                    BasicComponent(
                        title = stringResource(R.string.performance_interaction_cycle),
                        summary = stringResource(R.string.performance_interaction_cycle_summary),
                        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_swipe) },
                    )
                }
                if (plan.protocol != null && plan.scenario != PerformanceScenario.IDLE_APP) {
                    BasicComponent(
                        title = stringResource(R.string.performance_return_title),
                        summary = stringResource(
                            R.string.performance_return_summary,
                            plan.protocol.preparationSeconds + plan.protocol.duration.seconds + 7,
                        ),
                    )
                }
                if (plan.protocol != null) {
                    BasicComponent(
                        title = stringResource(R.string.performance_preflight_conditions),
                        summary = conditionIssue?.let { stringResource(it.summaryRes()) }
                            ?: stringResource(if (access == null) R.string.performance_preflight_checking else R.string.performance_preflight_conditions_ready),
                        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_fact_check) },
                    )
                    BasicComponent(
                        title = stringResource(R.string.performance_preflight_access),
                        summary = stringResource(
                            when (access) {
                                true -> R.string.performance_preflight_ready
                                false -> R.string.performance_preflight_failed
                                null -> if (conditionIssue == null) R.string.performance_preflight_checking else R.string.performance_preflight_not_checked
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
            if (show && plan.protocol != null && access == null && conditionIssue == null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
            }
            TextButton(
                text = stringResource(R.string.performance_start),
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                enabled = show && plan.protocol != null && access == true && conditionIssue == null,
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
    val collecting = state is PerformanceState.Collecting
    val cancelling = state is PerformanceState.Cancelling || collecting
    val selectionEnabled = !active && !cancelling && !preparingOverlay
    UiDropdownPreference(
        items = PerformanceScenario.entries.map { stringResource(it.titleRes()) },
        selectedIndex = state.scenario.ordinal,
        title = stringResource(R.string.performance_scenario),
        startAction = {
            SemanticLeadingIcon(
                R.drawable.ic_material_symbol_format_list_bulleted,
                enabled = selectionEnabled,
            )
        },
        enabled = selectionEnabled,
        onSelectedIndexChange = { session.select(PerformanceScenario.entries[it]) },
    )
    if (state.scenario == PerformanceScenario.IDLE_APP) {
        UiDropdownPreference(
            items = listOf(stringResource(R.string.performance_mode_quick), stringResource(R.string.performance_mode_standard)),
            selectedIndex = state.plan.mode.ordinal,
            title = stringResource(R.string.performance_mode),
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_tune, enabled = selectionEnabled) },
            enabled = selectionEnabled,
            onSelectedIndexChange = { session.selectMode(PerformanceMode.entries[it]) },
        )
    }
    PerformancePlanRow(state.plan, enabled = selectionEnabled)
    TextButton(
        text = stringResource(
            when {
                collecting -> R.string.performance_collecting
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
