package com.chaners.guiyuan.performance

import kotlinx.serialization.Serializable

/** V1 fixed ordering. Completed work only, not all task or listener activity. */
internal enum class OwnedWorkPath(val slowPath: SlowPath, val reportPrefix: String) {
    VISUAL_CONFIG(SlowPath.VISUAL_CONFIG, "visualConfigRead"),
    FEATURE_CONFIG(SlowPath.FEATURE_CONFIG, "featureConfigRead"),
    FONT_REFRESH(SlowPath.FONT_REFRESH, "fontAxisRefresh"),
    NATIVE_INVENTORY(SlowPath.NATIVE_INVENTORY, "nativeInventoryScan"),
}

@Serializable
internal data class OwnedWorkTiming(val paths: List<ActivityPathTiming>) {
    fun valid(): Boolean = paths.size == OwnedWorkPath.entries.size &&
        paths.all { it.verifiedBands() != null }

    fun encode(): String? = if (valid()) paths.flatMap {
        listOf(it.samples, it.totalNs, it.maxNs) + requireNotNull(it.verifiedBands())
    }.joinToString(",") else null

    companion object {
        const val FIELD = "ownedWorkTimingV1"
        private const val FIELDS = 7

        fun decode(raw: String?): OwnedWorkTiming? {
            val count = OwnedWorkPath.entries.size * FIELDS
            if (raw == null || raw.length > count * 20) return null
            val fields = raw.split(',')
            if (fields.size != count) return null
            val numbers = fields.map { it.toLongOrNull() ?: return null }
            val paths = numbers.chunked(FIELDS).map {
                ActivityPathTiming(it[0], it[1], it[2], it.subList(3, FIELDS))
            }
            return OwnedWorkTiming(paths).takeIf { it.valid() }
        }
    }
}
