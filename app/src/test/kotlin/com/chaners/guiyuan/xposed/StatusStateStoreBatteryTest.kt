package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.xposed.battery.BatterySemanticState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class StatusStateStoreBatteryTest {
    @Test
    fun batterySnapshotRetainsNativeSemanticStateAndColor() {
        StatusStateStore.restoreHotReloadState(null)
        StatusStateStore.updateBattery(
            StatusStateStore.BatteryState(
                percent = 61,
                charging = false,
                semanticState = BatterySemanticState.PERFORMANCE,
                systemSemanticColor = 0xff3482ff.toInt(),
            ),
        )

        val restored =
            StatusStateStore.snapshot().battery
                ?: error("expected battery state")

        assertEquals(61, restored.percent)
        assertFalse(restored.charging)
        assertEquals(BatterySemanticState.PERFORMANCE, restored.semanticState)
        assertEquals(0xff3482ff.toInt(), restored.systemSemanticColor)
    }

    @Test
    fun invalidChargingIconDoesNotClearCurrentIcon() {
        StatusStateStore.restoreHotReloadState(null)
        StatusStateStore.updateBattery(
            StatusStateStore.BatteryState(
                percent = 80,
                charging = true,
                chargingIconResId = 7,
            ),
        )

        assertNull(StatusStateStore.updateBatteryChargingIcon(0))
        assertEquals(7, StatusStateStore.snapshot().battery?.chargingIconResId)
    }

    @Test
    fun equalBatterySampleDoesNotPublishAndRealChangeStillRetainsChargingIcon() {
        StatusStateStore.restoreHotReloadState(null)
        try {
            val initial = StatusStateStore.BatteryState(
                percent = 80,
                charging = true,
                chargingIconResId = 42,
            )
            StatusStateStore.updateBattery(initial)
            val steady = StatusStateStore.snapshot()
            repeat(100) {
                assertNull(StatusStateStore.updateBattery(initial.copy()))
            }
            org.junit.Assert.assertSame(steady, StatusStateStore.snapshot())

            val changed = StatusStateStore.updateBattery(
                StatusStateStore.BatteryState(percent = 81, charging = true),
            ) ?: error("expected battery update")
            assertEquals(81, changed.battery?.percent)
            assertEquals(42, changed.battery?.chargingIconResId)
        } finally {
            StatusStateStore.restoreHotReloadState(null)
        }
    }

    @Test
    fun chargingSampleWithoutIconKeepsCommittedGlyph() {
        StatusStateStore.restoreHotReloadState(null)
        StatusStateStore.updateBattery(
            StatusStateStore.BatteryState(percent = 80, charging = true, chargingIconResId = 42),
        )

        assertNull(
            StatusStateStore.updateBattery(
                StatusStateStore.BatteryState(percent = 80, charging = true),
            ),
        )
        assertEquals(42, StatusStateStore.snapshot().battery?.chargingIconResId)
    }

    @Test
    fun freshGlyphReplacesPreviousResource() {
        StatusStateStore.restoreHotReloadState(null)
        StatusStateStore.updateBattery(
            StatusStateStore.BatteryState(percent = 80, charging = true, chargingIconResId = 7),
        )
        StatusStateStore.updateBatteryChargingIcon(42)

        assertEquals(42, StatusStateStore.snapshot().battery?.chargingIconResId)
    }

    @Test
    fun freshBatterySampleReplacesCachedGlyph() {
        StatusStateStore.restoreHotReloadState(null)
        StatusStateStore.updateBattery(
            StatusStateStore.BatteryState(percent = 80, charging = true, chargingIconResId = 7),
        )
        StatusStateStore.updateBattery(
            StatusStateStore.BatteryState(percent = 80, charging = true, chargingIconResId = 42),
        )

        assertEquals(42, StatusStateStore.snapshot().battery?.chargingIconResId)
    }

    @Test
    fun chargingExitClearsGlyph() {
        StatusStateStore.restoreHotReloadState(null)
        StatusStateStore.updateBattery(
            StatusStateStore.BatteryState(percent = 80, charging = true, chargingIconResId = 42),
        )
        StatusStateStore.updateBattery(
            StatusStateStore.BatteryState(percent = 80, charging = false),
        )

        assertNull(StatusStateStore.snapshot().battery?.chargingIconResId)
    }

    @Test
    fun chargingStateRefreshKeepsLastGlyph() {
        StatusStateStore.restoreHotReloadState(null)
        StatusStateStore.updateBattery(
            StatusStateStore.BatteryState(percent = 80, charging = true, chargingIconResId = 42),
        )
        StatusStateStore.updateBattery(
            StatusStateStore.BatteryState(percent = 81, charging = true),
        )

        assertEquals(81, StatusStateStore.snapshot().battery?.percent)
        assertEquals(42, StatusStateStore.snapshot().battery?.chargingIconResId)
    }

    @Test
    fun hotReloadMergeRetainsOnlyCompatibleSavedBatteryGlyph() {
        val savedBattery = StatusStateStore.BatteryState(
            percent = 80, charging = true, chargingIconResId = 42,
        )
        val saved = StatusStateStore.Snapshot(battery = savedBattery)
        val freshBattery = StatusStateStore.BatteryState(percent = 81, charging = true)
        assertEquals(savedBattery, HotReloadSnapshotMergePolicy.merge(saved, StatusStateStore.Snapshot()).battery)
        assertEquals(
            freshBattery.copy(chargingIconResId = 42),
            HotReloadSnapshotMergePolicy.merge(saved, StatusStateStore.Snapshot(battery = freshBattery)).battery,
        )
        val replaced = freshBattery.copy(chargingIconResId = 43)
        assertEquals(
            replaced,
            HotReloadSnapshotMergePolicy.merge(saved, StatusStateStore.Snapshot(battery = replaced)).battery,
        )
        val unplugged = freshBattery.copy(charging = false)
        assertEquals(
            unplugged,
            HotReloadSnapshotMergePolicy.merge(saved, StatusStateStore.Snapshot(battery = unplugged)).battery,
        )
        assertEquals(
            freshBattery,
            HotReloadSnapshotMergePolicy.merge(
                saved.copy(battery = unplugged), StatusStateStore.Snapshot(battery = freshBattery),
            ).battery,
        )
    }

    @Test
    fun negativeChargingResourceCannotOverrideValidNativeGlyph() {
        StatusStateStore.restoreHotReloadState(null)
        StatusStateStore.updateBattery(
            StatusStateStore.BatteryState(percent = 80, charging = true, chargingIconResId = 42),
        )
        val before = StatusStateStore.snapshot()
        assertNull(StatusStateStore.updateBatteryChargingIcon(-1))
        assertNull(StatusStateStore.updateBatteryChargingIcon(Int.MIN_VALUE))
        assertEquals(42, StatusStateStore.snapshot().battery?.chargingIconResId)
        org.junit.Assert.assertSame(before, StatusStateStore.snapshot())
        StatusStateStore.restoreHotReloadState(null)
    }
}
