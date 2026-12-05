package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.ActivityPathTiming
import com.chaners.guiyuan.performance.ActivityTimingBands

/** Bounded, active-test-only aggregate; never retain individual samples. */
internal class PerformancePathTimingAccumulator {
    private var samples = 0L
    private var totalNs = 0L
    private var maxNs = 0L
    private val bands = LongArray(ActivityTimingBands.SIZE)
    private var closed = false
    private var invalid = false

    @Synchronized
    fun record(elapsedNs: Long) {
        if (closed || invalid) return
        if (elapsedNs < 0L || samples == Long.MAX_VALUE || elapsedNs > Long.MAX_VALUE - totalNs) {
            invalid = true
            return
        }
        samples++
        totalNs += elapsedNs
        maxNs = maxOf(maxNs, elapsedNs)
        bands[ActivityTimingBands.index(elapsedNs)]++
    }

    @Synchronized
    fun finish(): ActivityPathTiming? {
        closed = true
        return if (invalid) null else ActivityPathTiming(samples, totalNs, maxNs, bands.toList())
    }
}
