package com.chaners.guiyuan.ui.screens

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.DiagSettings
import com.chaners.guiyuan.settings.DiagRepo
import com.chaners.guiyuan.system.DiagLogReader
import com.chaners.guiyuan.system.DiagSnapshot
import com.chaners.guiyuan.system.DiagReport
import com.chaners.guiyuan.system.DiagFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.transition.NavRole

@Composable
internal fun DiagnosticsScreen(
    onBack: () -> Unit,
    cachedSnapshot: DiagSnapshot?,
    onSnapshot: (DiagSnapshot) -> Unit,
) {
    val context = LocalContext.current
    val navScope = LocalNavTransitionScope.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val placementSpec = remember { folmeSpring<IntOffset>(damping = 1f, response = 0.3f) }
    val diagRepo =
        remember(context.applicationContext) {
            DiagRepo(context.applicationContext)
        }
    val diagSettings by
        diagRepo.settings.collectAsState(
            initial = DiagSettings(level = diagRepo.current()),
        )

    var snapshot by remember { mutableStateOf(cachedSnapshot) }
    val initialSnapshot = remember { cachedSnapshot }
    val rise = remember(snapshot) {
        Animatable(if (snapshot == null || snapshot === initialSnapshot) 1f else 0f)
    }
    LaunchedEffect(rise) {
        if (rise.value == 0f) {
            withFrameNanos { } // Paint the initial position before the spring starts.
            rise.animateTo(1f, folmeSpring(damping = 1f, response = 0.55f))
        }
    }
    val risePx = with(LocalDensity.current) { 28.dp.toPx() }
    var loading by remember { mutableStateOf(true) }
    var clearConfirmOpen by rememberSaveable { mutableStateOf(false) }
    var clearingHistory by remember { mutableStateOf(false) }
    var expandedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var reportBusy by remember { mutableStateOf(false) }
    var exportOpen by rememberSaveable { mutableStateOf(false) }
    var levelFilter by rememberSaveable {
        mutableIntStateOf(LEVEL_ALL)
    }
    var categoryFilter by rememberSaveable {
        mutableIntStateOf(CAT_ALL)
    }

    // Re-read the live Compose state at every admission point, including retained menu callbacks.
    fun canStartOperation(): Boolean = !loading && !clearingHistory && !reportBusy && !exportOpen

    val exportOkMsg = stringResource(R.string.diagnostic_report_exported)
    val exportFailMsg = stringResource(R.string.diagnostic_report_export_failed)
    val shareFailMsg = stringResource(R.string.diagnostic_report_share_failed)
    val shareTitle = stringResource(R.string.share_diagnostic_report)
    val clearedMsg = stringResource(R.string.diagnostics_history_cleared)
    val clearFailedMsg = stringResource(R.string.diagnostics_history_clear_failed)
    val refreshFailedMsg = stringResource(R.string.diagnostics_history_refresh_failed)
    val menuTitle = stringResource(R.string.diagnostics_more_actions)
    val filterTitle = stringResource(R.string.diagnostics_filter)
    val refreshTexts =
        listOf(
            stringResource(R.string.diagnostics_pull_to_refresh),
            stringResource(R.string.diagnostics_release_to_refresh),
            stringResource(R.string.diagnostics_refreshing),
            stringResource(R.string.diagnostics_refresh_complete),
        )

    suspend fun awaitNavIdle() {
        snapshotFlow { navScope.role == NavRole.Top && !navScope.isRunning }.first { it }
    }

    // One publication path for both screen refresh and an explicit fresh report.
    fun publishSnapshot(captured: DiagSnapshot) {
        snapshot = captured
        onSnapshot(captured)
        expandedKey = null
    }

    suspend fun captureSnapshot() {
        try {
            val captured = DiagSnapshot.capture(context.applicationContext)
            awaitNavIdle()
            publishSnapshot(captured)
        } finally {
            loading = false
        }
    }

    suspend fun refreshSnapshot() {
        if (runCatchingUiOperation { captureSnapshot() }.isFailure) {
            snackbarHostState.showSnackbar(refreshFailedMsg)
        }
    }

    fun reloadSnapshot() {
        if (!canStartOperation()) return
        loading = true
        scope.launch { refreshSnapshot() }
    }

    fun withReport(onReady: suspend (String) -> String?) {
        if (snapshot == null || !canStartOperation()) return
        reportBusy = true
        scope.launch {
            val feedback = try {
                runCatchingUiOperation {
                    // Share/export must capture the current SystemUI session, not the
                    // screen snapshot taken when Diagnostics was opened.
                    val captured = DiagSnapshot.capture(context.applicationContext)
                    publishSnapshot(captured)
                    val report = withContext(Dispatchers.Default) {
                        DiagReport.build(captured)
                    }
                    onReady(report)
                }.getOrElse { error ->
                    if (error !is Exception) throw error
                    refreshFailedMsg
                }
            } finally {
                reportBusy = false
            }
            // Snackbar lifetime must not hold the capture/export admission gate.
            feedback?.let { snackbarHostState.showSnackbar(it) }
        }
    }

    fun clearHistory() {
        if (!canStartOperation()) return
        clearingHistory = true
        scope.launch {
            val feedback = try {
                val cleared = runCatchingUiOperation {
                    DiagLogReader.clearHistory(context.applicationContext)
                }.getOrDefault(false)
                clearConfirmOpen = false
                if (cleared) {
                    loading = true
                    val refreshed = runCatchingUiOperation { captureSnapshot() }.isSuccess
                    listState.scrollToItem(0)
                    if (refreshed) clearedMsg else refreshFailedMsg
                } else {
                    clearFailedMsg
                }
            } finally {
                // Always release the local operation owner, including on cancellation.
                clearingHistory = false
            }
            // Preserve the original order: dismiss the busy state before Snackbar suspends.
            snackbarHostState.showSnackbar(feedback)
        }
    }

    val exportLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("text/plain"),
        ) { uri ->
            exportOpen = false
            if (uri != null) {
                withReport { report ->
                    val success =
                        DiagFiles.write(
                            context = context,
                            uri = uri,
                            report = report,
                        )
                    if (success) exportOkMsg else exportFailMsg
                }
            }
        }

    LaunchedEffect(Unit) {
        // Wait for the native page transition before starting root log capture.
        awaitNavIdle()
        refreshSnapshot()
    }

    val operationsAvailable = canStartOperation()
    val reportEnabled = snapshot != null && operationsAvailable
    // The preference write is synchronous; do not wait for the observer flow while switching.
    val selectedLevel = if (loading) diagRepo.current() else diagSettings.level
    val filteredLog = diagnosticsFilteredLog(
        snapshot = snapshot,
        levelFilter = levelFilter,
        categoryFilter = categoryFilter,
    )
    val captureStatus = diagnosticsCaptureStatus(
        snapshot = snapshot,
        selectedLevel = selectedLevel,
        loading = loading,
    )
    SettingsPage(
        title = stringResource(R.string.diagnostics_title),
        onBack = onBack,
        keepCompactTitle = captureStatus.showRootGuide,
        snackbarHost = { SnackbarHost(state = snackbarHostState) },
        navigationActions = {
            LogFilterMenu(
                title = filterTitle,
                state = LogFilterState(levelFilter, categoryFilter),
                actions = LogFilterActions(
                    onLevelMaskChange = {
                        levelFilter = it
                        expandedKey = null
                    },
                    onCategoryMaskChange = {
                        categoryFilter = it
                        expandedKey = null
                    },
                    onReset = {
                        levelFilter = LEVEL_ALL
                        categoryFilter = CAT_ALL
                        expandedKey = null
                    },
                ),
            )
        },
        actions = {
            DiagnosticsReportAction(
                onExport = {
                    if (snapshot != null && canStartOperation()) {
                        exportOpen = true
                        var launched = false
                        try {
                            exportLauncher.launch(DiagFiles.fileName())
                            launched = true
                        } catch (_: ActivityNotFoundException) {
                            scope.launch { snackbarHostState.showSnackbar(exportFailMsg) }
                        } finally {
                            if (!launched) exportOpen = false
                        }
                    }
                },
                onShare = {
                    withReport { report ->
                        if (shareDiagnosticReport(context, report, shareTitle)) null else shareFailMsg
                    }
                },
                shareTitle = shareTitle,
                enabled = reportEnabled,
            )
            DiagMenu(
                title = menuTitle,
                status = DiagMenuStatus(
                    diagnosticsLevel = selectedLevel,
                    canChangeLevel = operationsAvailable,
                    canScrollTop = !loading && listState.canScrollBackward,
                    canScrollBottom = !loading && listState.canScrollForward,
                    canClear = operationsAvailable && snapshot?.log?.sessionLines?.isNotEmpty() == true,
                ),
                actions = DiagMenuActions(
                    onDiagLevelChange = { level ->
                        if (canStartOperation() && level != diagRepo.current()) {
                            diagRepo.setLevel(level)
                            reloadSnapshot()
                        }
                    },
                    onScrollTop = {
                        scope.launch { listState.animateScrollToItem(0) }
                    },
                    onScrollBottom = {
                        scope.launch {
                            val lastIndex = listState.layoutInfo.totalItemsCount - 1
                            if (lastIndex >= 0) listState.animateScrollToItem(lastIndex)
                        }
                    },
                    onClear = { if (canStartOperation()) clearConfirmOpen = true },
                ),
            )
        },
        listState = listState,
        // Use MIUIX's auto-fading scrollbar for the potentially long diagnostic log.
        // Keep the Root failure guide non-scrollable and free of decorative controls.
        userScrollEnabled = !captureStatus.showRootGuide,
        // Keep one native refresh host mounted even when capture changes the guide or list.
        // One native MIUIX refresh indicator for initial capture and all refresh entry points.
        pullToRefresh = SettingsPullToRefresh(
            refreshing = loading,
            onRefresh = ::reloadSnapshot,
            texts = refreshTexts,
        ),
        overlay = {
            DiagnosticsClearHistoryDialog(
                show = clearConfirmOpen,
                busy = clearingHistory,
                onDismiss = { clearConfirmOpen = false },
                onClear = ::clearHistory,
            )
        },
    ) {
        diagnosticsLogItems(
            view = DiagnosticsLogPresentation(
                snapshot = snapshot,
                filteredLog = filteredLog,
                captureStatus = captureStatus,
                loading = loading,
                expandedKey = expandedKey,
                motion = DiagnosticsLogMotion(
                    rise = rise,
                    risePx = risePx,
                    placementSpec = placementSpec,
                ),
            ),
            context = context,
            onToggle = { rowKey -> expandedKey = if (expandedKey == rowKey) null else rowKey },
            onRetry = ::reloadSnapshot,
        )
    }

}
