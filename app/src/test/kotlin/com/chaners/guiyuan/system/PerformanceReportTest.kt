package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivityPathTiming
import com.chaners.guiyuan.performance.DispatchPath
import com.chaners.guiyuan.performance.DispatchTimingEvidence
import com.chaners.guiyuan.performance.OwnedActivityEvent
import com.chaners.guiyuan.performance.OwnedActivityEvidence
import com.chaners.guiyuan.performance.OwnedWorkTiming
import com.chaners.guiyuan.performance.statePathFixture
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceReportTest {
    private val generatedAt = "2026-12-05T03:00:00+08:00"
    private val testBuild = "TEST-BUILD"

    @Test
    fun measuredReportIsDeterministicAndDoesNotClaimModuleAttribution() {
        val report = PerformanceReport.build(
            state = PerformanceState.Finished(
                plan = planPerformance(PerformanceScenario.CONTROL_CENTER, 120_000L),
                rounds = listOf(PerformanceRound(CpuOutcome.Measured(
                    CpuMeasurement(
                        pid = 2345,
                        startTicks = 4000L,
                        elapsedMs = 30100L,
                        readUncertaintyMs = 80L,
                        cpuSharePercent = 0.625,
                        processCpuMs = 1875L,
                        coreEquivalentPercent = 6.2292359,
                        rssBeforeBytes = 4194304L,
                        rssAfterBytes = 4505600L,
                        threadsBefore = 58,
                        threadsAfter = 59,
                    ),
                ))),
            ),
            generatedAt = generatedAt,
            appBuild = testBuild,
        )
        assertTrue(report.contains("installedAppBuild=TEST-BUILD"))
        assertTrue(report.contains("systemUiRuntimeBuild=unverified"))
        assertTrue(report.contains("systemUiModuleGeneration=unverified"))
        assertTrue(report.contains("scenario=CONTROL_CENTER"))
        assertTrue(report.contains("automationMode=app-guided"))
        assertTrue(report.contains("homeNavigationPolicy=false"))
        assertTrue(report.contains("preparationSeconds=3"))
        assertTrue(report.contains("protocolId=CC-APP-30-V8"))
        assertTrue(report.contains("plannedGuidedCycles=5"))
        assertTrue(report.contains("plannedGuidedCycleSeconds=6"))
        assertTrue(report.contains("protocolVersion=8"))
        assertTrue(report.contains("target=whole-SystemUI-process"))
        assertTrue(report.contains("modulePathTarget=selected-Guiyuan-owned-boundaries"))
        assertTrue(report.contains("cpuTimesAreProcessCountersNotEnergy"))
        assertFalse(report.contains("scenarioVerified="))
        assertFalse(report.contains("guidedCyclesObserved="))
        assertTrue(report.contains("allowedEnvironmentChanges=charging,powerSave"))
        assertTrue(report.contains("screenOffTimeoutMs=120000"))
        assertTrue(report.contains("allCoreCpuTimeSharePercent=0.6250"))
        assertTrue(report.contains("singleCoreEquivalentPercent=6.2292"))
        assertTrue(report.contains("rssBeforeBytes=4194304"))
        assertTrue(report.contains("processStartTicks=4000"))
        assertFalse(report.contains("status=unavailable"))
    }

    @Test
    fun unavailableReportPreservesReasonInsteadOfInventingMetrics() {
        val report = PerformanceReport.build(
            state = PerformanceState.Finished(
                plan = PerformancePlan(PerformanceScenario.IDLE_HOME, PerformanceProtocol.HOME_IDLE_60, 120_000L, PerformanceMode.QUICK),
                rounds = listOf(PerformanceRound(CpuOutcome.Unavailable(CpuFailure.PROCESS_RESTARTED))),
            ),
            generatedAt = generatedAt,
            appBuild = testBuild,
        )
        assertTrue(report.contains("requestedDurationSeconds=60"))
        assertTrue(report.contains("reason=PROCESS_RESTARTED"))
        assertTrue(report.contains("status=unavailable"))
        assertFalse(report.contains("processCpuMs=0"))
        assertFalse(report.contains("pid="))
    }

    @Test
    fun matchedModuleActivityIsReportedButNotConfusedWithCpuAttribution() {
        val sample = matchedModuleSample()
        val report = PerformanceReport.build(
            PerformanceState.Finished(
                planPerformance(PerformanceScenario.CONTROL_CENTER, 120_000L),
                listOf(PerformanceRound(CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE), ModuleActivityOutcome.Measured(sample))),
            ),
            generatedAt = generatedAt,
            appBuild = "INSTALLED-BUILD",
        )
        assertTrue(report.contains("schemaVersion=7"))
        assertTrue(report.contains("systemUiRuntimeBuild=LOADED-BUILD"))
        assertTrue(report.contains("installedAppBuild=INSTALLED-BUILD"))
        assertTrue(report.contains("systemUiModuleGeneration=LOADED-BUILD-4321-abc"))
        assertTrue(report.contains("modelEvaluations=40"))
        assertTrue(report.contains("completedDraws=11"))
        assertTrue(report.contains("modelEvaluationsPerSecond=1.3333"))
        assertTrue(report.contains("completedDrawsPerSecond=0.3667"))
        assertTrue(report.contains("modelTimingBandsV1=1,1,1,1"))
        assertTrue(report.contains("drawTimingBandsV1=unavailable"))
        assertTrue(report.contains("pathTimingBandsV1LowerBoundsNs=0,1000000,4000000,8000000"))
        assertTrue(report.contains("modelLocationSurfacesV1=HOME,CONTROL_CENTER,KEYGUARD,AOD\n"))
        assertTrue(report.contains("modelLocationFieldsV1=INITIAL,BATTERY,CENTER,NETWORK_ACTIVITY,MOBILE_SIGNAL,SUBSCRIPTION,VPN,PREVIEW,OTHER\n"))
        assertTrue(report.contains("statePathTimingOrderV1=batteryPublished,batteryNotPublished,wifiPublished,wifiNotPublished,mobilePublished,mobileNotPublished\n"))
        assertTrue(report.contains("statePathTimingFieldsV1=samples,totalNs,maxNs,band0,band1,band2,band3,peakStartOffsetNs,peakJavaThreadId\n"))
        assertTrue(report.contains("batteryPublishedTimingSamples=1\n"))
        assertTrue(report.contains("batteryNotPublishedTimingSamples=3\n"))
        assertTrue(report.contains("wifiPublishedTimingSamples=2\n"))
        assertTrue(report.contains("wifiNotPublishedTimingSamples=0\n"))
        assertTrue(report.contains("mobilePublishedTimingSamples=0\n"))
        assertTrue(report.contains("mobileNotPublishedTimingSamples=0\n"))
        assertTrue(report.contains("stateReceiptsV1=4,1,2,2,0,0"))
        assertTrue(report.contains("stateReceiptNonPublicationIsNotWastedWork=true"))
        assertTrue(report.contains("batteryNotPublishedTimingTotalNs=3000"))
        assertTrue(report.contains("batteryNotPublishedPeakStartOffsetNs=500"))
        assertTrue(report.contains("batteryNotPublishedPeakJavaThreadId=7"))
        assertTrue(report.contains("statePathPeakThreadId=java-thread-id-not-linux-tid"))
        assertTrue(report.contains("slowPath=MODEL,500,8000000,42,1500000500"))
        assertTrue(report.contains("slowPathNotRetainedCount=0"))
        assertTrue(report.contains("ccVisibilityReceipts=12"))
        assertTrue(report.contains("ccVisibleHiddenPairs=5"))
        assertTrue(report.contains("findingsScope=completed-same-generation-overlapping-windows"))
        assertTrue(report.contains("ccVisibilityPairsAreNotFullExpansionProof=true"))
        assertTrue(report.contains("moduleActivityCountsNotCpuEnergyOrFrameTime"))
    }

    @Test
    fun missingOptionalEvidenceUsesGroupMarkers() {
        val report = buildString {
            appendOwnedWorkTiming(null)
            appendOwnedActivity(null)
            appendDispatchTiming(null)
        }
        assertTrue(report.contains("ownedWorkTiming=unavailable"))
        assertTrue(report.contains("ownedActivity=unavailable"))
        assertTrue(report.contains("dispatchTiming=unavailable"))
        assertFalse(report.contains("visualConfigReadTimingSamples="))
        assertFalse(report.contains("ownedActivity.DIAG_LISTENER_REGISTERED="))
        assertFalse(report.contains("featureDispatchQueueTimingSamples="))
    }

    @Test
    fun optionalEvidencePreservesObservedZeroAndLegacyPaths() {
        val empty = ActivityPathTiming(0L, 0L, 0L, listOf(0L, 0L, 0L, 0L))
        val report = buildString {
            appendOwnedWorkTiming(OwnedWorkTiming(List(4) { empty }))
            appendOwnedActivity(OwnedActivityEvidence(List(OwnedActivityEvent.entries.size) { 0L }))
            appendDispatchTiming(DispatchTimingEvidence(List(DispatchPath.entries.size * 2) { empty }))
        }
        assertTrue(report.contains("visualConfigReadTimingSamples=0"))
        assertTrue(report.contains("homeLayoutTimingSamples=unavailable"))
        assertTrue(report.contains("ownedActivity.DIAG_LISTENER_REGISTERED=0"))
        assertTrue(report.contains("featureDispatchQueueTimingSamples=0"))
        assertFalse(report.contains("ownedWorkTiming=unavailable"))
    }

    @Test
    fun missingLifecycleEvidenceOmitsFieldDescription() {
        val report = buildString {
            appendRound(1, PerformanceRound(CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)))
        }
        assertTrue(report.contains("lifecycleStageCount=unavailable"))
        assertFalse(report.contains("lifecycleStageFields="))
    }

    private fun matchedModuleSample() = ModuleActivitySample(
        summary = com.chaners.guiyuan.performance.ActivitySummary(
            token = "123e4567-e89b-42d3-a456-426614174000",
            observedFromElapsedMs = 1500L,
            observedUntilElapsedMs = 31500L,
            modelEvaluations = 40L,
            modelChanges = 8L,
            redrawRequests = 9L,
            completedDraws = 11L,
            ccVisibility = com.chaners.guiyuan.performance.CcVisibilityEvidence(12L, 5L),
            modelTiming = com.chaners.guiyuan.performance.ActivityPathTiming(4L, 13_500_000L, 8_000_000L, listOf(1L, 1L, 1L, 1L)),
            stateReceipts = com.chaners.guiyuan.performance.StateReceiptEvidence(
                com.chaners.guiyuan.performance.StateReceiptCount(4L, 1L),
                com.chaners.guiyuan.performance.StateReceiptCount(2L, 2L),
                com.chaners.guiyuan.performance.StateReceiptCount(0L, 0L),
            ),
            statePathTiming = com.chaners.guiyuan.performance.StatePathTimingEvidence(
                listOf(1L, 3L, 2L, 0L, 0L, 0L).map(::statePathFixture),
            ),
            slowPaths = com.chaners.guiyuan.performance.SlowPathEvidence(1, 1_500_000_000L, listOf(
                com.chaners.guiyuan.performance.SlowPathEvent(com.chaners.guiyuan.performance.SlowPath.MODEL, 500L, 8_000_000L, 42),
            )),
        ),
        runtimeBuild = "LOADED-BUILD",
        runtimeSessionId = "LOADED-BUILD-4321-abc",
    )

    @Test
    fun exportedEndpointEvidenceDistinguishesUnknownAndChanged() {
        val before = PerformanceConditions(0, 300, 0, false, 1, 100, 0)
        val round = PerformanceRound(
            outcome = CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE),
            before = before,
            configMatched = true,
        )
        fun report(after: PerformanceConditions?) = PerformanceReport.build(
            PerformanceState.Finished(
                PerformancePlan(PerformanceScenario.IDLE_HOME, PerformanceProtocol.HOME_IDLE_60, 120_000L, PerformanceMode.QUICK),
                listOf(round.copy(after = after)),
            ),
            generatedAt = generatedAt,
            appBuild = testBuild,
        )
        assertTrue(report(before).contains("roundEndpointConditionsMatched=true"))
        assertTrue(report(before.copy(brightness = null)).contains("roundEndpointConditionsMatched=unknown"))
        assertTrue(report(before.copy(plugged = 1, brightness = null)).contains("roundEndpointConditionsMatched=false"))
        assertTrue(report(null).contains("roundEndpointConditionsMatched=unknown"))
    }

    @Test
    fun reportExportRequiresTerminalStateAndUsablePlan() {
        val plan = PerformancePlan(PerformanceScenario.IDLE_HOME, PerformanceProtocol.HOME_IDLE_60, 120_000L, PerformanceMode.QUICK)
        val unavailablePlan = planPerformance(PerformanceScenario.IDLE_HOME, 15_000L)
        val round = PerformanceRound(CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE))
        assertTrue(!PerformanceReport.canExport(PerformanceState.Idle(plan)))
        assertTrue(!PerformanceReport.canExport(PerformanceState.Running(plan)))
        assertTrue(!PerformanceReport.canExport(PerformanceState.Collecting(plan, 1)))
        assertTrue(!PerformanceReport.canExport(PerformanceState.Cancelled(plan)))
        assertTrue(!PerformanceReport.canExport(PerformanceState.Interrupted(plan, PerformanceInterruption.SCENE_LEFT)))
        assertTrue(PerformanceReport.canExport(PerformanceState.Cancelled(plan, listOf(round))))
        assertTrue(PerformanceReport.canExport(PerformanceState.Interrupted(plan, PerformanceInterruption.SCENE_LEFT, listOf(round))))
        assertTrue(PerformanceReport.canExport(PerformanceState.Finished(plan, listOf(round))))
        assertTrue(!PerformanceReport.canExport(PerformanceState.Finished(unavailablePlan, listOf(round))))
    }

    @Test
    fun reportPreservesTestStartDeviceAndTimestamps() {
        val context = PerformanceReportContext(
            startedAt = "test-start",
            device = RuntimeEnv("manufacturer", "market", "model", "codename", "17", 37, "OS4", "SystemUI-build", 17L),
            endedAt = "test-end",
            protocolVersion = 3,
        )
        val state = PerformanceState.Finished(
            PerformancePlan(PerformanceScenario.IDLE_HOME, PerformanceProtocol.HOME_IDLE_60, 120_000L, PerformanceMode.QUICK),
            listOf(PerformanceRound(CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE))),
        )
        val report = PerformanceReport.build(state, generatedAt, testBuild, context)
        assertTrue(report.contains("deviceSnapshotSource=test-start"))
        assertTrue(report.contains("systemUiVersion=SystemUI-build"))
        assertTrue(report.contains("testStartedAt=test-start"))
        assertTrue(report.contains("testEndedAt=test-end"))
        assertTrue(report.contains("protocolVersion=3"))
        assertTrue(report.contains("generatedAt=$generatedAt"))
        assertTrue(PerformanceReport.build(state, generatedAt, testBuild).contains("deviceSnapshotSource=unavailable"))
    }

}
