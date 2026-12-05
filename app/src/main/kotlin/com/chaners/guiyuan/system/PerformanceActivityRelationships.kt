package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivitySummary

/** Descriptive relationships only; redraw scheduling is not a one-to-one mapping. */
internal data class ActivityRelationships(val modelChangePercent: Double?, val drawsPerRequest: Double?)

internal fun activityRelationships(summary: ActivitySummary): ActivityRelationships {
    val changes = summary.modelChanges
    val evaluations = summary.modelEvaluations
    val requests = summary.redrawRequests
    val draws = summary.completedDraws
    val model = if (evaluations > 0L && changes in 0L..evaluations) {
        changes.toDouble() * 100.0 / evaluations
    } else null
    val draw = if (requests > 0L && draws >= 0L) draws.toDouble() / requests else null
    return ActivityRelationships(model, draw)
}
