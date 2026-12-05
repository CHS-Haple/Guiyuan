package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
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
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.transition.NavRole

/** The terminal route leaves only after the shared destructive dialog finishes closing. */
@Composable
internal fun TerminalReportDeleteDialog(
    historyAccess: PerformanceHistoryAccess,
    deletion: HistoryOverlay<HistoryDeletion>,
    resultId: String?,
    reportEnabled: Boolean,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
) {
    val historyBusy by historyAccess.historyBusy.collectAsState()
    var deleted by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val deleteFailed = stringResource(R.string.performance_history_delete_failed)
    val nav = LocalNavTransitionScope.current
    HistoryDeleteDialog(
        deletion,
        historyBusy,
        onConfirm = {
            val request = deletion.value
            if (deletion.visible && !historyAccess.historyBusy.value && reportEnabled &&
                resultId != null && request != null && request.ids == setOf(resultId)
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
                if (nav.role == NavRole.Top && !nav.isRunning) onBack()
            }
        },
    )
}
