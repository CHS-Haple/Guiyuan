package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.update.ReleaseUpdateState
import com.chaners.guiyuan.update.ReleaseCheck

/** Hosted in MainHub's existing Scaffold/backdrop, not a separate dialog implementation. */
@Composable
internal fun ReleaseUpdateNotice(
    updates: ReleaseUpdateState,
    foreground: Boolean,
    canPresent: Boolean,
) {
    val app = LocalContext.current.applicationContext as GyApplication
    val performanceBusy = if (updates.automatic) app.performanceSession.busy.collectAsState().value else false
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    LaunchedEffect(updates.automatic, foreground, performanceBusy, lifecycle) {
        if (updates.automatic && foreground && !performanceBusy) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { updates.check(manual = false) }
        }
    }
    val release = updates.autoNotice
    val show = foreground && canPresent && !performanceBusy &&
        lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && updates.noticeVisible && release != null
    LaunchedEffect(show, release) {
        if (show && release != null && updates.markNoticeShown(release)) {
            showReleaseCheckToast(app, ReleaseCheck.Success(release))
        }
    }
    ReleaseUpdateSheet(release?.let { ReleaseCheck.Success(it) }, show, updates::dismissNotice)
}
