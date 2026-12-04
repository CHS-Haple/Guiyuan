package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.SystemUiCpuSampler
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton

private sealed interface CpuScreenState {
    data object Idle : CpuScreenState
    data object Sampling : CpuScreenState
    data class Finished(val outcome: SystemUiCpuSampler.Outcome) : CpuScreenState
}

@Composable
internal fun PerformanceTestScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<CpuScreenState>(CpuScreenState.Idle) }

    SettingsPage(
        title = stringResource(R.string.performance_test_title),
        onBack = onBack,
    ) {
        Section(titleRes = R.string.performance_cpu_section, key = "performance-cpu") {
            BasicComponent(
                title = stringResource(R.string.performance_cpu_title),
                summary = stringResource(R.string.performance_cpu_description),
                startAction = {
                    SemanticLeadingIcon(iconRes = R.drawable.ic_material_symbol_speed)
                },
            )
            TextButton(
                text = stringResource(
                    if (state is CpuScreenState.Sampling) {
                        R.string.performance_cpu_sampling
                    } else {
                        R.string.performance_cpu_start
                    },
                ),
                enabled = state !is CpuScreenState.Sampling,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    if (state !is CpuScreenState.Sampling) {
                        state = CpuScreenState.Sampling
                        scope.launch {
                            try {
                                state = CpuScreenState.Finished(SystemUiCpuSampler.measure(context))
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                state = CpuScreenState.Finished(
                                    SystemUiCpuSampler.Outcome.Unavailable(
                                        SystemUiCpuSampler.Failure.READ_UNAVAILABLE,
                                    ),
                                )
                            }
                        }
                    }
                },
            )
            when (val current = state) {
                CpuScreenState.Idle -> Unit
                CpuScreenState.Sampling -> BasicComponent(
                    title = stringResource(R.string.performance_cpu_sampling),
                    summary = stringResource(R.string.performance_cpu_sampling_info),
                )
                is CpuScreenState.Finished -> {
                    when (val outcome = current.outcome) {
                        is SystemUiCpuSampler.Outcome.Measured -> {
                            val value = outcome.value
                            val percent = String.format(Locale.getDefault(), "%.2f%%", value.cpuSharePercent)
                            val cpuTime = value.processCpuMs?.let {
                                stringResource(R.string.performance_cpu_time_ms, it)
                            } ?: stringResource(R.string.performance_cpu_time_unavailable)
                            BasicComponent(
                                title = stringResource(R.string.performance_cpu_result),
                                summary = stringResource(
                                    R.string.performance_cpu_result_summary,
                                    percent,
                                    cpuTime,
                                    value.elapsedMs,
                                    value.pid,
                                ),
                            )
                        }
                        is SystemUiCpuSampler.Outcome.Unavailable -> {
                            val reasonRes = when (outcome.reason) {
                                SystemUiCpuSampler.Failure.READ_UNAVAILABLE -> R.string.performance_cpu_read_failed
                                SystemUiCpuSampler.Failure.PROCESS_RESTARTED -> R.string.performance_cpu_restarted
                                SystemUiCpuSampler.Failure.INVALID_COUNTERS -> R.string.performance_cpu_invalid
                            }
                            BasicComponent(
                                title = stringResource(R.string.performance_cpu_failed),
                                summary = stringResource(reasonRes),
                            )
                        }
                    }
                }
            }
        }
        Section(titleRes = R.string.performance_cpu_scope_section, key = "performance-scope") {
            BasicComponent(
                title = stringResource(R.string.performance_cpu_scope_title),
                summary = stringResource(R.string.performance_cpu_scope_summary),
                startAction = {
                    SemanticLeadingIcon(iconRes = R.drawable.ic_material_symbol_info)
                },
            )
        }
    }
}
