package com.chaners.guiyuan.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.chaners.guiyuan.R
import com.chaners.guiyuan.performance.ActivitySummary
import com.chaners.guiyuan.system.ModuleActivityOutcome
import com.chaners.guiyuan.system.PerformanceLifecycleStage
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.PerformanceScenario
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.preference.ArrowPreference

internal enum class RoundCategory(@StringRes val titleRes: Int, @StringRes val summaryRes: Int, val module: Boolean = true) {
    MODEL(R.string.performance_category_model, R.string.performance_category_model_summary),
    TIMING(R.string.performance_group_timing, R.string.performance_category_timing_summary),
    SLOW(R.string.performance_slow_paths, R.string.performance_category_slow_summary),
    STATE(R.string.performance_group_state, R.string.performance_category_state_summary),
    DISPATCH(R.string.performance_category_dispatch, R.string.performance_category_dispatch_summary),
    LIFECYCLE(R.string.performance_group_lifecycle, R.string.performance_category_lifecycle_summary),
    RESOURCES(R.string.performance_cpu_title, R.string.performance_category_resource_summary, false),
    ENVIRONMENT(R.string.performance_environment_title, R.string.performance_category_environment_summary, false),
    TRACE(R.string.performance_system_trace, R.string.performance_category_trace_summary, false),
}

@Composable
internal fun DetailRoundMenu(round: PerformanceRound, showTrace: Boolean, onOpen: (RoundCategory) -> Unit) {
    round.issue?.let { issue ->
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            DetailSummaryRow(R.string.performance_round_status, stringResource(issue.summaryRes()))
        }
    }
    DetailGroup(stringResource(R.string.performance_group_module_diagnostics)) {
        RoundCategory.entries.filter { it.module }.forEach { CategoryEntry(it, onOpen) }
    }
    DetailGroup(stringResource(R.string.performance_group_system_diagnostics)) {
        RoundCategory.entries.filterNot { it.module }.filter { showTrace || it != RoundCategory.TRACE }
            .forEach { CategoryEntry(it, onOpen) }
    }
}

@Composable
internal fun CategoryEntry(category: RoundCategory, onOpen: (RoundCategory) -> Unit, summary: String? = null) {
    ArrowPreference(
        title = stringResource(category.titleRes),
        summary = summary ?: stringResource(category.summaryRes),
        startAction = { SemanticLeadingIcon(performanceDetailIcon(category.titleRes)) },
        onClick = { onOpen(category) },
    )
}

@Composable
internal fun RoundCategoryContent(
    category: RoundCategory,
    round: PerformanceRound,
    scenario: PerformanceScenario,
    showModuleBuild: Boolean,
    installedBuild: String?,
) {
    val sample = (round.activity as? ModuleActivityOutcome.Measured)?.value
    val summary = sample?.summary
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        when (category) {
            RoundCategory.MODEL -> {
                ModuleActivityRows(round.activity, showModuleBuild, installedBuild)
                if (scenario == PerformanceScenario.CONTROL_CENTER ||
                    summary?.ccVisibility != null || summary?.ccExpansionEvidence != null) {
                    CcVisibilityRow(round.activity)
                }
            }
            RoundCategory.RESOURCES -> PerformanceFinishedOutcome(round.outcome)
            RoundCategory.ENVIRONMENT -> RoundEnvironmentRows(round)
            RoundCategory.TRACE -> TraceResultRow(round.trace, detailed = true)
            else -> {
                if (summary == null) {
                    val unavailable = round.activity as? ModuleActivityOutcome.Unavailable
                    DetailSummaryRow(R.string.performance_activity_unavailable,
                        stringResource(unavailable?.reason?.summaryRes() ?: R.string.performance_unavailable))
                } else {
                    ModuleCategoryContent(category, summary, sample.lifecycleStages)
                }
            }
        }
    }
}

@Composable
private fun ModuleCategoryContent(
    category: RoundCategory,
    summary: ActivitySummary,
    stages: List<PerformanceLifecycleStage>?,
) {
    when (category) {
        RoundCategory.TIMING -> ActivityPathTimingRows(summary)
        RoundCategory.SLOW -> SlowCallRows(summary)
        RoundCategory.STATE -> StateReceiptRow(summary.stateReceipts, summary.statePathTiming,
            summary.observedUntilElapsedMs - summary.observedFromElapsedMs)
        RoundCategory.DISPATCH -> DispatchRows(summary)
        RoundCategory.LIFECYCLE -> {
            LifecycleRows(stages)
            ListenerRows(summary)
        }
        else -> Unit
    }
}

/** Keep category Back inside the active sheet; its host owns all real dismissals. */
@Composable
internal fun CategoryBackHandler(show: Boolean, onBack: () -> Unit) {
    if (LocalNavigationEventDispatcherOwner.current != null) {
        val state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
        NavigationBackHandler(state = state, isBackEnabled = show, onBackCompleted = onBack)
    }
}
