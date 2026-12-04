package com.chaners.guiyuan.ui.screens

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.chaners.guiyuan.GyApplication
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import com.chaners.guiyuan.system.RootShell
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver

/** One temporary Root-check state for the guide; navigation still owns the active step. */
internal class GuideRootCheck {
    var revision by mutableIntStateOf(0)
        private set
    private var checking by mutableStateOf(false)
    private var access by mutableStateOf<Boolean?>(null)

    fun refresh() {
        revision++
    }

    fun snapshot(): GuideRootSnapshot = GuideRootSnapshot(checking, access)

    suspend fun read(context: Context) {
        checking = true
        try {
            val result = RootShell.execute(context, "id -u", 15L)
            access = result.isSuccess && result.output.trim() == "0"
        } finally {
            checking = false
        }
    }
}

@Composable
internal fun GuideRootCheckEffects(step: Int, app: GyApplication, check: GuideRootCheck) {
    val activityLifecycle = LocalLifecycleOwner.current.lifecycle
    // MainActivity refreshes framework status on resume. Returning from an
    // external manager also retries Root without adding a polling loop.
    DisposableEffect(activityLifecycle, step) {
        if (step == 1) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) check.refresh()
            }
            activityLifecycle.addObserver(observer)
            onDispose { activityLifecycle.removeObserver(observer) }
        } else {
            onDispose {}
        }
    }
    LaunchedEffect(step) {
        if (step == 1) app.refreshXposedStatus()
    }
    // Leaving the step cancels RootShell.execute and its temporary su process.
    LaunchedEffect(step, check.revision) {
        if (step == 1) {
            check.read(app.applicationContext)
        }
    }
}
