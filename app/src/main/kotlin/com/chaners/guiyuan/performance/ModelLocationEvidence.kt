package com.chaners.guiyuan.performance

import kotlinx.serialization.Serializable

/** One counter for each RenderController-owned native presentation. */
internal enum class ModelSurface { HOME, CONTROL_CENTER, KEYGUARD, AOD }

/** One changed model may contain multiple changed fields. Append new IDs only. */
internal enum class ModelField {
    INITIAL, BATTERY, CENTER, NETWORK_ACTIVITY, MOBILE_SIGNAL,
    SUBSCRIPTION, VPN, PREVIEW, OTHER,
}

@Serializable
internal data class ModelLocationEvidence(
    val surfaceCounts: List<Long>,
    val fieldCounts: List<Long>,
) {
    fun surfaceCount(surface: ModelSurface): Long = surfaceCounts[surface.ordinal]
    fun fieldCount(surface: ModelSurface, field: ModelField): Long =
        fieldCounts[surface.ordinal * ModelField.entries.size + field.ordinal]

    fun valid(totalChanges: Long): Boolean {
        if (totalChanges < 0L || surfaceCounts.size != ModelSurface.entries.size ||
            fieldCounts.size != ModelSurface.entries.size * ModelField.entries.size) return false
        var remaining = totalChanges
        for (surface in ModelSurface.entries) {
            val count = surfaceCount(surface)
            if (count < 0L || count > remaining) return false
            remaining -= count
            var hasField = false
            for (field in ModelField.entries) {
                val value = fieldCount(surface, field)
                if (value < 0L || value > count) return false
                if (value > 0L) hasField = true
            }
            if (count > 0L && !hasField) return false
        }
        return true
    }

    fun encode(totalChanges: Long): String? =
        if (valid(totalChanges)) (surfaceCounts + fieldCounts).joinToString(",") else null

    companion object {
        const val FIELD = "modelLocationsV1"
        private const val MAX_ENCODED_CHARS = 640

        fun decode(raw: String?, totalChanges: Long): ModelLocationEvidence? {
            if (raw == null || raw.length > MAX_ENCODED_CHARS) return null
            val values = raw.split(",")
            val surfaces = ModelSurface.entries.size
            val expected = surfaces + surfaces * ModelField.entries.size
            if (values.size != expected) return null
            val counts = values.map { it.toLongOrNull() ?: return null }
            return ModelLocationEvidence(counts.take(surfaces), counts.drop(surfaces))
                .takeIf { it.valid(totalChanges) }
        }
    }
}
