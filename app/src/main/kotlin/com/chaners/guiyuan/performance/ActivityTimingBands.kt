package com.chaners.guiyuan.performance

/** V1 elapsed-time intervals, not display frame budgets or jank thresholds. */
internal object ActivityTimingBands {
    const val SIZE = 4
    private val lowerNs = longArrayOf(0L, 1_000_000L, 4_000_000L, 8_000_000L)

    val lowerBoundsNsCsv: String get() = lowerNs.joinToString(",")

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

    /** Reserve the exact maximum; bound both feasible totals without overflowing. */
    fun valid(counts: List<Long>, timing: ActivityPathTiming): Boolean {
        if (counts.size != SIZE || !timing.valid()) return false
        if (timing.samples == 0L) return counts.all { it == 0L }
        val peakBand = index(timing.maxNs)
        if (counts[peakBand] <= 0L) return false
        var remaining = timing.samples - 1L
        var minimumBudget = timing.totalNs - timing.maxNs
        var maximumBudget = minimumBudget
        for (i in counts.indices) {
            if (counts[i] < 0L || (i > peakBand && counts[i] > 0L)) return false
            val count = counts[i] - if (i == peakBand) 1L else 0L
            val floor = lowerNs[i]
            if (count !in 0L..remaining || (floor > 0L && count > minimumBudget / floor)) return false
            remaining -= count
            minimumBudget -= count * floor
            val ceiling = if (i == SIZE - 1) timing.maxNs else minOf(timing.maxNs, lowerNs[i + 1] - 1L)
            if (ceiling > 0L) {
                maximumBudget = if (count > maximumBudget / ceiling) 0L else maximumBudget - count * ceiling
            }
        }
        return remaining == 0L && maximumBudget == 0L
    }
}
