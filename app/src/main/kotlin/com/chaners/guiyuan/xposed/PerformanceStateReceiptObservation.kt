package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.ActivityPathTiming
import com.chaners.guiyuan.performance.MAX_ACTIVITY_LEASE_MS
import com.chaners.guiyuan.performance.ACTIVITY_FINISH_GRACE_MS
import com.chaners.guiyuan.performance.ActivityTimingBands
import com.chaners.guiyuan.performance.StatePathTiming
import com.chaners.guiyuan.performance.StatePathTimingEvidence
import com.chaners.guiyuan.performance.StateReceiptCount
import com.chaners.guiyuan.performance.StateReceiptEvidence

/** V1 selected collector boundaries; not all calls into the state store. */
internal enum class StateReceiptSource { BATTERY, WIFI, MOBILE_SIGNAL }

/** One existing active lease, one lock, six fixed timing groups; no individual event allocation. */
internal class PerformanceStateReceiptObservation {
    private val completed = LongArray(StateReceiptSource.entries.size)
    private val published = LongArray(StateReceiptSource.entries.size)
    private val timing = Array(StatePathTimingEvidence.GROUPS) { StatePathAccumulator() }
    private var closed = false
    private var invalid = false

    @Synchronized
    fun record(source: StateReceiptSource, didPublish: Boolean, elapsedNs: Long, offsetNs: Long) {
        if (closed || invalid) return
        val i = source.ordinal
        if (completed[i] == Long.MAX_VALUE) {
            invalid = true
            return
        }
        completed[i]++
        if (didPublish) published[i]++
        timing[i * 2 + if (didPublish) 0 else 1].record(elapsedNs, offsetNs)
    }

    @Synchronized
    fun finish(): StateReceiptEvidence? {
        closed = true
        if (invalid) return null
        fun count(source: StateReceiptSource) = StateReceiptCount(completed[source.ordinal], published[source.ordinal])
        return StateReceiptEvidence(count(StateReceiptSource.BATTERY), count(StateReceiptSource.WIFI), count(StateReceiptSource.MOBILE_SIGNAL))
    }

    @Synchronized
    fun timingSnapshot(receipts: StateReceiptEvidence?, windowMs: Long = MAX_ACTIVITY_LEASE_MS + ACTIVITY_FINISH_GRACE_MS): StatePathTimingEvidence? {
        if (!closed || invalid || receipts == null) return null
        val paths = timing.map { it.snapshot() ?: return null }
        return StatePathTimingEvidence(paths).takeIf { it.valid(receipts, windowMs) }
    }
}

/** Only used under the observation lock. Retain the first maximum, not a per-call log. */
private class StatePathAccumulator {
    private var samples = 0L
    private var totalNs = 0L
    private var maxNs = 0L
    private var peakOffsetNs = -1L
    private var peakThreadId = 0L
    private val bands = LongArray(ActivityTimingBands.SIZE)
    private var invalid = false

    fun record(elapsedNs: Long, offsetNs: Long) {
        if (invalid) return
        if (elapsedNs < 0L || offsetNs < 0L || samples == Long.MAX_VALUE || elapsedNs > Long.MAX_VALUE - totalNs) {
            invalid = true
            return
        }
        if (samples == 0L || elapsedNs > maxNs) {
            maxNs = elapsedNs
            peakOffsetNs = offsetNs
            peakThreadId = Thread.currentThread().id
        }
        samples++
        totalNs += elapsedNs
        bands[ActivityTimingBands.index(elapsedNs)]++
    }

    fun snapshot(): StatePathTiming? = if (invalid) null else StatePathTiming(
        ActivityPathTiming(samples, totalNs, maxNs, bands.toList()),
        peakOffsetNs.takeUnless { it == -1L }, peakThreadId.takeUnless { it == 0L },
    )
}
