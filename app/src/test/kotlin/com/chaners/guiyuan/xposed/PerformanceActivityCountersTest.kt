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

class PerformanceActivityCountersTest {
    private val token = "123e4567-e89b-42d3-a456-426614174000"

    @After
    fun reset() {
        PerformanceActivityCounters.retire()
    }

    @Test
    fun recordsOnlyInsideExplicitSession() {
        PerformanceRenderCounters.measureModel { Unit }
        PerformanceRenderCounters.redrawRequested()
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        repeat(4) { PerformanceRenderCounters.measureModel { Unit } }
        repeat(2) { PerformanceRenderCounters.modelChanged(ModelSurface.HOME, null, null, preview = false) }
        repeat(3) { PerformanceRenderCounters.redrawRequested() }
        PerformanceRenderCounters.measureDraw { Unit }
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 31000L))
        assertEquals(1200L, result.observedFromElapsedMs)
        assertEquals(31000L, result.observedUntilElapsedMs)
        assertEquals(4L, result.modelEvaluations)
        assertEquals(2L, result.modelChanges)
        assertEquals(3L, result.redrawRequests)
        assertEquals(1L, result.completedDraws)
        assertEquals(4L, result.modelTiming?.samples)
        assertEquals(1L, result.drawTiming?.samples)
        PerformanceRenderCounters.measureModel { Unit }
        assertNull(PerformanceActivityCounters.finish(token, 32000L))
    }

    @Test
    fun mismatchedTokenCannotCloseCurrentSession() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1500L)
        PerformanceRenderCounters.measureModel { Unit }
        assertNull(PerformanceActivityCounters.finish("other", 31000L))
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 31000L))
        assertEquals(1L, result.modelEvaluations)
    }

    @Test
    fun wakingLateAfterSleepDiscardsExpiredCounters() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        PerformanceRenderCounters.measureModel { Unit }
        assertNull(PerformanceActivityCounters.finish(token, 34_000L))
        assertNull(PerformanceActivityCounters.finish(token, 34_100L))
    }

    @Test
    fun generationRetirementDiscardsCountersWithoutPublishing() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1500L)
        PerformanceRenderCounters.measureModel { Unit }
        PerformanceActivityCounters.retire()
        assertNull(PerformanceActivityCounters.finish(token, 31000L))
    }

    @Test
    fun completionGraceDoesNotAcceptAnExpiredStart() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 31000L)
        PerformanceRenderCounters.measureModel { Unit }
        assertNull(PerformanceActivityCounters.finish(token, 32000L))
    }

    @Test
    fun manualRenewalPreservesCountersAndExplicitFinishClosesExposure() {
        val initial = requireNotNull(ActivityRequest.startManual(token, 10_000L))
        PerformanceActivityCounters.begin(initial, 10_100L)
        PerformanceRenderCounters.measureModel { Unit }
        val renewed = requireNotNull(initial.renew(40_000L))
        org.junit.Assert.assertTrue(PerformanceActivityCounters.advance(renewed, 40_100L))
        PerformanceRenderCounters.measureModel { Unit }
        val end = requireNotNull(renewed.requestFinish(65_000L))
        org.junit.Assert.assertTrue(PerformanceActivityCounters.advance(end, 65_100L))
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 65_100L))
        assertEquals(2L, result.modelEvaluations)
        assertEquals(10_100L, result.observedFromElapsedMs)
        assertEquals(65_100L, result.observedUntilElapsedMs)
        assertNull(PerformanceActivityCounters.finish(token, 65_200L))
    }
}

class PerformanceActivityRenderEvidenceTest {
    private val token = "123e4567-e89b-42d3-a456-426614174000"

    @After
    fun reset() {
        PerformanceActivityCounters.retire()
    }

    @Test
    fun modelChangesIdentifySceneAndDifferingFieldsWithoutNewListeners() {
        val original = RenderModel(
            batteryPercent = 70, charging = false, centerIndicator = CenterIndicator.Empty,
            mobileLevel = 3, effectiveDataSubscriptionId = 1,
        )
        val updated = original.copy(batteryPercent = 69, networkActivityResId = 100)
        PerformanceRenderCounters.modelChanged(ModelSurface.HOME, original, updated, preview = false)
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        PerformanceRenderCounters.modelChanged(ModelSurface.HOME, original, updated, preview = false)
        PerformanceRenderCounters.modelChanged(ModelSurface.AOD, original, original.copy(vpnVisible = true), preview = false)
        PerformanceRenderCounters.modelChanged(ModelSurface.KEYGUARD, null, original, preview = false)
        PerformanceRenderCounters.modelChanged(ModelSurface.CONTROL_CENTER, original, updated, preview = false)
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 31000L))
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
        PerformanceActivityCounters.ccVisibilityReceived(true)
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        listOf(false, false, true, true, false, false, true).forEach(PerformanceActivityCounters::ccVisibilityReceived)
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 31000L))
        assertEquals(7L, result.ccVisibility?.receipts)
        assertEquals(1L, result.ccVisibility?.visibleHiddenPairs)
    }

    @Test
    fun noVisibilityCallbackIsUnavailableNotZeroPairs() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        assertNull(requireNotNull(PerformanceActivityCounters.finish(token, 31000L)).ccVisibility)
    }

    @Test
    fun visibilityEvidenceDoesNotLeakAcrossSessions() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        PerformanceActivityCounters.ccVisibilityReceived(true)
        PerformanceActivityCounters.retire()
        PerformanceActivityCounters.begin(ActivityRequest(token, 32000L, 62000L), 32100L)
        PerformanceActivityCounters.ccVisibilityReceived(false)
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 62000L))
        assertEquals(1L, result.ccVisibility?.receipts)
        assertEquals(0L, result.ccVisibility?.visibleHiddenPairs)
    }

    @Test
    fun redrawSourcesSeparateDirectAndSuppressedRequests() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        PerformanceRenderCounters.redrawRequested(RedrawOrigin.MODEL)
        PerformanceRenderCounters.redrawRequested(RedrawOrigin.TINT)
        PerformanceRenderCounters.redrawRequested(RedrawOrigin.VISUAL)
        PerformanceRenderCounters.redrawRequested(RedrawOrigin.VIEWPORT)
        PerformanceRenderCounters.directTransitionInvalidation()
        PerformanceRenderCounters.visibilityRedraw(true)
        repeat(4) { PerformanceRenderCounters.visibilityRedraw(false) }
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 31000L))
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
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        PerformanceActivityCounters.ccFractionReceived(0.99f) // no visible start
        PerformanceActivityCounters.ccVisibilityReceived(true)
        PerformanceActivityCounters.ccFractionReceived(0.5f)
        PerformanceActivityCounters.ccFractionReceived(0.99f)
        PerformanceActivityCounters.ccVisibilityReceived(false) // missing zero: not full range
        PerformanceActivityCounters.ccVisibilityReceived(true)
        PerformanceActivityCounters.ccFractionReceived(Float.NaN)
        PerformanceActivityCounters.ccFractionReceived(0.99f)
        PerformanceActivityCounters.ccFractionReceived(0.01f)
        PerformanceActivityCounters.ccVisibilityReceived(false)
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 31000L))
        assertEquals(2L, result.ccVisibility?.visibleHiddenPairs)
        assertEquals(5L, result.ccExpansionEvidence?.fractionReceipts)
        assertEquals(1L, result.ccExpansionEvidence?.fullRangeVisibleHiddenPairs)
    }

    @Test
    fun missingNativeFractionIsUnavailableNotZeroFullRange() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        PerformanceActivityCounters.ccVisibilityReceived(true)
        PerformanceActivityCounters.ccVisibilityReceived(false)
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 31000L))
        assertNull(result.ccExpansionEvidence)
        assertNotNull(result.ccVisibility)
    }
}
