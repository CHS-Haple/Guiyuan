package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PerformanceExecutionContent(state: PerformanceState, session: PerformanceSession, onCancel: () -> Unit) {
    val round = when (state) {
        is PerformanceState.Preparing -> state.round
        is PerformanceState.Running -> state.round
        is PerformanceState.Collecting -> state.round
        else -> null
    }
    val title = when (state) {
        is PerformanceState.Preparing -> R.string.performance_prepare_running
        is PerformanceState.Running -> R.string.performance_cpu_sampling
        is PerformanceState.Collecting -> R.string.performance_collecting
        else -> R.string.performance_cancelling
    }
    TaskStageHeading(stringResource(title), R.drawable.ic_material_symbol_speed, state.plan.taskSummary())
    if (round != null) {
        SmallTitle(stringResource(R.string.performance_progress))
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
    } else CheckNote(stringResource(R.string.performance_guide_cancelling_summary))
    Spacer(Modifier.height(24.dp))
    val collecting = state as? PerformanceState.Collecting
    val enabled = round != null && (collecting == null || (round < state.plan.mode.rounds && !collecting.stopAfterRound))
    TaskStageButton(
        text = stringResource(if (collecting != null) R.string.performance_stop_after_round else R.string.performance_cancel),
        enabled = enabled,
        primary = false,
        onClick = onCancel,
    )
}

@Composable
private fun PhaseProgress(state: PerformanceState, round: Int, session: PerformanceSession) {
    val deadline by session.phaseDeadline.collectAsState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember(deadline) { mutableLongStateOf(System.nanoTime() / 1_000_000L) }
    LaunchedEffect(deadline, lifecycle) {
        val end = deadline
        if (end != null) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    now = System.nanoTime() / 1_000_000L
                    if (now >= end) break
                    delay(1_000L)
                }
            }
        }
    }
    val protocol = state.plan.protocol
    val elapsedFraction = when (state) {
        is PerformanceState.Preparing -> 0f
        is PerformanceState.Collecting -> 1f
        is PerformanceState.Running -> if (deadline != null && protocol != null) {
            1f - ((requireNotNull(deadline) - now).coerceAtLeast(0L) / (protocol.duration.seconds * 1_000f)).coerceIn(0f, 1f)
        } else 0f
        else -> 0f
    }
    LinearProgressIndicator(
        progress = { (round - 1 + elapsedFraction) / state.plan.mode.rounds },
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
    if ((state is PerformanceState.Preparing || state is PerformanceState.Running) && deadline != null) {
        val remaining = ((requireNotNull(deadline) - now).coerceAtLeast(0L) + 999) / 1_000
        BasicComponent(
            title = stringResource(R.string.performance_remaining_time),
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_timer) },
            endActions = {
                Text(
                    text = if (remaining == 0L) stringResource(R.string.performance_waiting_boundary)
                    else stringResource(R.string.performance_seconds, remaining.toInt()),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            },
        )
    }
}
