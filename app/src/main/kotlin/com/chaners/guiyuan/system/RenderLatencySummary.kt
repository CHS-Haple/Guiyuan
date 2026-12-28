package com.chaners.guiyuan.system

// Aggregate already captured, current-generation latency samples on the app side.
// No new SystemUI instrumentation, clocks, callbacks, or log collection.
internal object RenderLatencySummary {
    private const val LIMIT = 1024
    private val stages = listOf(
        "sourceToStateUs", "sourceToPresentationUs", "stateToPresentationUs",
        "stateToModelUs", "presentationToModelUs", "modelToDrawUs", "sourceToDrawUs",
    )

    fun reportLines(snapshot: DiagSnapshot): List<String> = buildList {
        add("measurement=elapsed-latency-not-cpu-time")
        add("sampling=latest-visible-change-only")
        add("maxUniqueTraces=$LIMIT")
        val session = snapshot.runtimeEvents.sessionId
        if (session == null || snapshot.log.liveSystemUiPids.size != 1 || !snapshot.log.result.isSuccess) {
            add("status=unavailable")
            add("reason=current-systemui-generation-unverified")
        } else {
            val samples = latestSamples(snapshot, session)
            add("status=" + if (samples.isEmpty()) "not-observed" else "observed")
            add("sessionId=$session")
            add("uniqueTraces=" + samples.size)
            add("sampleLimitReached=" + (samples.size == LIMIT))
            add("logTruncated=" + snapshot.log.result.truncated)
            if (samples.isNotEmpty()) {
                for (stage in stages) add(stageLine(stage, samples))
            }
        }
    }

    private fun latestSamples(snapshot: DiagSnapshot, session: String): List<LogEntry> {
        val seen = HashSet<Long>()
        val samples = ArrayList<LogEntry>()
        for (entry in snapshot.entries.asReversed()) {
            val nativeHost = entry.hostPkg == "com.android.systemui" &&
                entry.modulePkg == "com.chaners.guiyuan"
            val fallback = snapshot.log.source == DiagLogReader.Source.LogcatFallback &&
                entry.framework == "logcat" && entry.tag == "CombinedStatus"
            if (!entry.structured || (!nativeHost && !fallback) ||
                entry.pid !in snapshot.log.liveSystemUiPids || entry.fields[DiagProtocol.SESSION_ID] != session ||
                entry.event != "pipeline.latency" || entry.component != "renderLatency" ||
                entry.fields["sampling"] != "latest-visible-change-only"
            ) continue
            val id = entry.fields["traceId"]?.toLongOrNull() ?: continue
            if (id <= 0 || !seen.add(id)) continue
            samples.add(entry)
            if (samples.size == LIMIT) break
        }
        return samples
    }

    private fun stageLine(stage: String, samples: List<LogEntry>): String {
        val values = samples.mapNotNull { it.fields[stage]?.toLongOrNull() }
        val valid = values.filter { it >= 0L }.sorted()
        val missing = samples.size - values.size
        val negative = values.size - valid.size
        val counts = "$stage n=${valid.size} missingOrMalformed=$missing negative=$negative"
        if (valid.isEmpty()) return counts
        // Nearest-rank empirical quantiles; do not interpolate sparse observations.
        fun percentile(p: Int): Long = valid[(valid.size * p + 99) / 100 - 1]
        return counts + " p50=${percentile(50)} p95=${percentile(95)}" +
            " p99=${percentile(99)} max=${valid.last()}"
    }
}
