package com.chaners.guiyuan.system

import android.content.Context
import androidx.annotation.MainThread
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Session-owned native service lease; only the session callback changes performance state. */
internal class PerformanceForegroundLease(
    private val context: Context?,
    private val isSessionActive: () -> Boolean,
    private val onLost: () -> Unit,
) {
    private class ForegroundRequest(val token: String, val ready: CompletableDeferred<Boolean>)
    private var foreground: ForegroundRequest? = null

    @MainThread
    fun accepts(token: String): Boolean = foreground?.token == token && isSessionActive()

    @MainThread
    fun ready(token: String, ready: Boolean) {
        foreground?.takeIf { it.token == token }?.ready?.complete(ready)
    }

    @MainThread
    fun lost(token: String) {
        if (foreground?.token == token) onLost()
    }

    suspend fun acquire(): Boolean {
        val context = context ?: return true
        val request = ForegroundRequest(UUID.randomUUID().toString(), CompletableDeferred())
        foreground = request
        try {
            PerformanceCaptureService.start(context, request.token)
        } catch (_: RuntimeException) {
            return false
        }
        return withTimeoutOrNull(5_000L) { request.ready.await() } == true
    }

    fun release() {
        if (foreground == null) return
        foreground = null
        context?.let { context ->
            try {
                PerformanceCaptureService.stop(context)
            } catch (_: RuntimeException) {
                // The module lease still expires if the app or service is lost.
            }
        }
    }
}
