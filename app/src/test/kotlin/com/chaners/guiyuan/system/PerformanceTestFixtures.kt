package com.chaners.guiyuan.system

import com.chaners.guiyuan.settings.FeatureCfg
import com.chaners.guiyuan.settings.RuntimeSnapshot
import com.chaners.guiyuan.settings.VisualCfg

internal val stablePerformanceConditions = PerformanceConditions(0, 300, 0, false, 1, 100, 0, displayModeRefreshMilliHz = 120_000)
internal val stablePerformanceConfig = RuntimeSnapshot(0, 0, "General", FeatureCfg(), 0L, VisualCfg())

internal fun measuredPerformanceFixture(percent: Double) = CpuOutcome.Measured(
    CpuMeasurement(20, 10L, 60_000L, 30L, 0.1, 1L, percent, 1L, 1L, 1, 1),
)
