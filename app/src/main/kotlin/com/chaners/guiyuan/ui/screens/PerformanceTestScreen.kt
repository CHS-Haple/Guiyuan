package com.chaners.guiyuan.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerformanceInterruption
import com.chaners.guiyuan.system.PerformancePlan
import com.chaners.guiyuan.system.PerformanceScenario
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.basic.Text
import com.chaners.guiyuan.ui.glass.GlassIconButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PerformanceTestScreen(onBack: () -> Unit, onOpenTask: (Boolean) -> Unit, onOpenHistory: () -> Unit) {
    val session = (LocalContext.current.applicationContext as GyApplication).performanceSession
    val state by session.state.collectAsState()
    val busy by session.busy.collectAsState()
    val historyBusy by session.historyAccess.historyBusy.collectAsState()
    val plan = session.proposedPlan()
    val menus = rememberPerformanceConfigMenus()
    SettingsPage(
        title = stringResource(R.string.performance_test_title),
        onBack = onBack,
        actions = { PerformanceHistoryAction(onOpenHistory) },
        overlay = {
            PerformanceConfigPopups(menus, state.plan, !busy, session::select, session::selectMode)
        },
        bottomBar = {
            PerformanceStageFooter {
                TaskStageButton(
                    text = stringResource(if (busy) R.string.performance_open_running else R.string.guide_continue),
                    enabled = !historyBusy,
                    onClick = { onOpenTask(false) },
                )
            }
        },
    ) {
        Section(titleRes = R.string.performance_configuration, key = "performance-config") {
            PerformanceConfigRows(state.plan, menus, enabled = !busy)
            SwitchPreference(
                title = stringResource(R.string.performance_system_trace),
                summary = stringResource(R.string.performance_system_trace_summary),
                startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_troubleshoot_outlined, enabled = !busy) },
                checked = plan.systemTrace,
                enabled = !busy,
                onCheckedChange = session::selectSystemTrace,
            )
            PerformancePlanRow(plan)
        }
        Section(titleRes = R.string.performance_cpu_scope_title, key = "performance-scope") {
            BasicComponent(
                title = stringResource(R.string.performance_activity_title),
                summary = stringResource(R.string.performance_scope_activity),
                startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_extension) },
            )
            BasicComponent(
                title = stringResource(R.string.performance_cpu_title),
                summary = stringResource(R.string.performance_scope_resources),
                startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_memory) },
            )
            AnimatedVisibility(
                visible = plan.requestsTrace,
                enter = expandVertically(GlassMotion.barExpand(), expandFrom = Alignment.Top, clip = false) +
                    fadeIn(GlassMotion.fadeIn()),
                exit = shrinkVertically(GlassMotion.barCollapse(), shrinkTowards = Alignment.Top, clip = false) +
                    fadeOut(GlassMotion.fadeOut()),
            ) {
                BasicComponent(
                    title = stringResource(R.string.performance_system_events),
                    summary = stringResource(R.string.performance_scope_trace),
                    startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_troubleshoot_outlined) },
                )
            }
        }
        item(key = "scope-note") {
            Text(
                text = stringResource(R.string.performance_scope_limit),
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 4.dp),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun PerformanceHistoryAction(onOpenHistory: () -> Unit) {
    val label = stringResource(R.string.performance_history_title)
    TooltipBox(text = label) {
        GlassIconButton(onClick = onOpenHistory) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.ListView, defaultSize = 28.dp),
                contentDescription = label,
            )
        }
    }
}

@Composable
private fun PerformancePlanRow(plan: PerformancePlan) {
    val protocol = plan.protocol
    BasicComponent(
        modifier = Modifier.animateContentSize(GlassMotion.default()),
        title = stringResource(if (protocol?.manual == true) R.string.performance_completion_mode else R.string.performance_estimated_time),
        startAction = { SemanticLeadingIcon(if (protocol?.manual == true) performanceDetailIcon(R.string.performance_completion_mode) else R.drawable.ic_material_symbol_timer) },
        summary = if (protocol == null) stringResource(R.string.performance_protocol_unavailable)
        else if (protocol.manual) stringResource(R.string.performance_manual_end)
        else {
            val seconds = (protocol.preparationSeconds + requireNotNull(protocol.duration).seconds) * plan.mode.rounds
            val duration = if (seconds >= 60) stringResource(R.string.performance_minutes_seconds, seconds / 60, seconds % 60)
                else stringResource(R.string.performance_seconds, seconds)
            stringResource(R.string.performance_estimated_rounds, duration, plan.mode.rounds)
        },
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
    PerformanceInterruption.MODULE_CONNECTION_LOST -> R.string.performance_module_connection_lost
    PerformanceInterruption.BACKGROUND_UNAVAILABLE -> R.string.performance_background_unavailable
}

internal fun PerformanceScenario.titleRes(): Int = when (this) {
    PerformanceScenario.IDLE_APP -> R.string.performance_app_idle
    PerformanceScenario.IDLE_HOME -> R.string.performance_guide_idle_title
    PerformanceScenario.CONTROL_CENTER -> R.string.performance_guide_interaction_title
    PerformanceScenario.FREE_REPRODUCTION -> R.string.performance_free_reproduction
    PerformanceScenario.JANK_TRACE -> R.string.performance_trace_title
}

@Composable
internal fun PerformancePlan.guideText(): String {
    val current = protocol
    return when (scenario) {
        PerformanceScenario.IDLE_APP -> stringResource(R.string.performance_app_idle_guide)
        PerformanceScenario.IDLE_HOME -> stringResource(R.string.performance_protocol_unavailable)
        PerformanceScenario.FREE_REPRODUCTION -> stringResource(R.string.performance_free_guide)
        PerformanceScenario.JANK_TRACE -> stringResource(R.string.performance_trace_guide)
        PerformanceScenario.CONTROL_CENTER -> if (current == null) {
            stringResource(R.string.performance_protocol_unavailable)
        } else stringResource(
            R.string.performance_guide_interaction_summary,
            current.preparationSeconds, requireNotNull(current.guidedCycleSeconds), current.guidedCycles,
        )
    }
}
