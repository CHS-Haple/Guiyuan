package com.chaners.guiyuan.ui.screens

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.ModuleActivityOutcome
import com.chaners.guiyuan.system.PerformanceReportContext
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.PerformanceState
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun DetailOverview(
    state: PerformanceState,
    reportContext: PerformanceReportContext?,
    sharedModuleBuild: String?,
    onOpen: (RoundCategory) -> Unit,
) {
    OverviewStatus(state, reportContext)
    val single = state.recordedRounds().singleOrNull()
    OverviewModuleActivity(state, single, onOpen)
    DetailGroup(stringResource(R.string.performance_cpu_title)) {
        PerformanceResourceSummary(state)
        OverviewResourceRows(state)
        if (single != null) CategoryEntry(RoundCategory.RESOURCES, onOpen)
    }
    if (state.plan.requestsTrace) DetailGroup(stringResource(R.string.performance_system_trace)) { PerformanceTraceSummary(state) }
    OverviewTestInformation(state, reportContext, single)
    if (single != null) DetailGroup {
        CategoryEntry(RoundCategory.ENVIRONMENT, onOpen)
    }
    if (state.recordedRounds().any { it.hasEnvironmentVariation }) {
        CheckNote(stringResource(R.string.performance_environment_recorded_note))
    }
    DetailGroup(stringResource(R.string.section_device_system)) {
        DetailIdentityRows(reportContext, sharedModuleBuild)
    }
    Text(
        text = stringResource(R.string.performance_details_scope_note),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

@Composable
private fun OverviewStatus(state: PerformanceState, reportContext: PerformanceReportContext?) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        BasicComponent(
            title = state.plan.taskSummary(),
            startAction = { SemanticLeadingIcon(performanceTerminalIcon(state)) },
            summary = when (state) {
                is PerformanceState.Interrupted -> stringResource(state.reason.summaryRes())
                is PerformanceState.Cancelled -> stringResource(R.string.performance_cancelled)
                is PerformanceState.Finished -> stringResource(R.string.performance_finished)
                else -> null
            },
            endActions = {
                reportContext?.elapsedMs?.let {
                    Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                        Text(stringResource(R.string.performance_details_elapsed), style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        Text(stringResource(R.string.performance_metric_elapsed_seconds, it / 1000.0),
                            style = MiuixTheme.textStyles.title4)
                    }
                }
            },
        )
    }
}

@Composable
private fun OverviewModuleActivity(
    state: PerformanceState,
    single: PerformanceRound?,
    onOpen: (RoundCategory) -> Unit,
) {
    val summary = (single?.activity as? ModuleActivityOutcome.Measured)?.value?.summary
    DetailGroup(stringResource(R.string.performance_activity_title)) {
        if (summary != null) {
            OverviewActivityRows(summary)
            CategoryEntry(RoundCategory.TIMING, onOpen)
            val slow = summary.slowPaths?.takeIf {
                it.valid(summary.observedUntilElapsedMs - summary.observedFromElapsedMs)
            }
            CategoryEntry(RoundCategory.SLOW, onOpen, slow?.let {
                stringResource(R.string.performance_findings_count, it.eligibleCount)
            } ?: stringResource(R.string.performance_unavailable))
        } else {
            PerformanceModuleSummary(state)
        }
    }
}

@Composable
private fun OverviewTestInformation(
    state: PerformanceState,
    reportContext: PerformanceReportContext?,
    single: PerformanceRound?,
) {
    DetailGroup(stringResource(R.string.performance_details_information)) {
        DetailSummaryRow(
            titleRes = R.string.performance_details_started,
            summary = performanceTimestamp(reportContext?.startedAt),
        )
        DetailSummaryRow(
            titleRes = R.string.performance_details_ended,
            summary = performanceTimestamp(reportContext?.endedAt),
        )
        (single?.outcome as? com.chaners.guiyuan.system.CpuOutcome.Measured)?.value?.let { value ->
            DetailValueRow(R.string.performance_actual_window, stringResource(R.string.performance_milliseconds, value.elapsedMs))
        }
        state.plan.protocol?.let { protocol ->
            if (protocol.manual) {
                DetailSummaryRow(R.string.performance_completion_mode, stringResource(R.string.performance_manual_end))
            } else {
                DetailSummaryRow(
                    titleRes = R.string.performance_sampling_plan,
                    summary = stringResource(R.string.performance_round_duration, protocol.preparationSeconds, requireNotNull(protocol.duration).seconds, state.plan.mode.rounds),
                )
            }
        }
    }
}

@Composable
private fun DetailIdentityRows(context: PerformanceReportContext?, sharedModuleBuild: String?) {
    val unavailable = stringResource(R.string.performance_unavailable)
    val identity = context?.appIdentity
    DetailSummaryRow(
        titleRes = R.string.performance_details_app_build,
        summary = identity?.let { fullAppVersion(it.version, it.build) } ?: unavailable,
    )
    if (sharedModuleBuild != null && sharedModuleBuild != identity?.build) {
        DetailSummaryRow(
            titleRes = R.string.performance_activity_runtime,
            summary = sharedModuleBuild,
        )
    }
    val env = context?.device
    if (env == null) {
        BasicComponent(
            summary = stringResource(R.string.performance_details_device_unavailable),
            startAction = { SemanticLeadingIcon(performanceDetailIcon(R.string.device_name_label)) },
        )
    } else {
        DetailSummaryRow(
            titleRes = R.string.device_name_label,
            summary = deviceIdentityLabel(env, unavailable),
        )
        DetailSummaryRow(
            titleRes = R.string.android_version_label,
            summary = androidIdentityLabel(env, unavailable),
        )
        DetailSummaryRow(
            titleRes = R.string.os_version_label,
            summary = env.osVersion.ifBlank { unavailable },
        )
        DetailSummaryRow(
            titleRes = R.string.performance_details_systemui_version,
            summary = env.sysUiVersion.ifBlank { unavailable },
        )
    }
}

@Composable
internal fun performanceTimestamp(raw: String?): String {
    val context = LocalContext.current
    val locale = Locale.getDefault()
    val skeleton = if (DateFormat.is24HourFormat(context)) "yMdHms" else "yMdhms"
    val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
    return raw?.let {
        runCatching { OffsetDateTime.parse(it).format(DateTimeFormatter.ofPattern(pattern, locale)) }.getOrNull()
    } ?: stringResource(R.string.performance_unavailable)
}
