package com.chaners.guiyuan.performance

import kotlinx.serialization.Serializable

/** One selected store boundary and publication outcome; not exclusive CPU time. */
@Serializable
internal data class StatePathTiming(
    val timing: ActivityPathTiming,
    val peakStartOffsetNs: Long?,
    val peakJavaThreadId: Long?,
) {
    fun valid(expectedSamples: Long, limit: Long): Boolean {
        if (timing.samples != expectedSamples || timing.verifiedBands() == null) return false
        if (expectedSamples == 0L) return peakStartOffsetNs == null && peakJavaThreadId == null
        val offset = peakStartOffsetNs ?: return false
        return offset in 0L..limit && timing.maxNs <= limit - offset &&
            (peakJavaThreadId ?: 0L) > 0L
    }

    internal fun wire(): List<Long> = listOf(timing.samples, timing.totalNs, timing.maxNs) +
        requireNotNull(timing.verifiedBands()) + listOf(peakStartOffsetNs ?: -1L, peakJavaThreadId ?: 0L)
}

/** Stable V1 ordering: battery, wifi, mobile signal; each published then not published. */
@Serializable
internal data class StatePathTimingEvidence(val paths: List<StatePathTiming>) {
    fun valid(receipts: StateReceiptEvidence?, windowMs: Long = MAX_ACTIVITY_LEASE_MS + ACTIVITY_FINISH_GRACE_MS): Boolean {
        val limit = activityWindowLimitNs(windowMs) ?: return false
        if (receipts?.valid() != true || paths.size != GROUPS) return false
        val counts = listOf(receipts.battery, receipts.wifi, receipts.mobileSignal)
            .flatMap { listOf(it.published, it.completed - it.published) }
        return paths.indices.all { paths[it].valid(counts[it], limit) }
    }

    fun encode(receipts: StateReceiptEvidence?, windowMs: Long = MAX_ACTIVITY_LEASE_MS + ACTIVITY_FINISH_GRACE_MS): String? =
        if (valid(receipts, windowMs)) paths.flatMap(StatePathTiming::wire).joinToString(",") else null

    companion object {
        const val FIELD = "statePathTimingV1"
        const val GROUPS = 6
        private const val FIELDS_PER_GROUP = 9

        fun decode(raw: String?, receipts: StateReceiptEvidence?, windowMs: Long = MAX_ACTIVITY_LEASE_MS + ACTIVITY_FINISH_GRACE_MS): StatePathTimingEvidence? {
            if (raw == null || raw.length > GROUPS * FIELDS_PER_GROUP * 20) return null
            val fields = raw.split(',')
            if (fields.size != GROUPS * FIELDS_PER_GROUP) return null
            val values = fields.map { it.toLongOrNull() ?: return null }
            val paths = values.chunked(FIELDS_PER_GROUP).map { group ->
                if (group[7] < -1L || group[8] < 0L) return null
                StatePathTiming(
                    ActivityPathTiming(group[0], group[1], group[2], group.subList(3, 7)),
                    group[7].takeUnless { it == -1L },
                    group[8].takeUnless { it == 0L },
                )
            }
            return StatePathTimingEvidence(paths).takeIf { it.valid(receipts, windowMs) }
        }
    }
}
