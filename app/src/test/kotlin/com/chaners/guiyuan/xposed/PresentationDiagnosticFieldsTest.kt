package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.xposed.network.SignalStrength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PresentationDiagnosticFieldsTest {
    private val type = NativePresentationResolver.NetworkType(
        "5G", false, NativePresentationResolver.NetworkTypeSource.MOBILE_TYPE_DRAWABLE,
    )
    private val snapshot = NativePresentationResolver.Snapshot(
        mode = NativePresentationResolver.Mode.SINGLE,
        boundRoots = 1, visibleRoots = 1, activeSubscriptionIds = listOf(4),
        platformActiveSubscriptionIds = setOf(4),
        presentationRootSubscriptionId = 4, effectiveDataSubscriptionId = 4,
        networkTypeSubscriptionId = 4, networkType = type,
    )
    private val signals = mapOf(4 to StatusStateStore.MobileState(SignalStrength.Level(4)))

    @Test
    fun fontEvidenceDoesNotChangeNetworkProjection() {
        val fontChanged = snapshot.copy(networkType = type.copy(fontPath = "/system/fonts/other.ttf"))
        assertNotEquals(snapshot, fontChanged)
        assertEquals(mobilePresentationFields(snapshot, signals), mobilePresentationFields(fontChanged, signals))
    }

    @Test
    fun actualNetworkAndSignalChangesRemainObservable() {
        val original = mobilePresentationFields(snapshot, signals)
        assertNotEquals(original, mobilePresentationFields(snapshot.copy(networkType = type.copy(label = "4G")), signals))
        assertNotEquals(original, mobilePresentationFields(snapshot, mapOf(4 to StatusStateStore.MobileState(SignalStrength.Level(2)))))
        assertEquals("4:4", original.toMap()["platformSignals"])
    }
}
