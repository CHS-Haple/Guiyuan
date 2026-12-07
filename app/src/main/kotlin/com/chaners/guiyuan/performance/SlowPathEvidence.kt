package com.chaners.guiyuan.performance

import kotlinx.serialization.Serializable

/** Fixed V1 path IDs refer to the exact instrumented module boundaries. */
@Serializable
internal enum class SlowPath {
    MODEL, DRAW, BATTERY_PUBLISHED, BATTERY_NOT_PUBLISHED,
    WIFI_PUBLISHED, WIFI_NOT_PUBLISHED, MOBILE_PUBLISHED, MOBILE_NOT_PUBLISHED,
    // Append only; existing V1 path IDs never change.
    VISUAL_CONFIG, FEATURE_CONFIG, FONT_REFRESH, NATIVE_INVENTORY,
    MODEL_HOME, MODEL_CONTROL_CENTER, MODEL_KEYGUARD, MODEL_AOD,
    DRAW_HOME, DRAW_CONTROL_CENTER, DRAW_KEYGUARD, DRAW_AOD,
    HOME_LAYOUT, KEYGUARD_LAYOUT, CC_LAYOUT, CC_PRE_DRAW, CC_TRANSITION_DRAW,
}

@Serializable
internal data class SlowPathEvent(
    val path: SlowPath,
    val startOffsetNs: Long,
    val durationNs: Long,
    val linuxTid: Int?,
)

@Serializable
internal data class SlowPathEvidence(
    val eligibleCount: Long,
    val bootTimeAnchorNs: Long?,
    val events: List<SlowPathEvent>,
) {
    fun valid(windowMs: Long): Boolean {
        val limit = activityWindowLimitNs(windowMs) ?: return false
        if (eligibleCount < 0L || events.size.toLong() != minOf(eligibleCount, CAPACITY.toLong())) return false
        if (bootTimeAnchorNs != null && bootTimeAnchorNs <= 0L) return false
        if (bootTimeAnchorNs != null && bootTimeAnchorNs > Long.MAX_VALUE - limit) return false
        return events.all { event ->
            event.startOffsetNs in 0L..limit &&
                event.durationNs in THRESHOLD_NS..(limit - event.startOffsetNs) &&
                (event.linuxTid == null || event.linuxTid > 0) &&
                (bootTimeAnchorNs == null || event.linuxTid != null)
        }
    }

    fun encode(windowMs: Long): String? {
        if (!valid(windowMs)) return null
        return (listOf(eligibleCount, bootTimeAnchorNs ?: 0L) + events.flatMap {
            listOf(it.path.ordinal.toLong(), it.startOffsetNs, it.durationNs, it.linuxTid?.toLong() ?: 0L)
        }).joinToString(",")
    }

    companion object {
        const val FIELD = "slowPathsV1"
        const val CAPACITY = 8
        // Capture selection only; not a frame deadline or health classification.
        const val THRESHOLD_NS = 4_000_000L

        fun decode(raw: String?, windowMs: Long, observedFromMs: Long): SlowPathEvidence? {
            if (raw == null || raw.length > (2 + CAPACITY * 4) * 20) return null
            val fields = raw.split(',')
            if (fields.size < 2 || (fields.size - 2) % 4 != 0 || fields.size > 2 + CAPACITY * 4) return null
            val values = fields.map { it.toLongOrNull() ?: return null }
            val anchor = values[1].takeUnless { it == 0L }
            if (anchor != null && (anchor / 1_000_000L - observedFromMs !in 0L..2_000L)) return null
            val events = values.drop(2).chunked(4).map { item ->
                if (item[0] !in 0L until SlowPath.entries.size.toLong() || item[3] !in 0L..Int.MAX_VALUE.toLong()) return null
                SlowPathEvent(SlowPath.entries[item[0].toInt()], item[1], item[2], item[3].toInt().takeUnless { it == 0 })
            }
            return SlowPathEvidence(values[0], anchor, events).takeIf { it.valid(windowMs) }
        }
    }
}
