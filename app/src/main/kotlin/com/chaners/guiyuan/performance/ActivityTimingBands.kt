package com.chaners.guiyuan.performance

/** V1 elapsed-time intervals, not display frame budgets or jank thresholds. */
internal object ActivityTimingBands {
    const val SIZE = 4
    private val lowerNs = longArrayOf(0L, 1_000_000L, 4_000_000L, 8_000_000L)

    fun index(elapsedNs: Long): Int = when {
        elapsedNs < lowerNs[1] -> 0
        elapsedNs < lowerNs[2] -> 1
        elapsedNs < lowerNs[3] -> 2
        else -> 3
    }

    fun decode(raw: String?): List<Long>? {
        if (raw == null || raw.length > 79) return null
        val fields = raw.split(',')
        if (fields.size != SIZE) return null
        return fields.map { it.toLongOrNull() ?: return null }
    }

    /** Reject impossible counts, maxima and lower-bound totals without overflowing. */
    fun valid(counts: List<Long>, timing: ActivityPathTiming): Boolean {
        if (counts.size != SIZE) return false
        var remaining = timing.samples
        var budget = timing.totalNs
        for (i in counts.indices) {
            val count = counts[i]
            val floor = lowerNs[i]
            if (count !in 0L..remaining || (floor > 0L && count > budget / floor)) return false
            remaining -= count
            budget -= count * floor
        }
        return remaining == 0L && (timing.samples == 0L ||
            counts.indexOfLast { it > 0L } == index(timing.maxNs))
    }
}
