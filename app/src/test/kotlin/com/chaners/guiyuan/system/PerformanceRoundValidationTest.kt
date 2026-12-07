package com.chaners.guiyuan.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceRoundValidationTest {
    private val conditions = PerformanceConditions(0, 300, 0, false, 1, 100, 0)
    private val round = PerformanceRound(
        outcome = CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE),
        before = conditions,
        after = conditions,
        configMatched = true,
    )

    @Test
    fun knownChangeRejectsQuickAndStandard() {
        val changed = round.copy(after = conditions.copy(plugged = 1))
        for (mode in PerformanceMode.entries) {
            assertEquals(PerformanceInterruption.ENVIRONMENT_CHANGED, roundValidationIssue(mode, changed))
            assertEquals(PerformanceInterruption.ENVIRONMENT_CHANGED, roundValidationIssue(mode, round.copy(configMatched = false)))
        }
    }

    @Test
    fun exploratoryQuickAcceptsKnownEndpointChangesWithoutChangingControlledPolicy() {
        val changed = round.copy(after = conditions.copy(plugged = 1), configMatched = false)
        assertNull(roundValidationIssue(PerformanceMode.QUICK, changed, allowEnvironmentChanges = true))
        assertEquals(PerformanceInterruption.ENVIRONMENT_CHANGED, roundValidationIssue(PerformanceMode.QUICK, changed))
        assertEquals(PerformanceInterruption.ENVIRONMENT_CHANGED,
            roundValidationIssue(PerformanceMode.STANDARD, changed, allowEnvironmentChanges = true))
    }

    @Test
    fun missingEvidenceBlocksOnlyStandardAggregation() {
        val unknown = round.copy(after = conditions.copy(brightness = null))
        assertNull(roundValidationIssue(PerformanceMode.QUICK, unknown))
        assertEquals(PerformanceInterruption.ENVIRONMENT_UNAVAILABLE, roundValidationIssue(PerformanceMode.STANDARD, unknown))
        assertEquals(PerformanceInterruption.ENVIRONMENT_UNAVAILABLE, roundValidationIssue(PerformanceMode.STANDARD, round.copy(configMatched = null)))
        assertNull(roundValidationIssue(PerformanceMode.STANDARD, round))
    }

    @Test
    fun endpointEvidenceDistinguishesChangesFromMissingFields() {
        assertEquals(true, round.endpointConditionsMatched)
        assertEquals(false, round.copy(after = conditions.copy(plugged = 1)).endpointConditionsMatched)
        assertNull(round.copy(after = conditions.copy(brightness = null)).endpointConditionsMatched)
        assertNull(round.copy(after = null).endpointConditionsMatched)
        assertEquals(false, round.copy(after = conditions.copy(plugged = 1, brightness = null)).endpointConditionsMatched)
    }
}
