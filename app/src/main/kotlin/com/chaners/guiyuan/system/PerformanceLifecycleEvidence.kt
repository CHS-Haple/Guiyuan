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
)

/** Same-generation only, no cross-reload pairing or inference of whole-process startup. */
internal fun lifecycleStages(lines: List<String>, sample: ModuleActivitySample): List<PerformanceLifecycleStage>? {
    val endMs = sample.summary.observedUntilElapsedMs
    if (endMs !in 1L..(Long.MAX_VALUE / 1_000_000L - 1L)) return null
    val limit = (endMs + 1L) * 1_000_000L
    val stages = linkedMapOf<String, PerformanceLifecycleStage>()
    for (line in lines.asReversed()) {
        val event = DiagProtocol.parse(line) ?: continue
        if (event.event != "performance.lifecycleStage" || event.component != "performanceLifecycle" ||
            event.state != "returned" || event.schemaVersion < DiagProtocol.SchemaVersion ||
            event.fields["sessionId"] != sample.runtimeSessionId || event.fields["build"] != sample.runtimeBuild) continue
        val stage = event.fields["stage"]?.takeIf { it in knownStages } ?: continue
        if (stage in stages) continue
        val start = event.fields["startedBootNs"]?.toLongOrNull() ?: continue
        val duration = event.fields["durationNs"]?.toLongOrNull() ?: continue
        val tid = event.fields["linuxTid"]?.toIntOrNull() ?: continue
        if (start !in 1L..limit || duration !in 0L..(limit - start) || tid <= 0) continue
        stages[stage] = PerformanceLifecycleStage(stage, start, duration, tid)
    }
    return stages.values.sortedBy { it.startedBootNs }.takeIf { it.isNotEmpty() }
}
