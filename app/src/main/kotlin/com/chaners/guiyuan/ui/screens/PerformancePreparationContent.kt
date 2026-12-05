package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerformanceInterruption
import com.chaners.guiyuan.system.PerformancePlan
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.system.PerformanceSession
import com.chaners.guiyuan.system.SystemUiCpuSampler
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import androidx.compose.foundation.layout.PaddingValues
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class PreparationCheck(
    val access: Boolean? = null,
    val issue: PerformanceInterruption? = null,
    val checking: Boolean = true,
)

@Composable
internal fun rememberPerformancePreparationCheck(
    plan: PerformancePlan,
    attempt: Int,
    session: PerformanceSession,
    awaitReady: suspend () -> Unit,
): PreparationCheck {
    val context = LocalContext.current.applicationContext
    var check by remember(plan, attempt) { mutableStateOf(PreparationCheck()) }
    LaunchedEffect(plan, attempt) {
        awaitReady()
        val issue = session.preflightIssue(plan)
        check = if (issue != null) PreparationCheck(issue = issue, checking = false)
        else {
            val access = SystemUiCpuSampler.canRead(context)
            PreparationCheck(access, session.preflightIssue(plan), checking = false)
        }
    }
    return check
}

@Composable
internal fun PerformancePreparationContent(
    plan: PerformancePlan,
    check: PreparationCheck,
    help: GuidePermissionHelp,
) {
    TaskStageHeading(stringResource(R.string.performance_prepare_title), R.drawable.ic_material_symbol_fact_check, plan.taskSummary())
    PreparationChecks(check, help)
    PreparationInstructions(plan)
}

@Composable
internal fun PerformancePreparationFooter(check: PreparationCheck, onRefresh: () -> Unit, onStart: () -> Unit) {
    val ready = !check.checking && check.access == true && check.issue == null
    TaskStageButton(
        text = stringResource(
            if (check.checking) R.string.performance_preflight_checking
            else if (ready) R.string.performance_start else R.string.guide_refresh_status,
        ),
        enabled = !check.checking,
        onClick = if (ready) onStart else onRefresh,
    )
}

@Composable
private fun PreparationChecks(check: PreparationCheck, help: GuidePermissionHelp) {
    val accessStatus = when {
        check.access == true -> R.string.performance_preflight_ready
        check.checking -> R.string.performance_preflight_checking
        check.access == false -> R.string.performance_access_failed_short
        else -> R.string.performance_preflight_not_checked
    }
    val conditionStatus = when {
        check.issue != null -> R.string.performance_conditions_failed_short
        check.checking -> R.string.performance_preflight_checking
        else -> R.string.performance_preflight_conditions_ready
    }
    SmallTitle(stringResource(R.string.performance_environment_check), modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp, 8.dp))
    Card(modifier = Modifier.fillMaxWidth()) {
        GuidePermissionItem(
            display = GuidePermissionDisplay(
                iconRes = R.drawable.ic_material_symbol_admin_panel_settings,
                title = stringResource(R.string.performance_preflight_access),
                status = stringResource(accessStatus),
                purpose = stringResource(R.string.performance_access_purpose),
                checked = check.access == true,
                guidance = if (check.access == false) stringResource(R.string.performance_preflight_failed) else null,
            ),
            help = help,
        )
        if (check.access == false) CheckNote(stringResource(R.string.performance_preflight_failed))
    }
    Spacer(Modifier.height(12.dp))
    Card(modifier = Modifier.fillMaxWidth()) {
        GuidePermissionItem(
            display = GuidePermissionDisplay(
                iconRes = R.drawable.ic_material_symbol_fact_check,
                title = stringResource(R.string.performance_preflight_conditions),
                status = stringResource(conditionStatus),
                purpose = stringResource(R.string.performance_conditions_purpose),
                checked = !check.checking && check.issue == null,
                guidance = check.issue?.let { stringResource(it.summaryRes()) },
            ),
            help = help,
        )
        check.issue?.let { CheckNote(stringResource(it.summaryRes())) }
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun PreparationInstructions(plan: PerformancePlan) {
    SmallTitle(stringResource(R.string.performance_guide), modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp, 8.dp))
    Card(modifier = Modifier.fillMaxWidth()) {
        val protocol = plan.protocol
        when (plan.scenario) {
            PerformanceScenario.IDLE_APP -> {
                BasicComponent(
                    title = stringResource(R.string.performance_instruction_idle),
                    summary = stringResource(R.string.performance_app_idle_active),
                    startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_bedtime) },
                )
                BasicComponent(
                    title = stringResource(R.string.performance_instruction_bright),
                    summary = stringResource(R.string.performance_screen_auto),
                    startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_light_mode) },
                )
            }
            else -> if (protocol != null) {
                InstructionStep(1, stringResource(R.string.performance_instruction_home), stringResource(R.string.performance_instruction_home_summary, protocol.preparationSeconds))
                if (plan.scenario == PerformanceScenario.IDLE_HOME) {
                    InstructionStep(2, stringResource(R.string.performance_instruction_idle), stringResource(R.string.performance_instruction_external_idle))
                    InstructionStep(3, stringResource(R.string.performance_return_title), stringResource(R.string.performance_return_summary, protocol.preparationSeconds + protocol.duration.seconds + 7))
                } else {
                    InstructionStep(2, stringResource(R.string.performance_instruction_cycle), stringResource(R.string.performance_instruction_cycle_summary))
                    InstructionStep(3, stringResource(R.string.performance_instruction_repeat), stringResource(R.string.performance_instruction_repeat_summary, requireNotNull(protocol.guidedCycleSeconds), protocol.guidedCycles))
                    InstructionStep(4, stringResource(R.string.performance_return_title), stringResource(R.string.performance_return_summary, protocol.preparationSeconds + protocol.duration.seconds + 7))
                }
            } else BasicComponent(title = stringResource(R.string.performance_protocol_unavailable))
        }
    }
    CheckNote(stringResource(R.string.performance_guide_common_summary))
}

@Composable
private fun InstructionStep(number: Int, title: String, summary: String) {
    BasicComponent(
        title = title,
        summary = summary,
        startAction = {
            Text(
                text = "$number.",
                style = MiuixTheme.textStyles.headline1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        },
    )
}

@Composable
internal fun CheckNote(text: String) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}
