package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.SlowPath
import com.chaners.guiyuan.performance.SlowPathEvent
import com.chaners.guiyuan.performance.SlowPathEvidence

/** The production owner supplies BOOTTIME and Linux TID; host tests can use a synthetic clock. */
internal interface PerformanceProbeClock {
    val bootTime: Boolean
    fun nowNs(): Long
    fun linuxTid(): Int

    companion object {
        val relative = object : PerformanceProbeClock {
            override val bootTime = false
            override fun nowNs() = System.nanoTime()
            override fun linuxTid() = 0
        }
    }
}

/** Fixed primitive storage, updated only for completed calls over the capture threshold. */
internal class PerformanceSlowPaths(private val clock: PerformanceProbeClock) {
    val anchorNs = clock.nowNs()
    private val paths = IntArray(SlowPathEvidence.CAPACITY)
    private val offsets = LongArray(SlowPathEvidence.CAPACITY)
    private val durations = LongArray(SlowPathEvidence.CAPACITY)
    private val tids = IntArray(SlowPathEvidence.CAPACITY)
    private var size = 0
    private var eligible = 0L
    private var closed = false
    private var invalid = false

    @Synchronized
    fun record(path: SlowPath, startedNs: Long, durationNs: Long) {
        if (closed || invalid || durationNs < SlowPathEvidence.THRESHOLD_NS) return
        val offset = startedNs - anchorNs
        if (offset < 0L || eligible == Long.MAX_VALUE) {
            invalid = true
            return
        }
        eligible++
        val slot = if (size < paths.size) size++ else shortestSlot()
        if (durations[slot] >= durationNs) return
        val tid = clock.linuxTid()
        if (clock.bootTime && tid <= 0) {
            invalid = true
            return
        }
        paths[slot] = path.ordinal
        offsets[slot] = offset
        durations[slot] = durationNs
        tids[slot] = tid
    }

    private fun shortestSlot(): Int {
        var slot = 0
        for (i in 1 until size) if (durations[i] < durations[slot]) slot = i
        return slot
    }

    @Synchronized
    fun finish(windowMs: Long): SlowPathEvidence? {
        closed = true
        if (invalid) return null
        val events = (0 until size).map { i ->
            SlowPathEvent(SlowPath.entries[paths[i]], offsets[i], durations[i], tids[i].takeIf { it > 0 })
        }.sortedBy { it.startOffsetNs }
        return SlowPathEvidence(eligible, anchorNs.takeIf { clock.bootTime }, events).takeIf { it.valid(windowMs) }
    }
}
