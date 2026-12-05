package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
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
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.system.PerformanceSession
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.system.performanceProgress
import com.chaners.guiyuan.system.performanceMonotonicMs
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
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
            BasicComponent(
                title = stringResource(R.string.performance_sampling_progress),
                endActions = {
                    Text(
                        stringResource(R.string.performance_round_count, round, state.plan.mode.rounds),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                },
            )
            PhaseProgress(state, round, session)
            BasicComponent(
                title = stringResource(R.string.performance_screen_status),
                startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_light_mode) },
                summary = stringResource(
                    if (state.scenario == PerformanceScenario.IDLE_APP) R.string.performance_screen_auto
                    else R.string.performance_instruction_bright,
                ),
            )
        }
        CheckNote(stringResource(
            when {
                state is PerformanceState.Collecting && round == state.plan.mode.rounds -> R.string.performance_collecting_final
                state is PerformanceState.Collecting -> R.string.performance_collecting_next
                state.scenario == PerformanceScenario.IDLE_APP -> R.string.performance_app_idle_active
                else -> R.string.performance_instruction_external_active
            },
        ))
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
    // Lambda-backed native indicator reads the same monotonic state as the countdown.
    LinearProgressIndicator(
        progress = { performanceProgress(state, round, timing, now).fraction },
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
    val progress = performanceProgress(state, round, timing, now)
    if (state !is PerformanceState.Collecting) {
        BasicComponent(
            title = stringResource(R.string.performance_remaining_time),
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_timer) },
            endActions = {
                val remaining = progress.remainingSeconds
                Text(
                    text = when {
                        progress.awaitingBoundary && state is PerformanceState.Preparing -> stringResource(R.string.performance_preparing_sample)
                        progress.awaitingBoundary -> stringResource(R.string.performance_waiting_boundary)
                        remaining >= 60 -> stringResource(R.string.performance_minutes_seconds, remaining / 60, remaining % 60)
                        else -> stringResource(R.string.performance_seconds, remaining)
                    },
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            },
        )
    }
}
