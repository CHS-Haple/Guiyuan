package com.chaners.guiyuan.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgreementVersionTest {
    @Test
    fun initialAndUpdatedDocumentsRequireOnlyTheirMissingReading() {
        val first = OnboardingPrefs.readingRequirements(0, 0)
        assertTrue(first.terms && first.privacy)
        assertFalse(first.canAcknowledge(false, false))
        assertFalse(first.canAcknowledge(true, false))
        assertTrue(first.canAcknowledge(true, true))

        val privacyOnly = OnboardingPrefs.readingRequirements(8, 4)
        assertFalse(privacyOnly.terms)
        assertTrue(privacyOnly.privacy)
        assertFalse(privacyOnly.canAcknowledge(false, false))
        assertTrue(privacyOnly.canAcknowledge(false, true))

        val termsOnly = OnboardingPrefs.readingRequirements(9, 3)
        assertTrue(termsOnly.terms)
        assertFalse(termsOnly.privacy)
        assertTrue(termsOnly.canAcknowledge(true, false))

        val current = OnboardingPrefs.readingRequirements(9, 4)
        assertFalse(current.terms || current.privacy)
        assertTrue(current.canAcknowledge(false, false))
    }

    @Test
    fun onlyCurrentAcknowledgmentsPass() {
        assertFalse(OnboardingPrefs.hasCurrentAgreementAck(0, 0))
        assertFalse(OnboardingPrefs.hasCurrentAgreementAck(2, 1))
        assertFalse(OnboardingPrefs.hasCurrentAgreementAck(3, 1))
        assertFalse(OnboardingPrefs.hasCurrentAgreementAck(2, 2))
        // B1700 acknowledged the privacy notice, but did not agree to it.
        assertFalse(OnboardingPrefs.hasCurrentAgreementAck(3, 2))
        assertFalse(OnboardingPrefs.hasCurrentAgreementAck(4, 1))
        assertFalse(OnboardingPrefs.hasCurrentAgreementAck(4, 2))
        assertFalse(OnboardingPrefs.hasCurrentAgreementAck(4, 3))
        assertFalse(OnboardingPrefs.hasCurrentAgreementAck(5, 3))
        assertFalse(OnboardingPrefs.hasCurrentAgreementAck(4, 4))
        assertFalse(OnboardingPrefs.hasCurrentAgreementAck(5, 4))
        assertFalse(OnboardingPrefs.hasCurrentAgreementAck(6, 4))
        assertFalse(OnboardingPrefs.hasCurrentAgreementAck(7, 4))
        assertFalse(OnboardingPrefs.hasCurrentAgreementAck(8, 4))
        assertTrue(OnboardingPrefs.hasCurrentAgreementAck(9, 4))
    }
}
