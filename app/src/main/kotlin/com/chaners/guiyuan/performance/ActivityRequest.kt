package com.chaners.guiyuan.performance

import kotlinx.serialization.Serializable

internal const val PERFORMANCE_REQUEST_KEY = "performance.activity.request"
internal const val MAX_ACTIVITY_LEASE_MS = 75_000L
internal const val ACTIVITY_FINISH_GRACE_MS = 2_000L
internal const val MANUAL_ACTIVITY_LEASE_MS = 45_000L
internal const val MANUAL_ACTIVITY_RENEW_MS = 15_000L

/** Convert an observed interval safely, with two milliseconds of endpoint rounding allowance. */
internal fun activityWindowLimitNs(windowMs: Long): Long? =
    windowMs.takeIf { it in 1L..((Long.MAX_VALUE - 2_000_000L) / 1_000_000L) }
        ?.let { it * 1_000_000L + 2_000_000L }

/**
 * A transient, bounded command delivered via existing runtime preference transport.
 * The encoded value may outlive the app process, but never authorizes activity
 * outside the one expiry window; this is not a persistent user preference.
 */
internal data class ActivityRequest(
    val token: String,
    val createdElapsedMs: Long,
    val expiresElapsedMs: Long,
    val renewedElapsedMs: Long? = null,
    val finishElapsedMs: Long? = null,
) {
    val manual: Boolean get() = renewedElapsedMs != null
    val initialManual: Boolean get() = manual && renewedElapsedMs == createdElapsedMs && finishElapsedMs == null

    fun encode(): String = if (manual) {
        "2|$token|$createdElapsedMs|$renewedElapsedMs|$expiresElapsedMs|${finishElapsedMs ?: "-"}"
    } else "1|$token|$createdElapsedMs|$expiresElapsedMs"

    fun belongsToGeneration(generationBeganElapsedMs: Long): Boolean =
        generationBeganElapsedMs >= 0L && createdElapsedMs >= generationBeganElapsedMs

    fun isTimelyCompletion(nowMs: Long): Boolean {
        if (manual && finishElapsedMs == null) return false
        val boundary = finishElapsedMs ?: expiresElapsedMs
        return nowMs >= boundary && nowMs - boundary <= ACTIVITY_FINISH_GRACE_MS &&
            nowMs - expiresElapsedMs <= ACTIVITY_FINISH_GRACE_MS
    }

    /** A renewal cannot authorize a late start or extend a completed observation. */
    fun acceptsObservation(startMs: Long, endMs: Long): Boolean =
        startMs in createdElapsedMs until expiresElapsedMs &&
            (!manual || startMs - createdElapsedMs < MANUAL_ACTIVITY_LEASE_MS) &&
            endMs > startMs && isTimelyCompletion(endMs)

    fun isValid(nowMs: Long): Boolean {
        if (!token.matches(TOKEN_PATTERN) || createdElapsedMs <= 0L || createdElapsedMs > nowMs) return false
        val issued = renewedElapsedMs ?: createdElapsedMs
        if (issued < createdElapsedMs || issued > nowMs || expiresElapsedMs <= issued ||
            expiresElapsedMs - issued > MAX_ACTIVITY_LEASE_MS) return false
        if (!manual) return finishElapsedMs == null && expiresElapsedMs > nowMs
        if (expiresElapsedMs - issued != MANUAL_ACTIVITY_LEASE_MS) return false
        val finish = finishElapsedMs
        return if (finish == null) expiresElapsedMs > nowMs
        else finish in issued until expiresElapsedMs && nowMs >= finish &&
            nowMs - finish <= ACTIVITY_FINISH_GRACE_MS
    }

    fun renew(nowMs: Long): ActivityRequest? {
        val issued = renewedElapsedMs ?: return null
        if (finishElapsedMs != null || nowMs <= issued || !isValid(nowMs) ||
            nowMs > Long.MAX_VALUE - MANUAL_ACTIVITY_LEASE_MS) return null
        return copy(renewedElapsedMs = nowMs, expiresElapsedMs = nowMs + MANUAL_ACTIVITY_LEASE_MS)
    }

    fun requestFinish(nowMs: Long): ActivityRequest? =
        if (manual && finishElapsedMs == null && isValid(nowMs)) copy(finishElapsedMs = nowMs) else null

    /** Accept only a continuous renewal or finalization of the already active token. */
    fun advances(previous: ActivityRequest, nowMs: Long): Boolean {
        val issued = renewedElapsedMs ?: return false
        val oldIssued = previous.renewedElapsedMs ?: return false
        if (token != previous.token || createdElapsedMs != previous.createdElapsedMs ||
            previous.finishElapsedMs != null || !isValid(nowMs) ||
            nowMs >= previous.expiresElapsedMs || issued >= previous.expiresElapsedMs) return false
        return if (finishElapsedMs == null) issued > oldIssued
        else issued >= oldIssued && finishElapsedMs < previous.expiresElapsedMs
    }

    companion object {
        private val TOKEN_PATTERN = Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")

        fun startManual(token: String, nowMs: Long): ActivityRequest? {
            if (nowMs <= 0L || nowMs > Long.MAX_VALUE - MANUAL_ACTIVITY_LEASE_MS) return null
            return ActivityRequest(token, nowMs, nowMs + MANUAL_ACTIVITY_LEASE_MS, nowMs)
                .takeIf { it.isValid(nowMs) }
        }

        fun decode(raw: String?, nowMs: Long): ActivityRequest? {
            if (raw == null || raw.length > 128) return null
            val fields = raw.split('|')
            val request = when {
                fields.size == 4 && fields[0] == "1" -> ActivityRequest(
                    fields[1], fields[2].toLongOrNull() ?: return null, fields[3].toLongOrNull() ?: return null,
                )
                fields.size == 6 && fields[0] == "2" -> ActivityRequest(
                    fields[1], fields[2].toLongOrNull() ?: return null, fields[4].toLongOrNull() ?: return null,
                    fields[3].toLongOrNull() ?: return null,
                    if (fields[5] == "-") null else fields[5].toLongOrNull() ?: return null,
                )
                else -> return null
            }
            return request.takeIf { it.isValid(nowMs) }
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
    val modelLocations: ModelLocationEvidence? = null,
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
