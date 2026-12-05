package com.chaners.guiyuan.performance

import kotlinx.serialization.Serializable

internal const val PERFORMANCE_REQUEST_KEY = "performance.activity.request"
internal const val MAX_ACTIVITY_LEASE_MS = 75_000L
internal const val ACTIVITY_FINISH_GRACE_MS = 2_000L

/**
 * A transient, bounded command delivered via existing runtime preference transport.
 * The encoded value may outlive the app process, but never authorizes activity
 * outside the one expiry window; this is not a persistent user preference.
 */
internal data class ActivityRequest(
    val token: String,
    val createdElapsedMs: Long,
    val expiresElapsedMs: Long,
) {
    fun encode(): String = "1|$token|$createdElapsedMs|$expiresElapsedMs"

    // Requests already present before a new module loader starts must not be
    // replayed after SystemUI Hot Reload. Old activity observations are retired.
    fun belongsToGeneration(generationBeganElapsedMs: Long): Boolean =
        generationBeganElapsedMs >= 0L && createdElapsedMs >= generationBeganElapsedMs

    // Handler uses uptime, not elapsed realtime: a sleeping device can deliver
    // its expiry callback late. Drop late/early summaries instead of extending
    // the observation window or pretending that sampling remained bounded.
    fun isTimelyCompletion(nowMs: Long): Boolean =
        nowMs >= expiresElapsedMs && nowMs - expiresElapsedMs <= ACTIVITY_FINISH_GRACE_MS

    /** A valid observation must begin before expiry; grace is for completion only. */
    fun acceptsObservation(startMs: Long, endMs: Long): Boolean =
        startMs in createdElapsedMs until expiresElapsedMs &&
            endMs > startMs && isTimelyCompletion(endMs)

    fun isValid(nowMs: Long): Boolean =
        token.matches(TOKEN_PATTERN) &&
            createdElapsedMs > 0L &&
            createdElapsedMs <= nowMs &&
            expiresElapsedMs > nowMs &&
            expiresElapsedMs > createdElapsedMs &&
            expiresElapsedMs - createdElapsedMs <= MAX_ACTIVITY_LEASE_MS

    companion object {
        private val TOKEN_PATTERN = Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")

        fun decode(raw: String?, nowMs: Long): ActivityRequest? {
            if (raw == null || raw.length > 128) return null
            val fields = raw.split('|')
            if (fields.size != 4 || fields[0] != "1") return null
            val created = fields[2].toLongOrNull() ?: return null
            val expiry = fields[3].toLongOrNull() ?: return null
            return ActivityRequest(fields[1], created, expiry).takeIf { it.isValid(nowMs) }
        }
    }
}

internal enum class ActivityMetric {
    MODEL_EVALUATIONS,
    MODEL_CHANGED,
    REDRAW_REQUESTS,
    COMPLETED_DRAWS,
}

@Serializable
internal data class ActivitySummary(
    val token: String,
    val observedFromElapsedMs: Long,
    val observedUntilElapsedMs: Long,
    val modelEvaluations: Long,
    val modelChanges: Long,
    val redrawRequests: Long,
    val completedDraws: Long,
    val ccVisibility: CcVisibilityEvidence? = null,
    val modelTiming: ActivityPathTiming? = null,
    val drawTiming: ActivityPathTiming? = null,
    val redrawEvidence: RedrawOriginEvidence? = null,
    val ccExpansionEvidence: CcExpansionEvidence? = null,
    val stateReceipts: StateReceiptEvidence? = null,
    val statePathTiming: StatePathTimingEvidence? = null,
    val slowPaths: SlowPathEvidence? = null,
    val ownedWorkTiming: OwnedWorkTiming? = null,
    val ownedActivity: OwnedActivityEvidence? = null,
    val dispatchTiming: DispatchTimingEvidence? = null,
)

/** Paired native visibility callbacks, not proof of full expansion or scene completion. */
@Serializable
internal data class CcVisibilityEvidence(val receipts: Long, val visibleHiddenPairs: Long)

/** Counters describe requests, not distinct displayed frames or energy. */
@Serializable
internal data class RedrawOriginEvidence(
    val model: Long,
    val tint: Long,
    val visual: Long,
    val viewport: Long,
    val other: Long,
    val nativeTransition: Long,
    val visibilityRevealed: Long,
    val redundantVisible: Long,
)

/** Conservative native callbacks: almost-full, return-to-zero, then hidden. */
@Serializable
internal data class CcExpansionEvidence(
    val fractionReceipts: Long,
    val fullRangeVisibleHiddenPairs: Long,
)
