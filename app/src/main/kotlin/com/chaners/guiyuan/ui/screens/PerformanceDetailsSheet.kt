package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.CpuOutcome
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.ui.components.UiOverlayBottomSheet
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.glass.GlassCard
import androidx.compose.foundation.layout.PaddingValues
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PerformanceDetailsSheet(
    show: Boolean,
    rounds: List<PerformanceRound>,
    scenario: PerformanceScenario,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(show) { if (show) scroll.scrollTo(0) }
    val scrollOffset = remember(scroll) { { scroll.value.toFloat() } }
    UiOverlayBottomSheet(
        show = show,
        modifier = Modifier.fillMaxHeight(0.85f),
        title = stringResource(R.string.performance_details),
        backgroundColor = MiuixTheme.colorScheme.surface,
        progressiveBlur = true,
        scrollOffset = scrollOffset,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(scroll).padding(padding)
                .padding(horizontal = BottomSheetDefaults.insideMargin.width).padding(bottom = 12.dp),
        ) {
            rounds.forEachIndexed { index, round ->
                SmallTitle(stringResource(R.string.performance_round_number, index + 1), modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp, 8.dp))
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        title = stringResource(R.string.performance_round_status),
                        summary = round.issue?.let { stringResource(it.summaryRes()) }
                            ?: stringResource(if (round.outcome is CpuOutcome.Measured) R.string.performance_round_measured else R.string.performance_cpu_failed),
                    )
                }
                SmallTitle(stringResource(R.string.performance_cpu_title), modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp, 8.dp))
                GlassCard(modifier = Modifier.fillMaxWidth()) { PerformanceFinishedOutcome(round.outcome) }
                SmallTitle(stringResource(R.string.performance_activity_title), modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp, 8.dp))
                GlassCard(modifier = Modifier.fillMaxWidth()) { ModuleActivityRows(round.activity) }
                SmallTitle(stringResource(R.string.performance_environment_title), modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp, 8.dp))
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    RoundEnvironmentRows(round)
                    if (scenario == PerformanceScenario.CONTROL_CENTER) CcVisibilityRow(round.activity)
                }
            }
        }
    }
}
