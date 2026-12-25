package com.chaners.guiyuan.performance

import kotlinx.serialization.Serializable

/** Selected queued callbacks, not native queue internals or all module tasks. */
internal enum class DispatchPath(val reportPrefix: String) {
    FEATURE("featureDispatch"), VISUAL("visualDispatch"), FONT("fontDispatch"),
}

@Serializable
internal data class DispatchTimingEvidence(val paths: List<ActivityPathTiming>) {
    fun valid(): Boolean = paths.size == DispatchPath.entries.size * 2 &&
        paths.all { it.verifiedBands() != null } &&
        DispatchPath.entries.all { paths[it.ordinal * 2 + 1].samples <= paths[it.ordinal * 2].samples }

    fun encode(): String? = if (valid()) paths.flatMap {
        listOf(it.samples, it.totalNs, it.maxNs) + requireNotNull(it.verifiedBands())
    }.joinToString(",") else null

    companion object {
        const val FIELD = "dispatchTimingV1"
        private const val FIELDS = 7

        fun decode(raw: String?): DispatchTimingEvidence? {
            val count = DispatchPath.entries.size * 2 * FIELDS
            if (raw == null || raw.length > count * 20) return null
            val fields = raw.split(',')
            if (fields.size != count) return null
            val values = fields.map { it.toLongOrNull() ?: return null }
            return DispatchTimingEvidence(values.chunked(FIELDS).map {
                ActivityPathTiming(it[0], it[1], it[2], it.subList(3, FIELDS))
            }).takeIf { it.valid() }
        }
    }
}
