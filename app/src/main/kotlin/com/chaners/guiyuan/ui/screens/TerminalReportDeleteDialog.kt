package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerformanceHistoryAccess
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.transition.NavRole

/** The terminal route leaves only after the shared destructive dialog finishes closing. */
@Composable
internal fun TerminalReportDeleteDialog(
    historyAccess: PerformanceHistoryAccess,
    deletion: HistoryOverlay<HistoryDeletion>,
    deletableResultId: String?,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
) {
    val historyBusy by historyAccess.historyBusy.collectAsState()
    var deleted by remember { mutableStateOf(false) }
    var leaveAfterDismiss by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val deleteFailed = stringResource(R.string.performance_history_delete_failed)
    val nav = LocalNavTransitionScope.current
    LaunchedEffect(leaveAfterDismiss) {
        if (leaveAfterDismiss) {
            snapshotFlow { nav.role == NavRole.Top && !nav.isRunning }.first { it }
            leaveAfterDismiss = false
            onBack()
        }
    }
    HistoryDeleteDialog(
        deletion,
        historyBusy,
        onConfirm = {
            val request = deletion.value
            if (deletion.visible && !historyAccess.historyBusy.value &&
                deletableResultId != null && request != null && request.ids == setOf(deletableResultId)
            ) {
                scope.launch {
                    deleted = historyAccess.deleteHistory(request.ids)
                    deletion.dismiss()
                    if (!deleted) snackbar.showSnackbar(deleteFailed)
                }
            }
        },
        onDismissFinished = {
            if (deleted) {
                deleted = false
                leaveAfterDismiss = true
            }
        },
    )
}
