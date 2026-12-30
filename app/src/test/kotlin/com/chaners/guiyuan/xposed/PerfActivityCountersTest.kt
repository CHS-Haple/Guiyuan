package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.ActivityRequest
import com.chaners.guiyuan.performance.ModelSurface
import com.chaners.guiyuan.performance.ModelField
import com.chaners.guiyuan.xposed.network.CenterIndicator
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class PerfActivityCountersTest {
    private val token = "123e4567-e89b-42d3-a456-426614174000"

    @After
    fun reset() {
        PerfActivityCounters.retire()
    }

    @Test
    fun recordsOnlyInsideExplicitSession() {
        PerfRenderCounters.measureModel { Unit }
        PerfRenderCounters.redrawRequested()
        PerfActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        repeat(4) { PerfRenderCounters.measureModel { Unit } }
        repeat(2) { PerfRenderCounters.modelChanged(ModelSurface.HOME, null, null, preview = false) }
        repeat(3) { PerfRenderCounters.redrawRequested() }
        PerfRenderCounters.measureDraw { Unit }
        val result = requireNotNull(PerfActivityCounters.finish(token, 31000L))
        assertEquals(1200L, result.observedFromElapsedMs)
        assertEquals(31000L, result.observedUntilElapsedMs)
        assertEquals(4L, result.modelEvaluations)
        assertEquals(2L, result.modelChanges)
        assertEquals(3L, result.redrawRequests)
        assertEquals(1L, result.completedDraws)
        assertEquals(4L, result.modelTiming?.samples)
        assertEquals(1L, result.drawTiming?.samples)
        PerfRenderCounters.measureModel { Unit }
        assertNull(PerfActivityCounters.finish(token, 32000L))
    }

    @Test
    fun mismatchedTokenCannotCloseCurrentSession() {
        PerfActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1500L)
        PerfRenderCounters.measureModel { Unit }
        assertNull(PerfActivityCounters.finish("other", 31000L))
        val result = requireNotNull(PerfActivityCounters.finish(token, 31000L))
        assertEquals(1L, result.modelEvaluations)
    }

    @Test
    fun wakingLateAfterSleepDiscardsExpiredCounters() {
        PerfActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        PerfRenderCounters.measureModel { Unit }
        assertNull(PerfActivityCounters.finish(token, 34_000L))
        assertNull(PerfActivityCounters.finish(token, 34_100L))
    }

    @Test
    fun generationRetirementDiscardsCountersWithoutPublishing() {
        PerfActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1500L)
        PerfRenderCounters.measureModel { Unit }
        PerfActivityCounters.retire()
        assertNull(PerfActivityCounters.finish(token, 31000L))
    }

    @Test
    fun completionGraceDoesNotAcceptAnExpiredStart() {
        PerfActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 31000L)
        PerfRenderCounters.measureModel { Unit }
        assertNull(PerfActivityCounters.finish(token, 32000L))
    }

    @Test
    fun manualRenewalPreservesCountersAndExplicitFinishClosesExposure() {
        val initial = requireNotNull(ActivityRequest.startManual(token, 10_000L))
        PerfActivityCounters.begin(initial, 10_100L)
        PerfRenderCounters.measureModel { Unit }
        val renewed = requireNotNull(initial.renew(40_000L))
        org.junit.Assert.assertTrue(PerfActivityCounters.advance(renewed, 40_100L))
        PerfRenderCounters.measureModel { Unit }
        val end = requireNotNull(renewed.requestFinish(65_000L))
        org.junit.Assert.assertTrue(PerfActivityCounters.advance(end, 65_100L))
        val result = requireNotNull(PerfActivityCounters.finish(token, 65_100L))
        assertEquals(2L, result.modelEvaluations)
        assertEquals(10_100L, result.observedFromElapsedMs)
        assertEquals(65_100L, result.observedUntilElapsedMs)
        assertNull(PerfActivityCounters.finish(token, 65_200L))
    }
}

class PerformanceActivityRenderEvidenceTest {
    private val token = "123e4567-e89b-42d3-a456-426614174000"

    @After
    fun reset() {
        PerfActivityCounters.retire()
    }

    @Test
    fun modelChangesIdentifySceneAndDifferingFieldsWithoutNewListeners() {
        val original = RenderModel(
            batteryPercent = 70, charging = false, centerIndicator = CenterIndicator.Empty,
            mobileLevel = 3, effectiveDataSubscriptionId = 1,
        )
        val updated = original.copy(batteryPercent = 69, networkActivityResId = 100)
        PerfRenderCounters.modelChanged(ModelSurface.HOME, original, updated, preview = false)
        PerfActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        PerfRenderCounters.modelChanged(ModelSurface.HOME, original, updated, preview = false)
        PerfRenderCounters.modelChanged(ModelSurface.AOD, original, original.copy(vpnVisible = true), preview = false)
        PerfRenderCounters.modelChanged(ModelSurface.KEYGUARD, null, original, preview = false)
        PerfRenderCounters.modelChanged(ModelSurface.CONTROL_CENTER, original, updated, preview = false)
        val result = requireNotNull(PerfActivityCounters.finish(token, 31000L))
        val location = requireNotNull(result.modelLocations)
        assertEquals(4L, result.modelChanges)
        assertEquals(1L, location.surfaceCount(ModelSurface.HOME))
        assertEquals(1L, location.surfaceCount(ModelSurface.AOD))
        assertEquals(1L, location.surfaceCount(ModelSurface.CONTROL_CENTER))
        assertEquals(1L, location.surfaceCount(ModelSurface.KEYGUARD))
        assertEquals(1L, location.fieldCount(ModelSurface.HOME, ModelField.BATTERY))
        assertEquals(1L, location.fieldCount(ModelSurface.HOME, ModelField.NETWORK_ACTIVITY))
        assertEquals(1L, location.fieldCount(ModelSurface.AOD, ModelField.VPN))
        assertEquals(1L, location.fieldCount(ModelSurface.KEYGUARD, ModelField.INITIAL))
    }

    @Test
    fun visibilityPairsIgnoreDuplicateAndUnmatchedCallbacks() {
        PerfActivityCounters.ccVisibilityReceived(true)
        PerfActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        listOf(false, false, true, true, false, false, true).forEach(PerfActivityCounters::ccVisibilityReceived)
        val result = requireNotNull(PerfActivityCounters.finish(token, 31000L))
        assertEquals(7L, result.ccVisibility?.receipts)
        assertEquals(1L, result.ccVisibility?.visibleHiddenPairs)
    }

    @Test
    fun noVisibilityCallbackIsUnavailableNotZeroPairs() {
        PerfActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        assertNull(requireNotNull(PerfActivityCounters.finish(token, 31000L)).ccVisibility)
    }

    @Test
    fun visibilityEvidenceDoesNotLeakAcrossSessions() {
        PerfActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        PerfActivityCounters.ccVisibilityReceived(true)
        PerfActivityCounters.retire()
        PerfActivityCounters.begin(ActivityRequest(token, 32000L, 62000L), 32100L)
        PerfActivityCounters.ccVisibilityReceived(false)
        val result = requireNotNull(PerfActivityCounters.finish(token, 62000L))
        assertEquals(1L, result.ccVisibility?.receipts)
        assertEquals(0L, result.ccVisibility?.visibleHiddenPairs)
    }

    @Test
    fun redrawSourcesSeparateDirectAndSuppressedRequests() {
        PerfActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        PerfRenderCounters.redrawRequested(RedrawOrigin.MODEL)
        PerfRenderCounters.redrawRequested(RedrawOrigin.TINT)
        PerfRenderCounters.redrawRequested(RedrawOrigin.VISUAL)
        PerfRenderCounters.redrawRequested(RedrawOrigin.VIEWPORT)
        PerfRenderCounters.directTransitionInvalidation()
        PerfRenderCounters.visibilityRedraw(true)
        repeat(4) { PerfRenderCounters.visibilityRedraw(false) }
        val result = requireNotNull(PerfActivityCounters.finish(token, 31000L))
        assertEquals(4L, result.redrawRequests)
        val evidence = requireNotNull(result.redrawEvidence)
        assertEquals(1L, evidence.model)
        assertEquals(1L, evidence.tint)
        assertEquals(1L, evidence.visual)
        assertEquals(1L, evidence.viewport)
        assertEquals(1L, evidence.nativeTransition)
        assertEquals(1L, evidence.visibilityRevealed)
        assertEquals(4L, evidence.redundantVisible)
    }

    @Test
    fun nativeFractionPairNeedsFullThenReturnZeroThenNativeHidden() {
        PerfActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        PerfActivityCounters.ccFractionReceived(0.99f) // no visible start
        PerfActivityCounters.ccVisibilityReceived(true)
        PerfActivityCounters.ccFractionReceived(0.5f)
        PerfActivityCounters.ccFractionReceived(0.99f)
        PerfActivityCounters.ccVisibilityReceived(false) // missing zero: not full range
        PerfActivityCounters.ccVisibilityReceived(true)
        PerfActivityCounters.ccFractionReceived(Float.NaN)
        PerfActivityCounters.ccFractionReceived(0.99f)
        PerfActivityCounters.ccFractionReceived(0.01f)
        PerfActivityCounters.ccVisibilityReceived(false)
        val result = requireNotNull(PerfActivityCounters.finish(token, 31000L))
        assertEquals(2L, result.ccVisibility?.visibleHiddenPairs)
        assertEquals(5L, result.ccExpansionEvidence?.fractionReceipts)
        assertEquals(1L, result.ccExpansionEvidence?.fullRangeVisibleHiddenPairs)
    }

    @Test
    fun missingNativeFractionIsUnavailableNotZeroFullRange() {
        PerfActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        PerfActivityCounters.ccVisibilityReceived(true)
        PerfActivityCounters.ccVisibilityReceived(false)
        val result = requireNotNull(PerfActivityCounters.finish(token, 31000L))
        assertNull(result.ccExpansionEvidence)
        assertNotNull(result.ccVisibility)
    }
}
