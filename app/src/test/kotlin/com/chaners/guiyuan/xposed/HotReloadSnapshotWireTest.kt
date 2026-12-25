package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.xposed.network.SignalStrength
import org.junit.Assert.assertEquals
import org.junit.Test

/** V10 signal wire values must never fabricate an observed native level. */
class HotReloadSnapshotWireTest {
    @Test
    fun recognizedNativeSignalWireValuesRemainUnchanged() {
        assertEquals(SignalStrength.Unknown, HotReloadSnapshotCodec.decodeSignal(-2))
        assertEquals(SignalStrength.Unavailable, HotReloadSnapshotCodec.decodeSignal(-1))
        for (level in 0..4) {
            assertEquals(SignalStrength.Level(level), HotReloadSnapshotCodec.decodeSignal(level))
        }
    }

    @Test
    fun corruptTransferSignalCannotBecomeAFullStrengthNativeObservation() {
        for (invalid in listOf(-10, 5, 99, Int.MIN_VALUE, Int.MAX_VALUE)) {
            assertEquals(SignalStrength.Unknown, HotReloadSnapshotCodec.decodeSignal(invalid))
        }
    }
}
