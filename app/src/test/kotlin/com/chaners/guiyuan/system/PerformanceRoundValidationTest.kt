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
    fun powerChangeIsRecordedInQuickButStopsFurtherControlledStandardRounds() {
        val changed = round.copy(after = conditions.copy(plugged = 1))
        assertNull(roundValidationIssue(PerformanceMode.QUICK, changed))
        assertEquals(PerformanceInterruption.ENVIRONMENT_CHANGED, roundValidationIssue(PerformanceMode.STANDARD, changed))
        for (mode in PerformanceMode.entries) {
            assertEquals(PerformanceInterruption.ENVIRONMENT_CHANGED, roundValidationIssue(mode, round.copy(configMatched = false)))
        }
    }

    @Test
    fun naturalChangesDoNotInvalidateCompletedSampling() {
        val before = conditions.copy(thermalStatus = 1, temperatureTenths = 471, displayModeRefreshMilliHz = 60_000)
        val after = before.copy(thermalStatus = 0, temperatureTenths = 481, displayModeRefreshMilliHz = 120_000, brightness = 212)
        val changed = round.copy(before = before, after = after)
        assertEquals(false, changed.endpointConditionsMatched)
        assertEquals(true, changed.hasEnvironmentVariation)
        for (mode in PerformanceMode.entries) {
            assertNull(roundValidationIssue(mode, changed))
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
    fun missingEndpointEvidenceDoesNotInterruptCompletedSampling() {
        val unknown = round.copy(after = conditions.copy(brightness = null))
        for (mode in PerformanceMode.entries) {
            assertNull(roundValidationIssue(mode, unknown))
            assertNull(roundValidationIssue(mode, round.copy(configMatched = null)))
        }
        assertNull(unknown.endpointConditionsMatched)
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
