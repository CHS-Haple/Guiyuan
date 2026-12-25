package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chaners.guiyuan.system.PerformancePhaseTiming
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.system.performanceMonotonicMs
import com.chaners.guiyuan.system.timedProgressWindow
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator

/** Only the indicator reads frame-updated state; countdown and instructions remain second-based. */
@Composable
internal fun PerformanceProgressIndicator(
    state: PerformanceState,
    timing: PerformancePhaseTiming?,
    fraction: Float,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val window = remember(state, timing) { timedProgressWindow(state, timing) }
    val displayed = remember { mutableFloatStateOf(fraction) }
    LaunchedEffect(window, lifecycle) {
        if (window != null) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    val now = performanceMonotonicMs()
                    displayed.floatValue = maxOf(displayed.floatValue, window.fractionAt(now))
                    if (now >= window.deadlineMs) break
                    withFrameNanos { }
                }
            }
        }
    }
    LinearProgressIndicator(
        progress = { maxOf(fraction, displayed.floatValue) },
        modifier = Modifier.fillMaxWidth(),
    )
}
