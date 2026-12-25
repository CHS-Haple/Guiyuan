package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.xposed.network.SignalStrength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** Operation-count regression on the actual state writer, not a device CPU benchmark. */
class StatusStateStoreWorkloadTest {
    @Test
    fun repeatedUnchangedNativeReceiptsDoNotPublishNewSnapshots() {
        StatusStateStore.restoreHotReloadState(null)
        try {
            val battery = StatusStateStore.BatteryState(80, true, chargingIconResId = 42)
            val signal = SignalStrength.Level(3)
            val wifi = StatusStateStore.WifiState.Visible(100, signal)
            assertNull(StatusStateStore.updateMobileSignal(99, SignalStrength.Unknown))
            StatusStateStore.updateBattery(battery)
            StatusStateStore.updateMobileSignal(1, signal)
            StatusStateStore.updateWifi(wifi)
            StatusStateStore.updateWifiActivity(120)
            StatusStateStore.updateMobileActivityResource(1, 220, true)
            val steady = StatusStateStore.snapshot()
            var published = 0
            repeat(10_000) {
                if (StatusStateStore.updateBattery(battery) != null) published++
                if (StatusStateStore.updateBatteryChargingIcon(42) != null) published++
                if (StatusStateStore.updateMobileSignal(1, signal) != null) published++
                if (StatusStateStore.updateWifi(wifi) != null) published++
                if (StatusStateStore.updateWifiActivity(120) != null) published++
                if (StatusStateStore.updateMobileActivityResource(1, 220, true) != null) published++
            }
            assertEquals(0, published)
            assertSame(steady, StatusStateStore.snapshot())
            assertEquals(43, StatusStateStore.updateBatteryChargingIcon(43)?.battery?.chargingIconResId)
            assertEquals(SignalStrength.Level(4), StatusStateStore.updateMobileSignal(1, SignalStrength.Level(4))?.mobile?.get(1)?.signal)
            assertEquals(42, steady.battery?.chargingIconResId)
            assertEquals(signal, steady.mobile[1]?.signal)
        } finally {
            StatusStateStore.restoreHotReloadState(null)
        }
    }
}
