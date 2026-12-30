package com.chaners.guiyuan.settings

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Persisted owner contract for network choices across SIM and layout changes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class VisualRepoNetworkPersistenceTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun clearPreferences() {
        context.getSharedPreferences(VISUAL_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun movableSignalOffsetSurvivesSingleToDualRowSwitch() {
        val repo = VisualRepo(context)
        repo.setSingleRowDotArrangement(SignalDotArrangement.HORIZONTAL)
        repo.setSignalDotOffsetY(3.5f)
        assertEquals(3.5f, repo.current().activeSignalDotOffsetY, 0.001f)

        repo.setDualSignal(true)
        repo.setDualRowDotArrangement(SignalDotArrangement.HORIZONTAL)
        assertEquals(3.5f, VisualRepo(context).current().activeSignalDotOffsetY, 0.001f)
        repo.setDualSignal(false)
        assertEquals(3.5f, repo.current().activeSignalDotOffsetY, 0.001f)
    }

    @Test
    fun fixedTwoSidedDotsDoNotOverwriteMovableSignalOffset() {
        val repo = VisualRepo(context)
        repo.setDualSignal(true)
        repo.setDualRowDotArrangement(SignalDotArrangement.HORIZONTAL)
        repo.setSignalDotOffsetY(2.75f)

        repo.setDualRowDotArrangement(SignalDotArrangement.BOTH_SIDES)
        repo.setSignalDotOffsetY(-4.5f)
        assertEquals(NETWORK_TOP_OFFSET_DEFAULT, repo.current().activeSignalDotOffsetY, 0.001f)

        repo.setDualRowDotArrangement(SignalDotArrangement.HORIZONTAL)
        assertEquals(2.75f, repo.current().activeSignalDotOffsetY, 0.001f)
    }

    @Test
    fun vpnColorClearingKeepsLastChoiceWithoutForcingAnActiveOverride() {
        val repo = VisualRepo(context)
        val opaque = 0xFF345678.toInt()
        repo.setVpnNetworkColor(0x12345678)
        assertEquals(opaque, repo.current().vpnNetworkColor)
        assertNull(repo.current().vpnNetworkLastColor)

        repo.setVpnNetworkColor(null)
        assertNull(repo.current().vpnNetworkColor)
        assertEquals(opaque, VisualRepo(context).current().vpnNetworkLastColor)

        repo.setVpnNetworkColor(0x11223344)
        assertEquals(0xFF223344.toInt(), repo.current().vpnNetworkColor)
        assertNull(repo.current().vpnNetworkLastColor)
    }

    @Test
    fun batteryCenteredOffsetDefaultsToThreeAndResetPreservesLayoutIsolation() {
        val repo = VisualRepo(context)
        repo.setLayout(ContentLayout.BATTERY_CENTER)
        assertEquals(3f, repo.current().mobileTypeOffsetY, 0f)
        repo.setMobileTypeOffsetY(0f)
        assertEquals(0f, VisualRepo(context).current().mobileTypeOffsetY, 0f)
        repo.setLayout(ContentLayout.NETWORK_CENTER)
        assertEquals(0f, repo.current().mobileTypeOffsetY, 0f)
        repo.setLayout(ContentLayout.BATTERY_CENTER)
        assertEquals(0f, repo.current().mobileTypeOffsetY, 0f)
        repo.setMobileTypeOffsetY(Float.NaN)
        assertEquals(3f, repo.current().mobileTypeOffsetY, 0f)
        repo.setMobileTypeOffsetY(-2f)
        repo.resetToDefaults()
        repo.setLayout(ContentLayout.BATTERY_CENTER)
        assertEquals(3f, repo.current().mobileTypeOffsetY, 0f)
    }

    @Test
    fun wifiAndMobileOffsetsStayScopedToTheirContentLayouts() {
        val repo = VisualRepo(context)
        repo.setLayout(ContentLayout.NETWORK_CENTER)
        repo.setWifiOffsetY(3f)
        repo.setMobileTypeOffsetY(-2f)
        repo.setWifiScale(1.1f)
        repo.setMobileTypeScale(1.05f)

        repo.setLayout(ContentLayout.BATTERY_CENTER)
        repo.setWifiOffsetY(-4f)
        repo.setMobileTypeOffsetY(4f)
        repo.setWifiScale(0.9f)
        repo.setMobileTypeScale(0.85f)

        repo.setLayout(ContentLayout.NETWORK_CENTER)
        val network = VisualRepo(context).current()
        assertEquals(3f, network.wifiOffsetY, 0.001f)
        assertEquals(-2f, network.mobileTypeOffsetY, 0.001f)
        assertEquals(1.1f, network.wifiScale, 0.001f)
        assertEquals(1.05f, network.mobileTypeScale, 0.001f)

        repo.setLayout(ContentLayout.BATTERY_CENTER)
        val battery = repo.current()
        assertEquals(-4f, battery.wifiOffsetY, 0.001f)
        assertEquals(4f, battery.mobileTypeOffsetY, 0.001f)
        assertEquals(0.9f, battery.wifiScale, 0.001f)
        assertEquals(0.85f, battery.mobileTypeScale, 0.001f)
    }
}
