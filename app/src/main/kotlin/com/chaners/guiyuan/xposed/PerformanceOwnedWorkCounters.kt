package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.DispatchPath
import com.chaners.guiyuan.performance.OwnedActivityEvent
import com.chaners.guiyuan.performance.OwnedWorkPath
import com.chaners.guiyuan.performance.SlowPath
import com.chaners.guiyuan.performance.SlowPathEvidence

/** Existing owned work/receipt timing, sharing the same bounded active observation. */
internal object PerformanceOwnedWorkCounters {
    /** Observe the existing call result without changing native/collector behavior. */
    internal inline fun <T : Any> observeStateReceipt(source: StateReceiptSource, block: () -> T?): T? {
        val session = PerformanceActivityCounters.currentObservation ?: return block()
        val started = session.clock.nowNs()
        if (!session.withinLease(started)) return block()
        val result = block()
        val ended = session.clock.nowNs()
        val elapsed = ended - started
        if (PerformanceActivityCounters.currentObservation === session && session.withinLease(ended)) {
            session.stateReceipts.record(source, result != null, elapsed, started - session.beganNanos)
            if (elapsed >= SlowPathEvidence.THRESHOLD_NS) {
                val path = SlowPath.entries[2 + source.ordinal * 2 + if (result != null) 0 else 1]
                session.slowPaths.record(path, started, elapsed)
            }
        }
        return result
    }

    /** Existing owned work only; no new callback, task or listener. */
    internal inline fun <T> measureOwnedWork(path: OwnedWorkPath, block: () -> T): T {
        val session = PerformanceActivityCounters.currentObservation ?: return block()
        val started = session.clock.nowNs()
        if (!session.withinLease(started)) return block()
        val result = block()
        val ended = session.clock.nowNs()
        val elapsed = ended - started
        if (PerformanceActivityCounters.currentObservation === session && session.withinLease(ended)) {
            session.ownedWork[path.ordinal].record(elapsed)
            if (elapsed >= SlowPathEvidence.THRESHOLD_NS) {
                session.slowPaths.record(path.slowPath, started, elapsed)
            }
        }
        return result
    }

    /**
     * The disabled path returns the original Runnable. A queued wrapper retains
     * only its token and enqueue time, never the observation's storage or clock.
     */
    fun wrapDispatch(path: DispatchPath, task: Runnable): Runnable {
        val session = PerformanceActivityCounters.currentObservation ?: return task
        val queued = session.clock.nowNs()
        if (!session.withinLease(queued)) return task
        val token = session.request.token
        return Runnable { runDispatched(path, token, queued, task) }
    }

    private fun runDispatched(path: DispatchPath, token: String, queued: Long, task: Runnable) {
        val session = PerformanceActivityCounters.currentObservation
        if (session == null || session.request.token != token) {
            task.run()
            return
        }
        val started = session.clock.nowNs()
        if (!session.withinLease(started)) {
            task.run()
            return
        }
        val index = path.ordinal * 2
        session.dispatchTiming[index].record(started - queued)
        task.run()
        val ended = session.clock.nowNs()
        if (PerformanceActivityCounters.currentObservation === session && session.withinLease(ended)) {
            session.dispatchTiming[index + 1].record(ended - started)
        }
    }

    fun ownedActivity(event: OwnedActivityEvent) {
        PerformanceActivityCounters.currentObservation?.takeIf { it.receiptAllowed() }?.ownedActivity?.incrementAndGet(event.ordinal)
    }
}
