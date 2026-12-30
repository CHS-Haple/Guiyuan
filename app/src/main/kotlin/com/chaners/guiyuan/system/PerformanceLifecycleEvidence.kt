package com.chaners.guiyuan.system

import kotlinx.serialization.Serializable

/** Most recent retained, returned lifecycle boundaries of the observed module generation. */
@Serializable
internal data class PerformanceLifecycleStage(
    val stage: String,
    val startedBootNs: Long,
    val durationNs: Long,
    val linuxTid: Int,
)

private val knownStages = setOf(
    "cold.runtimeBindings", "cold.compatibility", "cold.homePresentation",
    "cold.statusIconObserver", "cold.statusHostHook", "cold.batterySource",
    "cold.networkSource", "cold.presentationSources", "cold.controlCenterSource",
    "cold.islandSource", "reload.old.prepareTransfer", "reload.old.retirement",
    "reload.new.readTransfer", "reload.new.takeoverHooks", "reload.new.runtimeBindings",
    "reload.new.sourceInstallation", "reload.new.mainRestore",
    "cold.bindDiagnostics", "cold.bindFeatures", "cold.bindVisuals", "cold.sandboxBindRequest",
    "reload.new.bindDiagnostics", "reload.new.bindFeatures", "reload.new.bindVisuals", "reload.new.sandboxBindRequest",
    "reload.new.batterySource", "reload.new.networkSource", "reload.new.presentationSources",
    "reload.new.homePresentation", "reload.new.statusIconObserver", "reload.new.controlCenterSource",
    "reload.new.islandSource",
)

/** Same-generation only, no cross-reload pairing or inference of whole-process startup. */
internal fun lifecycleStages(lines: List<String>, sample: ModuleActivitySample): List<PerformanceLifecycleStage>? {
    val endMs = sample.summary.observedUntilElapsedMs
    if (endMs !in 1L..(Long.MAX_VALUE / 1_000_000L - 1L)) return null
    val limit = (endMs + 1L) * 1_000_000L
    val stages = linkedMapOf<String, PerformanceLifecycleStage>()
    for (line in lines.asReversed()) {
        val event = DiagProtocol.parse(line) ?: continue
        if (!event.belongsToLifecycle(sample)) continue
        val stage = parseLifecycleStage(event.fields, limit) ?: continue
        if (stage.stage !in stages) stages[stage.stage] = stage
    }
    return stages.values.sortedBy { it.startedBootNs }.takeIf { it.isNotEmpty() }
}

private fun DiagEvent.belongsToLifecycle(sample: ModuleActivitySample): Boolean =
    event == "performance.lifecycleStage" && component == "performanceLifecycle" &&
        state == "returned" && schemaVersion >= DiagProtocol.SchemaVersion &&
        fields[DiagProtocol.SESSION_ID] == sample.runtimeSessionId && fields["build"] == sample.runtimeBuild

private fun parseLifecycleStage(fields: Map<String, String>, limit: Long): PerformanceLifecycleStage? {
    val stage = fields["stage"]?.takeIf { it in knownStages } ?: return null
    val start = fields["startedBootNs"]?.toLongOrNull() ?: return null
    val duration = fields["durationNs"]?.toLongOrNull() ?: return null
    val tid = fields["linuxTid"]?.toIntOrNull() ?: return null
    if (start !in 1L..limit || duration !in 0L..(limit - start) || tid <= 0) return null
    return PerformanceLifecycleStage(stage, start, duration, tid)
}
