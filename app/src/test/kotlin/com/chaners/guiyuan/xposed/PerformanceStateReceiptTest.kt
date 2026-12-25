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
        PerformanceOwnedWorkCounters.observeStateReceipt(StateReceiptSource.BATTERY) { StatusStateStore.updateBattery(battery) }
        begin()
        assertNull(PerformanceOwnedWorkCounters.observeStateReceipt(StateReceiptSource.BATTERY) { StatusStateStore.updateBattery(battery) })
        val wifiPublished = PerformanceOwnedWorkCounters.observeStateReceipt(StateReceiptSource.WIFI) {
            StatusStateStore.updateWifi(wifi)
        }
        assertSame(wifiPublished, StatusStateStore.snapshot())
        assertNull(PerformanceOwnedWorkCounters.observeStateReceipt(StateReceiptSource.WIFI) { StatusStateStore.updateWifi(wifi) })
        val mobile = PerformanceOwnedWorkCounters.observeStateReceipt(StateReceiptSource.MOBILE_SIGNAL) {
            StatusStateStore.updateMobileSignal(1, SignalStrength.Level(3))
        }
        assertSame(mobile, StatusStateStore.snapshot())
        val summary = requireNotNull(PerformanceActivityCounters.finish(token, 31000L))
        val evidence = requireNotNull(summary.stateReceipts)
        val timing = requireNotNull(summary.statePathTiming)
        assertEquals(listOf(0L, 1L, 1L, 1L, 1L, 0L), timing.paths.map { it.timing.samples })
        assertEquals(StateReceiptCount(1L, 0L), evidence.battery)
        assertEquals(StateReceiptCount(2L, 1L), evidence.wifi)
        assertEquals(StateReceiptCount(1L, 1L), evidence.mobileSignal)
    }

    @Test
    fun retirementAndExceptionCannotInventCompletedCalls() {
        begin()
        runCatching {
            PerformanceOwnedWorkCounters.observeStateReceipt<Any>(StateReceiptSource.WIFI) { error("fixture") }
        }
        val failedCallEvidence = requireNotNull(PerformanceActivityCounters.finish(token, 31000L)?.stateReceipts)
        assertEquals(StateReceiptCount(0L, 0L), failedCallEvidence.wifi)
        begin()
        PerformanceOwnedWorkCounters.observeStateReceipt(StateReceiptSource.BATTERY) {
            PerformanceActivityCounters.retire()
            begin()
            Any()
        }
        val evidence = requireNotNull(PerformanceActivityCounters.finish(token, 31000L)?.stateReceipts)
        assertEquals("0,0,0,0,0,0", evidence.encode())
    }

    @Test
    fun repeatedProductionStoreCallsNeverPublishUnchangedState() {
        StatusStateStore.restoreHotReloadState(null)
        val battery = StatusStateStore.BatteryState(80, false)
        val wifi = StatusStateStore.WifiState.Hidden
        val signal = SignalStrength.Level(3)
        requireNotNull(StatusStateStore.updateBattery(battery))
        requireNotNull(StatusStateStore.updateWifi(wifi))
        requireNotNull(StatusStateStore.updateMobileSignal(1, signal))
        val initial = StatusStateStore.snapshot()
        begin()
        repeat(10_000) {
            assertNull(PerformanceOwnedWorkCounters.observeStateReceipt(StateReceiptSource.BATTERY) { StatusStateStore.updateBattery(battery) })
            assertNull(PerformanceOwnedWorkCounters.observeStateReceipt(StateReceiptSource.WIFI) { StatusStateStore.updateWifi(wifi) })
            assertNull(PerformanceOwnedWorkCounters.observeStateReceipt(StateReceiptSource.MOBILE_SIGNAL) { StatusStateStore.updateMobileSignal(1, signal) })
        }
        assertSame(initial, StatusStateStore.snapshot())
        val summary = requireNotNull(PerformanceActivityCounters.finish(token, 31000L))
        assertEquals("10000,0,10000,0,10000,0", summary.stateReceipts?.encode())
        assertEquals(listOf(0L, 10000L, 0L, 10000L, 0L, 10000L),
            summary.statePathTiming?.paths?.map { it.timing.samples })
    }

}
