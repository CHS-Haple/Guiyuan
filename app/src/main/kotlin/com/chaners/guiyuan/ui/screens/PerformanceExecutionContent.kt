package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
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
import com.chaners.guiyuan.system.performanceMonotonicMs
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import androidx.compose.foundation.layout.PaddingValues
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PerformanceExecutionContent(state: PerformanceState, session: PerformanceSession) {
    val round = state.executionRound()
    val title = when (state) {
        is PerformanceState.Preparing -> R.string.performance_prepare_running
        is PerformanceState.Running -> R.string.performance_cpu_sampling
        is PerformanceState.Collecting -> R.string.performance_collecting
        is PerformanceState.Cancelling -> R.string.performance_cancelling
        else -> R.string.performance_collecting
    }
    TaskStageHeading(stringResource(title), R.drawable.ic_material_symbol_speed, state.plan.taskSummary())
    if (round != null) {
        SmallTitle(stringResource(R.string.performance_progress), modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp, 8.dp))
        Card(modifier = Modifier.fillMaxWidth()) {
            PhaseProgress(state, round, session)
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            PerformanceInstruction(state, round)
        }
    } else CheckNote(stringResource(if (state is PerformanceState.Cancelling) R.string.performance_guide_cancelling_summary else R.string.performance_collecting_final))
}

private fun PerformanceState.executionRound(): Int? = when (this) {
    is PerformanceState.Preparing -> round
    is PerformanceState.Running -> round
    is PerformanceState.Collecting -> round
    else -> null
}

@Composable
internal fun PerformanceExecutionFooter(state: PerformanceState, onCancel: () -> Unit) {
    val round = state.executionRound()
    val collecting = state as? PerformanceState.Collecting
    val enabled = round != null && (collecting == null || (round < state.plan.mode.rounds && !collecting.stopAfterRound))
    TaskStageButton(
        text = stringResource(when {
            collecting != null -> R.string.performance_stop_after_round
            round == null && state !is PerformanceState.Cancelling -> R.string.performance_collecting
            else -> R.string.performance_cancel
        }),
        enabled = enabled,
        primary = false,
        onClick = onCancel,
    )
}

@Composable
private fun PhaseProgress(state: PerformanceState, round: Int, session: PerformanceSession) {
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
    PhaseProgressCard(state, round, performanceProgress(state, round, timing, now))
}

@Composable
private fun PerformanceInstruction(state: PerformanceState, round: Int) {
    val collecting = state is PerformanceState.Collecting
    val protocol = state.plan.protocol
    BasicComponent(
        title = stringResource(when {
            collecting -> R.string.performance_collecting
            state is PerformanceState.Preparing -> R.string.performance_instruction_wait
            state.scenario == PerformanceScenario.IDLE_APP -> R.string.performance_hold_still
            else -> R.string.performance_instruction_cycle
        }),
        summary = when {
            collecting && round == state.plan.mode.rounds -> stringResource(R.string.performance_collecting_final)
            collecting -> stringResource(R.string.performance_collecting_next)
            state is PerformanceState.Preparing -> stringResource(R.string.performance_preparation_wait)
            state.scenario == PerformanceScenario.IDLE_APP -> stringResource(R.string.performance_app_idle_active)
            protocol?.guidedCycleSeconds != null -> stringResource(R.string.performance_cc_active, requireNotNull(protocol.guidedCycleSeconds), protocol.guidedCycles)
            else -> stringResource(R.string.performance_protocol_unavailable)
        },
    )
}

@Composable
private fun PhaseProgressCard(state: PerformanceState, round: Int, progress: PerformanceProgress) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_material_symbol_timer),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Text(
                        stringResource(when (state) {
                            is PerformanceState.Preparing -> R.string.performance_prepare_remaining
                            is PerformanceState.Collecting -> R.string.performance_phase_status
                            else -> R.string.performance_round_remaining
                        }),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                val seconds = progress.phaseRemainingSeconds
                Text(
                    text = when {
                        state is PerformanceState.Collecting -> stringResource(R.string.performance_sampling_complete)
                        progress.awaitingBoundary && state is PerformanceState.Preparing -> stringResource(R.string.performance_preparing_sample)
                        progress.awaitingBoundary -> stringResource(R.string.performance_waiting_boundary)
                        seconds == null -> stringResource(R.string.performance_preparing_sample)
                        else -> String.format(Locale.getDefault(), "%02d:%02d", seconds / 60, seconds % 60)
                    },
                    style = if (seconds != null && !progress.awaitingBoundary) MiuixTheme.textStyles.title1
                        else MiuixTheme.textStyles.headline1,
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.performance_round_label),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    stringResource(R.string.performance_round_count, round, state.plan.mode.rounds),
                    style = MiuixTheme.textStyles.title3,
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.performance_overall_progress),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
        }
    }
}
