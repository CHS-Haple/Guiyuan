package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.ActivityRequest
import com.chaners.guiyuan.performance.StateReceiptCount
import com.chaners.guiyuan.xposed.network.SignalStrength
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PerformanceStateReceiptTest {
    private val token = "123e4567-e89b-42d3-a456-426614174000"
    private fun begin() = PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)

    @After
    fun reset() {
        PerformanceActivityCounters.retire()
        StatusStateStore.restoreHotReloadState(null)
    }

    @Test
    fun selectedRealStoreCallsPreservePublicationAndReturnIdentity() {
        StatusStateStore.restoreHotReloadState(null)
        val battery = StatusStateStore.BatteryState(80, false)
        val wifi = StatusStateStore.WifiState.Hidden
        PerformanceActivityCounters.observeStateReceipt(StateReceiptSource.BATTERY) { StatusStateStore.updateBattery(battery) }
        begin()
        assertNull(PerformanceActivityCounters.observeStateReceipt(StateReceiptSource.BATTERY) { StatusStateStore.updateBattery(battery) })
        val wifiPublished = PerformanceActivityCounters.observeStateReceipt(StateReceiptSource.WIFI) {
            StatusStateStore.updateWifi(wifi)
        }
        assertSame(wifiPublished, StatusStateStore.snapshot())
        assertNull(PerformanceActivityCounters.observeStateReceipt(StateReceiptSource.WIFI) { StatusStateStore.updateWifi(wifi) })
        val mobile = PerformanceActivityCounters.observeStateReceipt(StateReceiptSource.MOBILE_SIGNAL) {
            StatusStateStore.updateMobileSignal(1, SignalStrength.Level(3))
        }
        assertSame(mobile, StatusStateStore.snapshot())
        val evidence = requireNotNull(PerformanceActivityCounters.finish(token, 31000L)?.stateReceipts)
        assertEquals(StateReceiptCount(1L, 0L), evidence.battery)
        assertEquals(StateReceiptCount(2L, 1L), evidence.wifi)
        assertEquals(StateReceiptCount(1L, 1L), evidence.mobileSignal)
    }

    @Test
    fun retirementAndExceptionCannotInventCompletedCalls() {
        begin()
        runCatching {
            PerformanceActivityCounters.observeStateReceipt<Any>(StateReceiptSource.WIFI) { error("fixture") }
        }
        val failedCallEvidence = requireNotNull(PerformanceActivityCounters.finish(token, 31000L)?.stateReceipts)
        assertEquals(StateReceiptCount(0L, 0L), failedCallEvidence.wifi)
        begin()
        PerformanceActivityCounters.observeStateReceipt(StateReceiptSource.BATTERY) {
            PerformanceActivityCounters.retire()
            begin()
            Any()
        }
        val evidence = requireNotNull(PerformanceActivityCounters.finish(token, 31000L)?.stateReceipts)
        assertEquals("0,0,0,0,0,0", evidence.encode())
    }
}
