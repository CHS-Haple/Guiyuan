package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.xposed.network.SignalStrength
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SysUiHotReloadNetworkTest {
    @Test
    fun nativeMobileRequiresKnownSignalForEachBoundSubscription() {
        val firstOnly = StatusStateStore.Snapshot(
            mobile = mapOf(1 to StatusStateStore.MobileState(SignalStrength.Level(3))),
        )
        assertFalse(SysUiHotReload.mobileTransferReady(firstOnly, listOf(1, 4)))
        val complete = firstOnly.copy(
            mobile = firstOnly.mobile + (4 to StatusStateStore.MobileState(SignalStrength.Level(0))),
        )
        assertTrue(SysUiHotReload.mobileTransferReady(complete, listOf(1, 4)))
    }

    @Test
    fun confirmedUnavailableIsNotTheSameAsAnUnknownLevel() {
        val unavailable = StatusStateStore.Snapshot(
            mobile = mapOf(4 to StatusStateStore.MobileState(SignalStrength.Unavailable)),
        )
        assertTrue(SysUiHotReload.mobileTransferReady(unavailable, listOf(4)))
        val unknown = unavailable.copy(
            mobile = mapOf(4 to StatusStateStore.MobileState(SignalStrength.Unknown)),
        )
        assertFalse(SysUiHotReload.mobileTransferReady(unknown, listOf(4)))
    }

    @Test
    fun airplaneModeAndAbsentNativeMobileDoNotRequireAValue() {
        val empty = StatusStateStore.Snapshot()
        assertTrue(SysUiHotReload.mobileTransferReady(empty, emptyList()))
        assertTrue(
            SysUiHotReload.mobileTransferReady(
                empty.copy(airplaneMode = true), listOf(1, 4),
            ),
        )
    }

    @Test
    fun hiddenWifiNeedsNoLiveBinding() {
        assertTrue(SysUiHotReload.networkTransferReady(StatusStateStore.WifiState.Hidden, 0))
    }

    @Test
    fun unknownWifiNeedsNoLiveBinding() {
        assertTrue(SysUiHotReload.networkTransferReady(StatusStateStore.WifiState.Unknown, 0))
    }

    @Test
    fun visibleWifiNeedsLiveBindingForSeed() {
        val wifi =
            StatusStateStore.WifiState.Visible(
                iconResId = null,
                signal = SignalStrength.Level(3),
            )
        assertFalse(SysUiHotReload.networkTransferReady(wifi, 0))
        assertTrue(SysUiHotReload.networkTransferReady(wifi, 1))
    }
}
