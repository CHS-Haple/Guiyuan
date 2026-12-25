package com.chaners.guiyuan.ui.screens

import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.chaners.guiyuan.system.PerformanceSession
import com.chaners.guiyuan.system.PerformanceInterruption

/** View-owned screen lease. Idle requires focus; a guided shade may pause but must not stop the host. */
@Composable
internal fun PerformanceScreenLease(session: PerformanceSession, sampling: Boolean, idle: Boolean) {
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(view, sampling, idle) {
        if (idle && sampling && !view.hasWindowFocus()) session.interrupt(PerformanceInterruption.WINDOW_FOCUS_LOST)
    }
    DisposableEffect(view, lifecycle, session, idle) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP || (idle && event == Lifecycle.Event.ON_PAUSE)) {
                session.interrupt(PerformanceInterruption.SCENE_LEFT)
            }
        }
        val treeObserver = view.viewTreeObserver
        val focusObserver = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (!focused) session.interrupt(PerformanceInterruption.WINDOW_FOCUS_LOST)
        }
        if (idle) treeObserver.addOnWindowFocusChangeListener(focusObserver)
        lifecycle.addObserver(observer)
        val required = if (idle) Lifecycle.State.RESUMED else Lifecycle.State.STARTED
        if (!lifecycle.currentState.isAtLeast(required)) {
            session.interrupt(PerformanceInterruption.SCENE_LEFT)
        }
        onDispose {
            lifecycle.removeObserver(observer)
            if (idle) {
                if (treeObserver.isAlive) treeObserver.removeOnWindowFocusChangeListener(focusObserver)
                else view.viewTreeObserver.removeOnWindowFocusChangeListener(focusObserver)
            }
            view.keepScreenOn = previous
            session.interrupt(PerformanceInterruption.SCENE_LEFT)
        }
    }
}
