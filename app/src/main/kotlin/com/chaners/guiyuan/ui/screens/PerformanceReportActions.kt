package com.chaners.guiyuan.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerformanceReport
import com.chaners.guiyuan.system.PerformanceReportContext
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.system.ReportFiles
import com.chaners.guiyuan.system.ReportKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.SnackbarHostState

internal data class PerformanceReportActions(
    val enabled: Boolean,
    val onExport: () -> Unit,
    val onShare: () -> Unit,
)

internal data class PerformanceReportDispatcher(
    val enabled: Boolean,
    val export: (PerformanceState, PerformanceReportContext?) -> Unit,
    val share: (PerformanceState, PerformanceReportContext?) -> Unit,
) {
    fun actions(state: PerformanceState?, context: PerformanceReportContext?): PerformanceReportActions =
        PerformanceReportActions(
            enabled = enabled && state != null && PerformanceReport.canExport(state),
            onExport = { if (state != null) export(state, context) },
            onShare = { if (state != null) share(state, context) },
        )
}

@Composable
internal fun rememberPerformanceReportActions(
    state: PerformanceState?,
    reportContext: PerformanceReportContext?,
    snackbar: SnackbarHostState,
): PerformanceReportActions = rememberPerformanceReportDispatcher(snackbar).actions(state, reportContext)

@Composable
internal fun rememberPerformanceReportDispatcher(snackbar: SnackbarHostState): PerformanceReportDispatcher {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val success = stringResource(R.string.performance_exported)
    val failure = stringResource(R.string.performance_export_failed)
    val shareFailure = stringResource(R.string.diagnostic_report_share_failed)
    val shareTitle = stringResource(R.string.performance_share)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ReportFiles.MIME_TYPE)) { uri ->
        val content = pending
        pending = null
        if (uri != null && content != null) {
            busy = true
            scope.launch {
                val message = try {
                    if (ReportFiles.write(context, uri, content)) success else failure
                } finally {
                    busy = false
                }
                snackbar.showSnackbar(message)
            }
        }
    }
    fun admit(state: PerformanceState): PerformanceState? =
        state.takeIf { !busy && pending == null && PerformanceReport.canExport(it) }
    return PerformanceReportDispatcher(
        enabled = !busy && pending == null,
        export = { state, reportContext ->
            val captured = admit(state)
            if (captured != null) {
                busy = true
                scope.launch {
                    val exported = try {
                        runCatchingUiOperation {
                            pending = buildPerformanceReport(captured, reportContext)
                            launcher.launch(PerformanceReport.fileName())
                        }.isSuccess
                    } finally {
                        busy = false
                    }
                    if (!exported) {
                        pending = null
                        snackbar.showSnackbar(failure)
                    }
                }
            }
        },
        share = { state, reportContext ->
            val captured = admit(state)
            if (captured != null) {
                busy = true
                scope.launch {
                    val shared = try {
                        runCatchingUiOperation {
                            shareReport(
                                context, buildPerformanceReport(captured, reportContext),
                                shareTitle, ReportKind.PERFORMANCE,
                            )
                        }.getOrDefault(false)
                    } finally {
                        busy = false
                    }
                    if (!shared) snackbar.showSnackbar(shareFailure)
                }
            }
        },
    )
}

private suspend fun buildPerformanceReport(state: PerformanceState, context: PerformanceReportContext?): String =
    withContext(Dispatchers.Default) { PerformanceReport.build(state, reportContext = context) }
