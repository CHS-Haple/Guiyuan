package com.chaners.guiyuan.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.performance.ActivityPathTiming
import com.chaners.guiyuan.performance.ActivitySummary
import com.chaners.guiyuan.performance.DispatchPath
import com.chaners.guiyuan.performance.OwnedActivityEvent
import com.chaners.guiyuan.performance.OwnedWorkPath
import com.chaners.guiyuan.performance.SlowPath
import com.chaners.guiyuan.system.ModuleActivityOutcome
import com.chaners.guiyuan.system.PerformanceLifecycleStage
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.PerformanceScenario
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class RoundCategory(@StringRes val titleRes: Int, @StringRes val summaryRes: Int) {
    MODEL(R.string.performance_category_model, R.string.performance_category_model_summary),
    TIMING(R.string.performance_group_timing, R.string.performance_category_timing_summary),
    SLOW(R.string.performance_slow_paths, R.string.performance_category_slow_summary),
    STATE(R.string.performance_group_state, R.string.performance_category_state_summary),
    DISPATCH(R.string.performance_category_dispatch, R.string.performance_category_dispatch_summary),
    LIFECYCLE(R.string.performance_group_lifecycle, R.string.performance_category_lifecycle_summary),
    RESOURCES(R.string.performance_cpu_title, R.string.performance_category_resource_summary),
    ENVIRONMENT(R.string.performance_environment_title, R.string.performance_category_environment_summary),
    TRACE(R.string.performance_system_trace, R.string.performance_category_trace_summary),
}

@Composable
internal fun DetailRoundMenu(round: PerformanceRound, showTrace: Boolean, onOpen: (RoundCategory) -> Unit) {
    round.issue?.let { issue ->
        DetailGroup(stringResource(R.string.performance_round_status)) {
            DetailSummaryRow(R.string.performance_round_status, stringResource(issue.summaryRes()))
        }
    }
    DetailGroup(stringResource(R.string.performance_group_module_diagnostics)) {
        RoundCategory.entries.take(6).forEach { CategoryEntry(it, onOpen) }
    }
    DetailGroup(stringResource(R.string.performance_group_system_diagnostics)) {
        RoundCategory.entries.drop(6).filter { showTrace || it != RoundCategory.TRACE }
            .forEach { CategoryEntry(it, onOpen) }
    }
}

@Composable
internal fun CategoryEntry(category: RoundCategory, onOpen: (RoundCategory) -> Unit) {
    ArrowPreference(
        title = stringResource(category.titleRes),
        summary = stringResource(category.summaryRes),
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
    top.yukonga.miuix.kmp.glass.GlassCard(modifier = androidx.compose.ui.Modifier.fillMaxWidth()) {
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
                    ModuleCategoryContent(category, summary, sample?.lifecycleStages)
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

@Composable
internal fun OverviewActivityRows(summary: ActivitySummary) {
    DetailValueRow(R.string.performance_activity_evaluations,
        stringResource(R.string.performance_findings_count, summary.modelEvaluations))
    DetailValueRow(R.string.performance_activity_model_changes,
        stringResource(R.string.performance_findings_count, summary.modelChanges))
    DetailValueRow(R.string.performance_activity_redraws,
        stringResource(R.string.performance_findings_count, summary.redrawRequests))
    DetailValueRow(R.string.performance_activity_draws,
        stringResource(R.string.performance_findings_count, summary.completedDraws))
    val paths = summary.ownedWorkTiming?.takeIf { it.valid() }?.paths
    MetricBlock(R.string.performance_render_boundaries) {
        MetricPairs(listOf(OwnedWorkPath.HOME_LAYOUT, OwnedWorkPath.CC_LAYOUT).map { path ->
            ownedPathLabels.getValue(path) to (paths?.getOrNull(path.ordinal)?.samples?.let {
                stringResource(R.string.performance_findings_count, it)
            } ?: stringResource(R.string.performance_unavailable))
        })
    }
    val slow = summary.slowPaths?.takeIf {
        it.valid(summary.observedUntilElapsedMs - summary.observedFromElapsedMs)
    }
    DetailValueRow(R.string.performance_slow_paths,
        slow?.let { stringResource(R.string.performance_findings_count, it.eligibleCount) }
            ?: stringResource(R.string.performance_unavailable))
}

@Composable
private fun SlowCallRows(summary: ActivitySummary) {
    val evidence = summary.slowPaths?.takeIf { it.valid(summary.observedUntilElapsedMs - summary.observedFromElapsedMs) }
    if (evidence == null) {
        DetailSummaryRow(R.string.performance_slow_paths, stringResource(R.string.performance_unavailable))
        return
    }
    MetricBlock(R.string.performance_slow_paths) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricPairs(listOf(
                R.string.performance_metric_threshold_count to evidence.eligibleCount.toString(),
                R.string.performance_metric_retained_count to evidence.events.size.toString(),
            ))
            evidence.events.sortedByDescending { it.durationNs }.forEach { event ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    EvidenceTitle(slowPathLabel(event.path))
                    Text(timingMilliseconds(event.durationNs.toDouble()), style = MiuixTheme.textStyles.title3)
                    MetricCaption(stringResource(R.string.performance_slow_offset, event.startOffsetNs / 1_000_000_000.0))
                    event.linuxTid?.let { MetricCaption(stringResource(R.string.performance_linux_tid, it)) }
                }
            }
            MetricNote(R.string.performance_slow_paths_note)
        }
    }
}

@Composable
private fun slowPathLabel(path: SlowPath): String {
    val owned = OwnedWorkPath.entries.firstOrNull { it.slowPath == path }
    if (owned != null) return stringResource(ownedPathLabels.getValue(owned))
    val parts = when (path) {
        SlowPath.MODEL -> R.string.performance_model_timing to null
        SlowPath.DRAW -> R.string.performance_draw_timing to null
        SlowPath.MODEL_HOME -> R.string.performance_model_surface_home to R.string.performance_model_timing
        SlowPath.MODEL_CONTROL_CENTER -> R.string.performance_model_surface_cc to R.string.performance_model_timing
        SlowPath.MODEL_KEYGUARD -> R.string.performance_model_surface_keyguard to R.string.performance_model_timing
        SlowPath.MODEL_AOD -> R.string.performance_model_surface_aod to R.string.performance_model_timing
        SlowPath.DRAW_HOME -> R.string.performance_model_surface_home to R.string.performance_draw_timing
        SlowPath.DRAW_CONTROL_CENTER -> R.string.performance_model_surface_cc to R.string.performance_draw_timing
        SlowPath.DRAW_KEYGUARD -> R.string.performance_model_surface_keyguard to R.string.performance_draw_timing
        SlowPath.DRAW_AOD -> R.string.performance_model_surface_aod to R.string.performance_draw_timing
        SlowPath.BATTERY_PUBLISHED -> R.string.section_battery to R.string.performance_slow_published
        SlowPath.BATTERY_NOT_PUBLISHED -> R.string.section_battery to R.string.performance_slow_not_published
        SlowPath.WIFI_PUBLISHED -> R.string.performance_receipts_wifi to R.string.performance_slow_published
        SlowPath.WIFI_NOT_PUBLISHED -> R.string.performance_receipts_wifi to R.string.performance_slow_not_published
        SlowPath.MOBILE_PUBLISHED -> R.string.performance_receipts_mobile to R.string.performance_slow_published
        SlowPath.MOBILE_NOT_PUBLISHED -> R.string.performance_receipts_mobile to R.string.performance_slow_not_published
        else -> return path.name
    }
    return parts.second?.let { stringResource(R.string.performance_slow_location, stringResource(parts.first), stringResource(it)) }
        ?: stringResource(parts.first)
}

@Composable
private fun EvidenceTitle(text: String) {
    Text(text, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onBackground)
}

private val dispatchLabels = mapOf(
    DispatchPath.FEATURE to R.string.performance_dispatch_feature,
    DispatchPath.VISUAL to R.string.performance_dispatch_visual,
    DispatchPath.FONT to R.string.performance_dispatch_font,
)

@Composable
private fun DispatchRows(summary: ActivitySummary) {
    val paths = summary.dispatchTiming?.takeIf { it.valid() }?.paths
    dispatchLabels.forEach { (path, label) ->
        MetricBlock(label) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DispatchTiming(R.string.performance_dispatch_queue, paths?.get(path.ordinal * 2))
                DispatchTiming(R.string.performance_dispatch_execution, paths?.get(path.ordinal * 2 + 1))
            }
        }
    }
    val counts = summary.ownedActivity?.takeIf { it.valid() }?.counts
    if (counts == null) {
        DetailSummaryRow(R.string.performance_dispatch_operations, stringResource(R.string.performance_unavailable))
        return
    }
    MetricBlock(R.string.performance_dispatch_operations) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPairs(listOf(
                R.string.performance_dispatch_host to counts[OwnedActivityEvent.MAIN_DISPATCH_HOST_ACCEPTED.ordinal].toString(),
                R.string.performance_dispatch_handler to counts[OwnedActivityEvent.MAIN_DISPATCH_HANDLER_ACCEPTED.ordinal].toString(),
                R.string.performance_dispatch_rejected to counts[OwnedActivityEvent.MAIN_DISPATCH_REJECTED.ordinal].toString(),
                R.string.performance_dispatch_font_accepted to counts[OwnedActivityEvent.FONT_DISPATCH_ACCEPTED.ordinal].toString(),
                R.string.performance_dispatch_font_rejected to counts[OwnedActivityEvent.FONT_DISPATCH_REJECTED.ordinal].toString(),
            ))
            MetricNote(R.string.performance_dispatch_note)
        }
    }
}

@Composable
private fun DispatchTiming(@StringRes label: Int, timing: ActivityPathTiming?) {
    EvidenceTitle(stringResource(label))
    if (timing == null || timing.samples == 0L) {
        MetricNote(if (timing == null) R.string.performance_unavailable else R.string.performance_timing_no_samples)
    } else {
        MetricPairs(listOf(
            R.string.performance_metric_mean to timingMilliseconds(requireNotNull(timing.meanNs)),
            R.string.performance_metric_max to timingMilliseconds(timing.maxNs.toDouble()),
            R.string.performance_metric_total to timingMilliseconds(timing.totalNs.toDouble()),
            R.string.performance_metric_samples to timing.samples.toString(),
        ))
        TimingDistribution(timing)
    }
}

private val stageLabels = mapOf(
    "runtimeBindings" to R.string.performance_stage_runtime_bindings,
    "compatibility" to R.string.performance_stage_compatibility,
    "homePresentation" to R.string.performance_stage_home_presentation,
    "statusIconObserver" to R.string.performance_stage_status_icon_observer,
    "statusHostHook" to R.string.performance_stage_status_host_hook,
    "batterySource" to R.string.performance_stage_battery_source,
    "networkSource" to R.string.performance_stage_network_source,
    "presentationSources" to R.string.performance_stage_presentation_sources,
    "controlCenterSource" to R.string.performance_stage_control_center_source,
    "islandSource" to R.string.performance_stage_island_source,
    "prepareTransfer" to R.string.performance_stage_prepare_transfer,
    "retirement" to R.string.performance_stage_retirement,
    "readTransfer" to R.string.performance_stage_read_transfer,
    "takeoverHooks" to R.string.performance_stage_takeover_hooks,
    "sourceInstallation" to R.string.performance_stage_source_installation,
    "mainRestore" to R.string.performance_stage_main_restore,
    "bindDiagnostics" to R.string.performance_stage_bind_diagnostics,
    "bindFeatures" to R.string.performance_stage_bind_features,
    "bindVisuals" to R.string.performance_stage_bind_visuals,
    "sandboxBindRequest" to R.string.performance_stage_sandbox_bind_request,
)

@Composable
private fun LifecycleRows(stages: List<PerformanceLifecycleStage>?) {
    if (stages.isNullOrEmpty()) {
        DetailSummaryRow(R.string.performance_lifecycle_stages, stringResource(R.string.performance_unavailable))
        return
    }
    MetricBlock(R.string.performance_lifecycle_stages) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            stages.sortedBy { it.startedBootNs }.forEach { stage ->
                val phase = when {
                    stage.stage.startsWith("cold.") -> R.string.performance_stage_cold
                    stage.stage.startsWith("reload.old.") -> R.string.performance_stage_reload_old
                    else -> R.string.performance_stage_reload_new
                }
                val name = stageLabels[stage.stage.substringAfterLast('.')]?.let { stringResource(it) } ?: stage.stage
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    EvidenceTitle(stringResource(R.string.performance_stage_details, stringResource(phase), name))
                    Text(timingMilliseconds(stage.durationNs.toDouble()), style = MiuixTheme.textStyles.body1)
                    MetricCaption(stringResource(R.string.performance_linux_tid, stage.linuxTid))
                }
            }
            MetricNote(R.string.performance_lifecycle_stage_note)
        }
    }
}

private val listenerRows = listOf(
    R.string.performance_listener_diagnostics to OwnedActivityEvent.DIAG_LISTENER_REGISTERED,
    R.string.performance_listener_feature to OwnedActivityEvent.FEATURE_LISTENER_REGISTERED,
    R.string.performance_listener_visual to OwnedActivityEvent.VISUAL_LISTENER_REGISTERED,
    R.string.performance_listener_sandbox to OwnedActivityEvent.SANDBOX_LISTENER_REGISTERED,
)

@Composable
private fun ListenerRows(summary: ActivitySummary) {
    val counts = summary.ownedActivity?.takeIf { it.valid() }?.counts
    if (counts == null) {
        DetailSummaryRow(R.string.performance_listeners, stringResource(R.string.performance_unavailable))
        return
    }
    MetricBlock(R.string.performance_listeners) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTable(listOf(R.string.performance_listeners, R.string.performance_listener_registered,
                R.string.performance_listener_removed, R.string.performance_listener_failed),
                listenerRows.map { (label, event) ->
                    listOf(stringResource(label)) + counts.subList(event.ordinal, event.ordinal + 3).map { it.toString() }
                })
            MetricNote(R.string.performance_listener_note)
        }
    }
}
