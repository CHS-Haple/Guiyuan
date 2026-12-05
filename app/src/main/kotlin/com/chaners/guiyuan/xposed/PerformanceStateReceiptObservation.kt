package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.StateReceiptCount
import com.chaners.guiyuan.performance.StateReceiptEvidence

/** V1 selected collector boundaries; not all calls into the state store. */
internal enum class StateReceiptSource { BATTERY, WIFI, MOBILE_SIGNAL }

/** Allocated only by an explicit active performance lease. */
internal class PerformanceStateReceiptObservation {
    private val completed = LongArray(StateReceiptSource.entries.size)
    private val published = LongArray(StateReceiptSource.entries.size)
    private var closed = false
    private var invalid = false

    @Synchronized
    fun record(source: StateReceiptSource, didPublish: Boolean) {
        if (closed || invalid) return
        val i = source.ordinal
        if (completed[i] == Long.MAX_VALUE) {
            invalid = true
            return
        }
        completed[i]++
        if (didPublish) published[i]++
    }

    @Synchronized
    fun finish(): StateReceiptEvidence? {
        closed = true
        if (invalid) return null
        fun count(source: StateReceiptSource) = StateReceiptCount(completed[source.ordinal], published[source.ordinal])
        return StateReceiptEvidence(count(StateReceiptSource.BATTERY), count(StateReceiptSource.WIFI), count(StateReceiptSource.MOBILE_SIGNAL))
    }
}
