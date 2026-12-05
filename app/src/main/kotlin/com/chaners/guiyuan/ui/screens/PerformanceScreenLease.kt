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

/** View-owned native keep-screen-on; leaving this scene invalidates the app-idle sample. */
@Composable
internal fun AppIdleScreenLease(session: PerformanceSession, sampling: Boolean) {
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(view, sampling) {
        if (sampling && !view.hasWindowFocus()) session.interrupt(PerformanceInterruption.WINDOW_FOCUS_LOST)
    }
    DisposableEffect(view, lifecycle, session) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) session.interrupt(PerformanceInterruption.SCENE_LEFT)
        }
        val treeObserver = view.viewTreeObserver
        val focusObserver = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (!focused) session.interrupt(PerformanceInterruption.WINDOW_FOCUS_LOST)
        }
        treeObserver.addOnWindowFocusChangeListener(focusObserver)
        lifecycle.addObserver(observer)
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            session.interrupt(PerformanceInterruption.SCENE_LEFT)
        }
        onDispose {
            lifecycle.removeObserver(observer)
            if (treeObserver.isAlive) treeObserver.removeOnWindowFocusChangeListener(focusObserver)
            else view.viewTreeObserver.removeOnWindowFocusChangeListener(focusObserver)
            view.keepScreenOn = previous
            session.interrupt(PerformanceInterruption.SCENE_LEFT)
        }
    }
}
