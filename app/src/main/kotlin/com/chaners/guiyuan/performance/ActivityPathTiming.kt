package com.chaners.guiyuan.performance

import kotlinx.serialization.Serializable

/** Completed operations' elapsed time, not thread CPU time or end-to-end frame latency. */
@Serializable
internal data class ActivityPathTiming(val samples: Long, val totalNs: Long, val maxNs: Long) {
    val meanNs: Double? get() = if (samples > 0L) totalNs.toDouble() / samples else null

    fun valid(): Boolean {
        if (samples < 0L || totalNs < 0L || maxNs !in 0L..totalNs) return false
        if (samples == 0L) return totalNs == 0L && maxNs == 0L
        return maxNs >= totalNs / samples + if (totalNs % samples == 0L) 0L else 1L
    }
}

internal fun parseActivityPathTiming(fields: Map<String, String>, prefix: String, operations: Long): ActivityPathTiming? {
    val samples = fields["${prefix}TimingSamples"]?.toLongOrNull() ?: return null
    val total = fields["${prefix}TimingTotalNs"]?.toLongOrNull() ?: return null
    val max = fields["${prefix}TimingMaxNs"]?.toLongOrNull() ?: return null
    return ActivityPathTiming(samples, total, max).takeIf { it.valid() && it.samples <= operations }
}
