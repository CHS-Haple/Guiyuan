package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.xposed.network.SignalStrength
import com.chaners.guiyuan.xposed.network.WifiStandardState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Native event ordering and ownership boundaries, without creating fake SystemUI views. */
class StatusStateStoreRecoveryBoundariesTest {
    @After
    fun reset() {
        StatusStateStore.restoreHotReloadState(null)
    }

    private fun startRecovery() {
        StatusStateStore.restoreHotReloadState(null)
        StatusStateStore.updateAirplaneMode(true)
        StatusStateStore.updateAirplaneMode(false)
        assertTrue(StatusStateStore.snapshot().mobileRecoveryPending)
    }

    @Test
    fun preferredSubscriptionMustHaveItsOwnFreshSignal() {
        startRecovery()
        StatusStateStore.updateMobileSignal(7, SignalStrength.Level(3))
        assertNull(StatusStateStore.completeMobileRecoveryIfReady(
            preferredSubscriptionId = 4,
            mobileTypeReady = true,
            mobileDataEnabled = true,
        ))
        assertTrue(StatusStateStore.snapshot().mobileRecoveryPending)
        StatusStateStore.updateMobileSignal(4, SignalStrength.Level(2))
        assertFalse(requireNotNull(StatusStateStore.completeMobileRecoveryIfReady(
            preferredSubscriptionId = 4,
            mobileTypeReady = true,
            mobileDataEnabled = true,
        )).mobileRecoveryPending)
    }

    @Test
    fun disabledMobileDataCanCompleteRecoveryWithoutTypeReceipt() {
        startRecovery()
        StatusStateStore.updateMobileSignal(4, SignalStrength.Level(2))
        assertFalse(requireNotNull(StatusStateStore.completeMobileRecoveryIfReady(
            preferredSubscriptionId = 4,
            mobileTypeReady = false,
            mobileDataEnabled = false,
        )).mobileRecoveryPending)
    }

    @Test
    fun unknownPreferredSubscriptionRequiresAnyFreshLevelAndType() {
        startRecovery()
        assertNull(StatusStateStore.completeMobileRecoveryIfReady(
            preferredSubscriptionId = -1,
            mobileTypeReady = true,
            mobileDataEnabled = true,
        ))
        StatusStateStore.updateMobileSignal(9, SignalStrength.Level(1))
        assertNull(StatusStateStore.completeMobileRecoveryIfReady(
            preferredSubscriptionId = -1,
            mobileTypeReady = false,
            mobileDataEnabled = true,
        ))
        assertFalse(requireNotNull(StatusStateStore.completeMobileRecoveryIfReady(
            preferredSubscriptionId = -1,
            mobileTypeReady = true,
            mobileDataEnabled = true,
        )).mobileRecoveryPending)
        val complete = StatusStateStore.snapshot()
        assertNull(StatusStateStore.completeMobileRecoveryIfReady(
            preferredSubscriptionId = -1,
            mobileTypeReady = true,
            mobileDataEnabled = true,
        ))
        assertTrue(complete === StatusStateStore.snapshot())
    }

    @Test
    fun repeatedAirplaneObservationDoesNotOverwriteRecoveryIdentity() {
        startRecovery()
        val pending = StatusStateStore.snapshot()
        assertNull(StatusStateStore.updateAirplaneMode(false))
        assertTrue(pending === StatusStateStore.snapshot())
    }

    @Test
    fun hidingWifiClearsStandardAndActivityInTheSameSnapshot() {
        StatusStateStore.restoreHotReloadState(null)
        StatusStateStore.updateWifi(StatusStateStore.WifiState.Visible(
            iconResId = 121,
            signal = SignalStrength.Level(3),
        ))
        StatusStateStore.updateWifiStandard(WifiStandardState(system = 6, raw = 6))
        StatusStateStore.updateWifiActivity(220)
        val before = StatusStateStore.snapshot()
        assertEquals(6, before.wifiStandard.system)
        assertEquals(220, before.wifiActivityResId)

        val hidden = requireNotNull(StatusStateStore.updateWifi(StatusStateStore.WifiState.Hidden))
        assertEquals(WifiStandardState(), hidden.wifiStandard)
        assertNull(hidden.wifiActivityResId)
        assertTrue(hidden.wifiActivityObserved)
        assertEquals(6, before.wifiStandard.system)
        assertNull(StatusStateStore.updateWifi(StatusStateStore.WifiState.Hidden))
        assertTrue(hidden === StatusStateStore.snapshot())
    }

    @Test
    fun invalidMobileSubscriptionCannotPublishAnAuthoritativeSignal() {
        StatusStateStore.restoreHotReloadState(null)
        val before = StatusStateStore.snapshot()
        for (invalid in listOf(-1, -2, Int.MIN_VALUE)) {
            assertNull(StatusStateStore.updateMobileSignal(invalid, SignalStrength.Level(4)))
        }
        assertTrue(before === StatusStateStore.snapshot())
        assertTrue(StatusStateStore.snapshot().mobile.isEmpty())
    }
}
