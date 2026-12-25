package com.chaners.guiyuan.ui.screens

import androidx.compose.animation.animateContentSize
import top.yukonga.miuix.kmp.glass.GlassMotion
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import java.util.Locale
import top.yukonga.miuix.kmp.basic.Icon
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerformanceProgress
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.system.PerformanceSession
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.system.performanceProgress
import com.chaners.guiyuan.system.GuidedCcStage
import com.chaners.guiyuan.system.guidedCcStage
import com.chaners.guiyuan.system.performanceMonotonicMs
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import com.chaners.guiyuan.system.PerformanceTimedPhase
import com.chaners.guiyuan.system.PerformancePhaseTiming
import com.chaners.guiyuan.system.TraceExecutionPhase
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import androidx.compose.foundation.layout.PaddingValues
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PerformanceExecutionContent(state: PerformanceState, session: PerformanceSession) {
    val round = state.executionRound()
    // Keep the heading and card mounted through all active states, including cancellation.
    TaskStageHeading(stringResource(R.string.performance_test_title), R.drawable.ic_material_symbol_speed, state.plan.taskSummary())
    val manual = state.plan.protocol?.manual == true
    SmallTitle(stringResource(if (manual) R.string.performance_capture_status else R.string.performance_progress), modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp, 8.dp))
    Card(modifier = Modifier.fillMaxWidth()) {
        if (manual) ManualPhaseProgress(state, session)
        else PhaseProgress(state, round, session)
        if (state.plan.requestsTrace) {
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            TraceExecutionRow(state, session)
        }
    }
}

@Composable
private fun TraceExecutionRow(state: PerformanceState, session: PerformanceSession) {
    val phase by session.tracePhase.collectAsState()
    val summary = if (state is PerformanceState.Cancelling) R.string.performance_trace_releasing
    else when (phase) {
        TraceExecutionPhase.WAITING -> R.string.performance_trace_waiting
        TraceExecutionPhase.STARTING -> R.string.performance_trace_starting
        TraceExecutionPhase.STARTED -> R.string.performance_trace_started
        TraceExecutionPhase.UNAVAILABLE -> R.string.performance_trace_start_unavailable
        TraceExecutionPhase.FINALIZING -> R.string.performance_trace_finalizing
    }
    BasicComponent(
        modifier = Modifier.animateContentSize(GlassMotion.default()),
        title = stringResource(R.string.performance_system_trace),
        summary = stringResource(summary),
        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_troubleshoot_outlined) },
    )
}

private fun PerformanceState.executionRound(): Int? = when (this) {
    is PerformanceState.Preparing -> round
    is PerformanceState.Running -> round
    is PerformanceState.Collecting -> round
    else -> null
}

@Composable
internal fun PerformanceExecutionFooter(state: PerformanceState, session: PerformanceSession) {
    if (state.plan.protocol?.manual == true) {
        ManualExecutionFooter(state, session)
        return
    }
    val round = state.executionRound()
    val collecting = state as? PerformanceState.Collecting
    val enabled = round != null && (collecting == null || (round < state.plan.mode.rounds && !collecting.stopAfterRound))
    TaskStageButton(
        text = stringResource(when {
            state is PerformanceState.Cancelling -> R.string.performance_cancelling
            collecting != null && enabled -> R.string.performance_stop_after_round
            collecting != null || round == null -> R.string.performance_collecting
            else -> R.string.performance_cancel
        }),
        enabled = enabled,
        primary = false,
        onClick = session::cancel,
    )
}

@Composable
private fun ManualExecutionFooter(state: PerformanceState, session: PerformanceSession) {
    val timing by session.phaseTiming.collectAsState()
    val active = state is PerformanceState.Running && timing?.phase == PerformanceTimedPhase.SAMPLING
    val finishing = state is PerformanceState.Collecting || timing?.endedMs != null
    val canCancel = !finishing && (state is PerformanceState.Preparing || state is PerformanceState.Running)
    // Keep both labels and geometry stable as the session moves into final collection.
    TaskStageActionPair(
        secondary = TaskStageAction(
            text = stringResource(R.string.performance_cancel),
            onClick = session::cancel,
            enabled = canCancel,
        ),
        primary = TaskStageAction(
            text = stringResource(R.string.performance_end_test),
            onClick = session::finishManual,
            enabled = active && !finishing,
        ),
    )
}

@Composable
private fun ManualPhaseProgress(state: PerformanceState, session: PerformanceSession) {
    val timing by session.phaseTiming.collectAsState()
    val phase = timing
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember(phase?.startedMs) { mutableLongStateOf(performanceMonotonicMs()) }
    LaunchedEffect(phase, lifecycle) {
        if (phase != null && phase.endedMs == null) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    now = performanceMonotonicMs()
                    delay(1_000L)
                }
            }
        }
    }
    val active = state is PerformanceState.Running && phase?.phase == PerformanceTimedPhase.SAMPLING
    val finishing = state is PerformanceState.Collecting || phase?.endedMs != null
    val elapsed = phase?.elapsedMs(now)?.div(1_000L)
    Row(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_material_symbol_timer),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(stringResource(R.string.performance_elapsed_time), style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            Text(
                elapsed?.let { String.format(Locale.getDefault(), "%02d:%02d:%02d", it / 3_600L, it / 60L % 60L, it % 60L) } ?: "—:—:—",
                style = MiuixTheme.textStyles.title1.copy(fontFeatureSettings = "tnum"),
            )
        }
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.performance_phase_status), style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Text(stringResource(when {
                state is PerformanceState.Cancelling -> R.string.performance_cancelling
                finishing -> R.string.performance_collecting
                active -> R.string.performance_capture_running
                else -> R.string.performance_preparing_sample
            }), style = MiuixTheme.textStyles.title3)
        }
    }
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
    PerformanceInstruction(state, 1, null, active, finishing && state is PerformanceState.Running)
}

@Composable
private fun PhaseProgress(state: PerformanceState, round: Int?, session: PerformanceSession) {
    val timing by session.phaseTiming.collectAsState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember(timing) { mutableLongStateOf(performanceMonotonicMs()) }
    LaunchedEffect(timing, lifecycle) {
        val end = timing?.deadlineMs
        if (end != null) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    now = performanceMonotonicMs()
                    if (now >= end) break
                    delay(minOf(1_000L, end - now))
                }
            }
        }
    }
    var previous by remember { mutableStateOf(ExecutionProgressSnapshot(1, PerformanceProgress(0f, 0, false))) }
    val stage = guidedCcStage(state, timing, now)
    val observed = round?.let {
        ExecutionProgressSnapshot(it, performanceProgress(state, it, timing, now), stage?.number ?: previous.stageNumber)
    }
    val snapshot = if (observed == null || observed.progress.fraction < previous.progress.fraction) previous else observed
    SideEffect { if (previous != snapshot) previous = snapshot }
    PhaseProgressCard(state, snapshot, stage, timing)
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
    val samplingStarted = state is PerformanceState.Running &&
        timing?.let { it.round == state.round && it.phase == PerformanceTimedPhase.SAMPLING } == true
    PerformanceInstruction(state, snapshot.round, stage, samplingStarted, snapshot.progress.awaitingBoundary && samplingStarted)
}

private data class ExecutionProgressSnapshot(val round: Int, val progress: PerformanceProgress, val stageNumber: Int = 0)

@Composable
private fun PerformanceInstruction(
    state: PerformanceState,
    round: Int,
    stage: GuidedCcStage?,
    samplingStarted: Boolean,
    awaitingBoundary: Boolean,
) {
    val collecting = state is PerformanceState.Collecting
    val protocol = state.plan.protocol
    val preparing = state is PerformanceState.Preparing
    val waiting = state is PerformanceState.Running && !samplingStarted
    val instructionTitle = when {
            state is PerformanceState.Cancelling -> R.string.performance_cancelling
            collecting || awaitingBoundary -> R.string.performance_collecting
            preparing && state.scenario == PerformanceScenario.IDLE_APP -> R.string.performance_hold_still
            preparing || waiting -> R.string.performance_instruction_wait
            state.scenario == PerformanceScenario.IDLE_APP -> R.string.performance_hold_still
            state.scenario == PerformanceScenario.FREE_REPRODUCTION -> R.string.performance_free_active_title
            state.scenario == PerformanceScenario.JANK_TRACE -> R.string.performance_trace_reproduce
            stage != null -> R.string.performance_instruction_cycle
            else -> R.string.performance_instruction_wait
    }
    val icon = when (instructionTitle) {
        R.string.performance_cancelling -> R.drawable.ic_material_symbol_cancel
        R.string.performance_collecting -> R.drawable.ic_material_symbol_fact_check
        R.string.performance_hold_still -> R.drawable.ic_material_symbol_smartphone
        R.string.performance_instruction_cycle -> R.drawable.ic_material_symbol_swipe
        R.string.performance_free_active_title -> R.drawable.ic_material_symbol_bug_report
        R.string.performance_trace_reproduce -> R.drawable.ic_material_symbol_troubleshoot_outlined
        else -> R.drawable.ic_material_symbol_timer
    }
    BasicComponent(
        modifier = Modifier.animateContentSize(GlassMotion.default()),
        title = stringResource(instructionTitle),
        startAction = { SemanticLeadingIcon(icon) },
        summary = when {
            state is PerformanceState.Cancelling -> stringResource(R.string.performance_guide_cancelling_summary)
            collecting && (round == state.plan.mode.rounds || (state as PerformanceState.Collecting).stopAfterRound) ->
                stringResource(R.string.performance_collecting_final)
            collecting -> stringResource(R.string.performance_collecting_next)
            awaitingBoundary -> stringResource(R.string.performance_waiting_boundary)
            preparing && state.scenario == PerformanceScenario.IDLE_APP -> stringResource(R.string.performance_app_idle_active)
            preparing || waiting -> stringResource(R.string.performance_preparation_wait)
            state.scenario == PerformanceScenario.IDLE_APP -> stringResource(R.string.performance_app_idle_active)
            state.scenario == PerformanceScenario.FREE_REPRODUCTION -> stringResource(R.string.performance_free_active)
            state.scenario == PerformanceScenario.JANK_TRACE -> stringResource(R.string.performance_trace_active)
            stage != null -> stringResource(R.string.performance_cc_stage_instruction)
            protocol?.guidedCycleSeconds != null -> stringResource(R.string.performance_cc_wait_for_stage)
            else -> stringResource(R.string.performance_protocol_unavailable)
        },
    )
}

@Composable
private fun PhaseProgressCard(
    state: PerformanceState,
    snapshot: ExecutionProgressSnapshot,
    stage: GuidedCcStage?,
    timing: PerformancePhaseTiming?,
) {
    val (round, progress, stageNumber) = snapshot
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            PhaseCountdown(state, progress, stage, Modifier.weight(1f))
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    stringResource(if (state.scenario == PerformanceScenario.CONTROL_CENTER) R.string.performance_cc_stage_label else R.string.performance_round_label),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    if (state.scenario == PerformanceScenario.CONTROL_CENTER) {
                        val stages = state.plan.protocol?.guidedCycles ?: 0
                        val number = stage?.number ?: stageNumber
                        stringResource(R.string.performance_round_count, number, stages)
                    } else stringResource(R.string.performance_round_count, round, state.plan.mode.rounds),
                    style = MiuixTheme.textStyles.title1.copy(fontFeatureSettings = "tnum"),
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.performance_overall_progress),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            PerformanceProgressIndicator(state, timing, progress.fraction)
        }
    }
}

@Composable
private fun PhaseCountdown(
    state: PerformanceState,
    progress: PerformanceProgress,
    stage: GuidedCcStage?,
    modifier: Modifier,
) {
    val seconds = when (state) {
        is PerformanceState.Collecting, is PerformanceState.Cancelling -> null
        else -> stage?.secondsLeft ?: progress.phaseRemainingSeconds
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_material_symbol_timer),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                stringResource(R.string.performance_countdown_label),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Text(
            text = seconds?.let { String.format(Locale.getDefault(), "%02d:%02d", it / 60, it % 60) } ?: "—:—",
            style = MiuixTheme.textStyles.title1.copy(fontFeatureSettings = "tnum"),
        )
    }
}
