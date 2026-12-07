package com.chaners.guiyuan.performance

import kotlinx.serialization.Serializable

/** Append-only boundary order. Completed calls, including nested work and early returns. */
internal enum class OwnedWorkPath(val slowPath: SlowPath, val reportPrefix: String) {
    VISUAL_CONFIG(SlowPath.VISUAL_CONFIG, "visualConfigRead"),
    FEATURE_CONFIG(SlowPath.FEATURE_CONFIG, "featureConfigRead"),
    FONT_REFRESH(SlowPath.FONT_REFRESH, "fontAxisRefresh"),
    NATIVE_INVENTORY(SlowPath.NATIVE_INVENTORY, "nativeInventoryScan"),
    HOME_LAYOUT(SlowPath.HOME_LAYOUT, "homeLayout"),
    KEYGUARD_LAYOUT(SlowPath.KEYGUARD_LAYOUT, "keyguardAodLayout"),
    CC_LAYOUT(SlowPath.CC_LAYOUT, "ccProjectionLayout"),
    CC_PRE_DRAW(SlowPath.CC_PRE_DRAW, "ccPreDraw"),
    CC_TRANSITION_DRAW(SlowPath.CC_TRANSITION_DRAW, "ccTransitionDraw"),
}

@Serializable
internal data class OwnedWorkTiming(val paths: List<ActivityPathTiming>) {
    fun valid(): Boolean = (paths.size == LEGACY_PATHS || paths.size == OwnedWorkPath.entries.size) &&
        paths.all { it.verifiedBands() != null }

    fun encode(): String? = if (valid()) paths.flatMap {
        listOf(it.samples, it.totalNs, it.maxNs) + requireNotNull(it.verifiedBands())
    }.joinToString(",") else null

    companion object {
        const val FIELD = "ownedWorkTimingV1"
        const val FIELD_V2 = "ownedWorkTimingV2"
        private const val LEGACY_PATHS = 4
        private const val FIELDS = 7

        fun decode(raw: String?, current: Boolean = false): OwnedWorkTiming? {
            val count = (if (current) OwnedWorkPath.entries.size else LEGACY_PATHS) * FIELDS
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
