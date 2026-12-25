package com.chaners.guiyuan.performance

import kotlinx.serialization.Serializable

/** Append-only wire order. Counts are observed operation receipts, not live resources. */
internal enum class OwnedActivityEvent {
    DIAG_LISTENER_REGISTERED, DIAG_LISTENER_REMOVED, DIAG_LISTENER_REMOVE_FAILED,
    FEATURE_LISTENER_REGISTERED, FEATURE_LISTENER_REMOVED, FEATURE_LISTENER_REMOVE_FAILED,
    VISUAL_LISTENER_REGISTERED, VISUAL_LISTENER_REMOVED, VISUAL_LISTENER_REMOVE_FAILED,
    MAIN_DISPATCH_HOST_ACCEPTED, MAIN_DISPATCH_HANDLER_ACCEPTED, MAIN_DISPATCH_REJECTED,
    FONT_DISPATCH_ACCEPTED, FONT_DISPATCH_REJECTED,
    SANDBOX_LISTENER_REGISTERED, SANDBOX_LISTENER_REMOVED, SANDBOX_LISTENER_REMOVE_FAILED,
}

@Serializable
internal data class OwnedActivityEvidence(val counts: List<Long>) {
    fun valid(): Boolean = counts.size == OwnedActivityEvent.entries.size && counts.all { it >= 0L }

    fun encode(): String? = counts.takeIf { valid() }?.joinToString(",")

    companion object {
        const val FIELD = "ownedActivityV1"

        fun decode(raw: String?): OwnedActivityEvidence? {
            val size = OwnedActivityEvent.entries.size
            if (raw == null || raw.length > size * 20) return null
            val parts = raw.split(',')
            if (parts.size != size) return null
            return OwnedActivityEvidence(parts.map { it.toLongOrNull() ?: return null }).takeIf { it.valid() }
        }
    }
}
