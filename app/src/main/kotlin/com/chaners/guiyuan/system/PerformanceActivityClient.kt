package com.chaners.guiyuan.system

import android.content.Context
import android.os.SystemClock
import com.chaners.guiyuan.performance.ACTIVITY_FINISH_GRACE_MS
import com.chaners.guiyuan.performance.MANUAL_ACTIVITY_RENEW_MS
import com.chaners.guiyuan.performance.ActivityRequest
import com.chaners.guiyuan.performance.PERFORMANCE_REQUEST_KEY
import com.chaners.guiyuan.settings.RUNTIME_REMOTE_PREFS_NAME
import io.github.libxposed.service.XposedService
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** No permanently running work: one request, one bounded wait, one log snapshot. */
internal class PerformanceActivityClient(
    service: () -> XposedService?,
) {
    private val requests = PerformanceActivityRequestTransport(service)

    suspend fun <T> withRequest(
        duration: PerformanceDuration,
        sample: suspend (ActivityRequest?) -> T,
    ): T {
        val now = SystemClock.elapsedRealtime()
        val request = ActivityRequest(
            token = UUID.randomUUID().toString(),
            createdElapsedMs = now,
            expiresElapsedMs = now + duration.seconds * 1_000L + 2_000L,
        )
        if (!request.isValid(now)) return sample(null)
        return withOwnedActivityRequest(request, requests::publish, requests::clear, sample)
    }

    /** The same token survives renewals; a cancelled session removes only its own request. */
    suspend fun <T> withManualRequest(
        stop: Deferred<Unit>,
        sample: suspend (Deferred<ActivityRequest?>) -> T,
    ): T? {
        val request = ActivityRequest.startManual(UUID.randomUUID().toString(), SystemClock.elapsedRealtime())
            ?: return null
        try {
            if (!requests.publish(request)) return null
            return coroutineScope {
                val completion = async {
                    val final = maintainManualActivityRequest(
                        request,
                        awaitStop = { withTimeoutOrNull(MANUAL_ACTIVITY_RENEW_MS) { stop.await(); true } == true },
                        now = SystemClock::elapsedRealtime,
                        write = requests::replaceManual,
                    )
                    if (final != null) {
                        val remaining = requireNotNull(final.finishElapsedMs) + ACTIVITY_FINISH_GRACE_MS - SystemClock.elapsedRealtime()
                        if (remaining > 0L) delay(remaining)
                    }
                    final
                }
                try {
                    sample(completion)
                } finally {
                    completion.cancelAndJoin()
                }
            }
        } finally {
            withContext(NonCancellable) { requests.clearManual(request) }
        }
    }

    suspend fun canRequest(): Boolean = requests.canRequest()

    /** Keep observing interference until every admissible module completion has ended. */
    suspend fun awaitObservationEnd(request: ActivityRequest) {
        val remaining = request.expiresElapsedMs + ACTIVITY_FINISH_GRACE_MS - SystemClock.elapsedRealtime()
        if (remaining > 0L) delay(remaining)
    }

    suspend fun read(
        context: Context,
        request: ActivityRequest,
        currentPid: Int,
    ): ModuleActivityOutcome {
        val log = PerformanceLogReader.read(context, request, currentPid)
        return interpretModuleActivityLog(log, request, currentPid)
    }
}

/** IO and token-conditional writes to the single remote request key. */
private class PerformanceActivityRequestTransport(private val service: () -> XposedService?) {
    suspend fun replaceManual(previous: ActivityRequest, next: ActivityRequest): Boolean =
        withContext(Dispatchers.IO) { replaceManualOnIo(previous, next) }

    private fun replaceManualOnIo(previous: ActivityRequest, next: ActivityRequest): Boolean {
        val remote = remotePreferences() ?: return false
        return runCatching {
            if (remote.getString(PERFORMANCE_REQUEST_KEY, null) != previous.encode() ||
                !next.isValid(SystemClock.elapsedRealtime())) false
            else remote.edit()?.putString(PERFORMANCE_REQUEST_KEY, next.encode())?.commit() == true
        }.onFailure(::rethrowPerformanceCancellationOrFatal).getOrDefault(false)
    }

    suspend fun clearManual(initial: ActivityRequest) = withContext(Dispatchers.IO) {
        runCatching {
            withTimeout<Unit>(2_000L) {
                clearManualOnIo(initial)
            }
        }.onFailure(::rethrowPerformanceFatal)
        Unit
    }

    private fun clearManualOnIo(initial: ActivityRequest) {
        val remote = remotePreferences() ?: return
        // Renewal may commit before a cancelled Binder result returns to the caller.
        val prefix = "2|${initial.token}|${initial.createdElapsedMs}|"
        if (remote.getString(PERFORMANCE_REQUEST_KEY, null)?.startsWith(prefix) == true) {
            remote.edit()?.remove(PERFORMANCE_REQUEST_KEY)?.commit()
        }
    }

    suspend fun canRequest(): Boolean = withContext(Dispatchers.IO) { remotePreferences() != null }

    suspend fun publish(request: ActivityRequest): Boolean = withContext(Dispatchers.IO) {
        publishOnIo(request)
    }

    private fun publishOnIo(request: ActivityRequest): Boolean {
        val remote = remotePreferences() ?: return false
        if (!request.isValid(SystemClock.elapsedRealtime())) return false
        return runCatching {
            remote.edit()?.putString(PERFORMANCE_REQUEST_KEY, request.encode())?.commit() == true
        }.onFailure(::rethrowPerformanceCancellationOrFatal).getOrDefault(false)
    }

    suspend fun clear(request: ActivityRequest) {
        // An interrupted app must not keep the module's observer alive; absolute
        // expiry on the module side is the final safety bound if Binder is unavailable.
        withContext(Dispatchers.IO) {
            runCatching {
                withTimeout(2_000L) { clearOnIo(request) }
            }.onFailure(::rethrowPerformanceFatal)
        }
    }

    private fun clearOnIo(request: ActivityRequest) {
        val remote = remotePreferences() ?: return
        if (remote.getString(PERFORMANCE_REQUEST_KEY, null) == request.encode()) {
            remote.edit()?.remove(PERFORMANCE_REQUEST_KEY)?.commit()
        }
    }

    private fun remotePreferences() = runCatching {
        service()?.takeIf { it.apiVersion >= 102 && "com.android.systemui" in it.scope }
            ?.getRemotePreferences(RUNTIME_REMOTE_PREFS_NAME)
    }.onFailure(::rethrowPerformanceCancellationOrFatal).getOrNull()
}

/** One writer orders renewals and finalization. A failed renewal must not start a new observation. */
internal suspend fun maintainManualActivityRequest(
    initial: ActivityRequest,
    awaitStop: suspend () -> Boolean,
    now: () -> Long,
    write: suspend (ActivityRequest, ActivityRequest) -> Boolean,
): ActivityRequest? {
    var current = initial
    while (true) {
        val stop = awaitStop()
        val time = now()
        val next = (if (stop) current.requestFinish(time) else current.renew(time)) ?: return null
        if (!write(current, next)) return null
        if (stop) return next
        current = next
    }
}

/** Own the token before publication: cancellation of the dispatch back from IO must not leak it. */
internal suspend fun <T> withOwnedActivityRequest(
    request: ActivityRequest,
    publish: suspend (ActivityRequest) -> Boolean,
    clear: suspend (ActivityRequest) -> Unit,
    sample: suspend (ActivityRequest?) -> T,
): T {
    try {
        val published = publish(request)
        currentCoroutineContext().ensureActive()
        if (published) return sample(request)
    } finally {
        withContext(NonCancellable) { clear(request) }
    }
    currentCoroutineContext().ensureActive()
    return sample(null)
}

private fun rethrowPerformanceCancellationOrFatal(error: Throwable) {
    if (error is CancellationException) throw error
    rethrowPerformanceFatal(error)
}

private fun rethrowPerformanceFatal(error: Throwable) {
    if (error is VirtualMachineError || error is ThreadDeath) throw error
}
