package com.chaners.guiyuan.xposed

import android.os.Bundle
import com.chaners.guiyuan.xposed.StatusStateStore.BatteryState
import com.chaners.guiyuan.xposed.StatusStateStore.MobileState
import com.chaners.guiyuan.xposed.StatusStateStore.Snapshot
import com.chaners.guiyuan.xposed.StatusStateStore.WifiState
import com.chaners.guiyuan.xposed.battery.BatterySemanticState
import com.chaners.guiyuan.xposed.network.SignalStrength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val BATTERY_CHARGING_RESOURCE_KEY = "batteryChargingIconResId"

/** Actual Android Bundle transfer without constructing SystemUI views. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class HotReloadBundleCodecTest {
    @Test
    fun v10BundleRoundTripRetainsIndependentNativeReceipts() {
        val snapshot = Snapshot(
            battery = BatteryState(
                percent = 41,
                charging = true,
                semanticState = BatterySemanticState.PERFORMANCE,
                systemSemanticColor = 0xff123456.toInt(),
                chargingIconResId = 314,
                lowSystemColor = 0xffaabbcc.toInt(),
            ),
            wifi = WifiState.Visible(120, SignalStrength.Level(3), internetValidated = false),
            wifiActivityResId = 212,
            mobile = mapOf(9 to MobileState(SignalStrength.Unavailable), 1 to MobileState(SignalStrength.Level(4))),
            mobileActivityResIds = mapOf(1 to 210, 9 to 290),
            mobileActivityShownIds = setOf(1),
            mobileActivityVisibilityObservedIds = setOf(1, 9),
            airplaneMode = false,
            mobileRecoveryPending = true,
        )
        val restored = HotReloadSnapshotCodec.restore(HotReloadSnapshotCodec.export(snapshot))
        assertEquals(snapshot.battery, restored.battery)
        assertEquals(snapshot.wifi, restored.wifi)
        assertEquals(snapshot.wifiActivityResId, restored.wifiActivityResId)
        assertEquals(snapshot.mobile.toSortedMap(), restored.mobile)
        assertEquals(snapshot.mobileActivityResIds, restored.mobileActivityResIds)
        assertEquals(snapshot.mobileActivityShownIds, restored.mobileActivityShownIds)
        assertEquals(snapshot.mobileActivityVisibilityObservedIds, restored.mobileActivityVisibilityObservedIds)
        assertEquals(snapshot.airplaneMode, restored.airplaneMode)
        assertTrue(restored.mobileRecoveryPending)
    }

    @Test
    fun wifiWirePreservesUnknownHiddenAndNullConnectivity() {
        val empty = HotReloadSnapshotCodec.restore(HotReloadSnapshotCodec.export(Snapshot()))
        assertEquals(WifiState.Unknown, empty.wifi)
        assertNull(empty.battery)
        assertNull(empty.airplaneMode)
        assertFalse(empty.mobileRecoveryPending)

        val hidden = HotReloadSnapshotCodec.restore(HotReloadSnapshotCodec.export(Snapshot(wifi = WifiState.Hidden)))
        assertEquals(WifiState.Hidden, hidden.wifi)
        val uncertain = WifiState.Visible(null, SignalStrength.Unknown, internetValidated = null)
        val restored = HotReloadSnapshotCodec.restore(HotReloadSnapshotCodec.export(Snapshot(wifi = uncertain)))
        assertEquals(uncertain, restored.wifi)
    }

    @Test
    fun corruptedMobileAndWifiWireCannotInventNativeSignalStrength() {
        val bundle = Bundle().apply {
            putInt("wifiKind", 2)
            putInt("wifiSignal", 900)
            putInt("wifiInternet", 15)
            putIntArray("mobile", intArrayOf(-1, 0, 4, 0, 0, 3, 0, 99, 0, 0, 5, 0, 2, 0, 0))
        }
        val restored = HotReloadSnapshotCodec.restore(bundle)
        assertEquals(WifiState.Visible(null, SignalStrength.Unknown, internetValidated = null), restored.wifi)
        assertFalse(-1 in restored.mobile)
        assertEquals(SignalStrength.Unknown, restored.mobile[3]?.signal)
        assertEquals(SignalStrength.Level(2), restored.mobile[5]?.signal)
    }

    @Test
    fun onlyObservedNativeVisibilityMayRestoreShownActivity() {
        val bundle = Bundle().apply {
            putIntArray("mobileActivityResIds", intArrayOf(-1, 210, 1, 0, 2, 220, 3, 230, 4))
            putIntArray("mobileActivityShownIds", intArrayOf(-1, 1, 2, 3))
            putIntArray("mobileActivityVisibilityObservedIds", intArrayOf(-2, 1, 3))
        }
        val restored = HotReloadSnapshotCodec.restore(bundle)
        assertEquals(mapOf(2 to 220, 3 to 230), restored.mobileActivityResIds)
        assertEquals(setOf(1, 3), restored.mobileActivityShownIds)
        assertEquals(setOf(1, 3), restored.mobileActivityVisibilityObservedIds)
    }

    @Test
    fun invalidBatterySemanticDoesNotForgeAPlatformSemanticColor() {
        val bundle = Bundle().apply {
            putBoolean("batteryPresent", true)
            putInt("batteryPercent", 17)
            putString("batterySemantic", "unrecognized")
            putInt(BATTERY_CHARGING_RESOURCE_KEY, 0)
            putInt("batteryLowSystemColor", 0)
        }
        val battery = requireNotNull(HotReloadSnapshotCodec.restore(bundle).battery)
        assertEquals(17, battery.percent)
        assertNull(battery.semanticState)
        assertNull(battery.systemSemanticColor)
        assertNull(battery.chargingIconResId)
        assertEquals(0, battery.lowSystemColor)
    }

    @Test
    fun invalidTransferredNativeResourceIdsDoNotBecomeDrawableReferences() {
        val invalid = Bundle().apply {
            putBoolean("batteryPresent", true)
            putInt("batteryPercent", 70)
            putBoolean("batteryCharging", true)
            putInt(BATTERY_CHARGING_RESOURCE_KEY, -10)
            putInt("wifiKind", 2)
            putInt("wifiResId", -12)
            putInt("wifiSignal", 2)
        }
        val restored = HotReloadSnapshotCodec.restore(invalid)
        assertNull(restored.battery?.chargingIconResId)
        assertEquals(WifiState.Visible(null, SignalStrength.Level(2), null), restored.wifi)

        invalid.putInt(BATTERY_CHARGING_RESOURCE_KEY, 120)
        invalid.putInt("wifiResId", 220)
        val accepted = HotReloadSnapshotCodec.restore(invalid)
        assertEquals(120, accepted.battery?.chargingIconResId)
        assertEquals(WifiState.Visible(220, SignalStrength.Level(2), null), accepted.wifi)
    }
}
