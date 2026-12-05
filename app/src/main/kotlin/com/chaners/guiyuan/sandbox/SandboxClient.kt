package com.chaners.guiyuan.sandbox

import com.chaners.guiyuan.ui.screens.PreviewSandboxUiState
import android.os.SystemClock
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal class SandboxClient(
    private val service: () -> XposedService?,
) {
    private sealed interface Update {
        data class Show(val id: Long, val state: PreviewSandboxUiState) : Update
        data object Clear : Update
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val updates = Channel<Update>(Channel.CONFLATED)
    private val _active = MutableStateFlow(false)
    val active = _active.asStateFlow()

    // Keep cancellation and renewal ordered; an interrupted write still expires in SystemUI.
    private var id = 0L
    private var latest: PreviewSandboxUiState? = null
    private var heartbeat: Job? = null

    // No IO dispatcher wakeup until the first sandbox session is actually requested.
    private val writer by lazy(LazyThreadSafetyMode.NONE) {
        scope.launch {
            for (update in updates) {
                val written =
                    runCatching {
                        val remote = service()?.takeIf {
                            it.apiVersion >= 102 && "com.android.systemui" in it.scope
                        }?.getRemotePreferences(SANDBOX_PREFS)
                        val editor = remote?.edit()
                        if (editor == null) {
                            false
                        } else if (update is Update.Show && synchronized(this@SandboxClient) { update.id != id }) {
                            false
                        } else {
                            when (update) {
                                is Update.Show ->
                                    editor.putString(
                                        SANDBOX_DATA_KEY,
                                        SandboxLease(
                                            id = update.id,
                                            elapsedAt = SystemClock.elapsedRealtime(),
                                            wallAt = System.currentTimeMillis(),
                                            state = update.state,
                                        ).encode(),
                                    )
                                Update.Clear -> editor.remove(SANDBOX_DATA_KEY)
                            }
                            editor.commit()
                        }
                    }.getOrElse { error ->
                        rethrowSandboxFatal(error)
                        false
                    }

                if (update is Update.Show) {
                    synchronized(this@SandboxClient) {
                        if (update.id == id) {
                            _active.value = written
                            if (!written) stop()
                        }
                    }
                }
            }
        }
    }

    @Synchronized
    fun start(state: PreviewSandboxUiState) {
        if (id != 0L) {
            update(state)
            return
        }
        // The single consumer exists before the first Show enters the conflated channel.
        writer
        val session = (SystemClock.elapsedRealtimeNanos() and Long.MAX_VALUE).coerceAtLeast(1L)
        latest = state
        id = session
        updates.trySend(Update.Show(session, state))
        heartbeat?.cancel()
        heartbeat = scope.launch {
            while (isActive) {
                delay(SANDBOX_RENEW_MS)
                val current = synchronized(this@SandboxClient) {
                    if (id == session) {
                        latest?.also { updates.trySend(Update.Show(session, it)) }
                    } else {
                        null
                    }
                }
                if (current == null) break
            }
        }
    }

    @Synchronized
    fun update(state: PreviewSandboxUiState) {
        if (id == 0L || latest == state) return
        latest = state
        updates.trySend(Update.Show(id, state))
    }

    @Synchronized
    fun stop() {
        if (id == 0L && !_active.value) return
        id = 0L
        latest = null
        heartbeat?.cancel()
        heartbeat = null
        _active.value = false
        updates.trySend(Update.Clear)
    }
}
