package com.chaners.guiyuan.ui.screens

import com.chaners.guiyuan.xposed.DualMobileLevels
import com.chaners.guiyuan.settings.WifiStandardMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewSandboxPolicyTest {
    @Test
    fun wifiStandardMockHonorsNativeFilterAndFeatureMode() {
        for (standard in PreviewWifiStandard.entries) {
            val state = PreviewSandboxUiState(wifiStandard = standard)
            val sample = state.previewWifiStandard()
            assertEquals(null, sample.displayed(WifiStandardMode.OFF))
            assertEquals(standard.number.takeIf { it >= 6 }, sample.displayed(WifiStandardMode.FOLLOW_SYSTEM))
            assertEquals(standard.number.takeIf { it >= 4 }, sample.displayed(WifiStandardMode.ALWAYS))
            assertEquals(sample, state.copy(wifiState = PreviewWifiState.DUAL_WIFI).previewWifiStandard())
            assertEquals(null, state.copy(networkMode = PreviewNetworkMode.NONE)
                .previewWifiStandard().displayed(WifiStandardMode.ALWAYS))
            assertEquals(null, state.copy(wifiState = PreviewWifiState.HOTSPOT)
                .previewWifiStandard().displayed(WifiStandardMode.ALWAYS))
            val meteredDual = state.copy(wifiState = PreviewWifiState.DUAL_WIFI_METERED).previewWifiStandard()
            assertEquals(null, meteredDual.displayed(WifiStandardMode.FOLLOW_SYSTEM))
            assertEquals(null, meteredDual.displayed(WifiStandardMode.ALWAYS))
        }
    }
    @Test
    fun simPresenceDrivesPhysicalRowsWithoutChangingSignalStyle() {
        val basic = PreviewSandboxUiState(networkMode = PreviewNetworkMode.MOBILE)
        assertEquals(PreviewSimCards.BOTH, basic.simCards)
        assertEquals(DualMobileLevels(4, 4), basic.dualLevels)
        assertTrue(basic.sim1Active)
        assertTrue(basic.sim2Active)
        val sim1Only = basic.copy(simCards = PreviewSimCards.SIM1_ONLY)
        assertEquals(null, sim1Only.dualLevels)
        assertFalse(sim1Only.sim2Active)
        val both = basic.copy(mobileSignalLevel = 3, sim2SignalLevel = 1)
        assertEquals(DualMobileLevels(3, 1), both.dualLevels)
        assertEquals(null, both.copy(airplaneMode = true).dualLevels)
        assertEquals(PreviewCenterSource.AIRPLANE, both.copy(airplaneMode = true).previewCenterSource())
    }

    @Test
    fun dualPresentationRequiresBothPhysicalSimAndFeatureSwitch() {
        val both = PreviewSandboxUiState(
            networkMode = PreviewNetworkMode.MOBILE,
            simCards = PreviewSimCards.BOTH,
            dataSim = PreviewDataSim.SIM2,
            mobileSignalLevel = 4,
            sim2SignalLevel = 1,
        )
        assertEquals(DualMobileLevels(4, 1), both.dualLevels)
        assertEquals(null, both.dualPresentationLevels(false))
        assertEquals(DualMobileLevels(4, 1), both.dualPresentationLevels(true))
        assertEquals(1, both.dataSignalLevel)
        assertEquals(null, both.copy(simCards = PreviewSimCards.SIM1_ONLY).dualPresentationLevels(true))
        assertEquals(null, both.copy(simCards = PreviewSimCards.SIM2_ONLY).dualPresentationLevels(true))
        assertEquals(null, both.copy(airplaneMode = true).dualPresentationLevels(true))
    }

    @Test
    fun dataSimChoiceOnlyAppliesWhenBothCardsArePresent() {
        val both = PreviewSandboxUiState(
            networkMode = PreviewNetworkMode.MOBILE,
            simCards = PreviewSimCards.BOTH,
            mobileNetwork = PreviewMobileNetwork.FIVE_G,
            sim2MobileNetwork = PreviewMobileNetwork.FOUR_G,
            mobileSignalLevel = 4,
            sim2SignalLevel = 1,
        )
        val sim2Data = both.copy(dataSim = PreviewDataSim.SIM2)
        assertEquals(PreviewMobileNetwork.FIVE_G, both.dataMobileNetwork)
        assertEquals(PreviewMobileNetwork.FOUR_G, sim2Data.dataMobileNetwork)
        assertEquals(4, both.dataSignalLevel)
        assertEquals(1, sim2Data.dataSignalLevel)
        assertEquals(DualMobileLevels(4, 1), sim2Data.dualLevels)

        val sim1Only = sim2Data.copy(simCards = PreviewSimCards.SIM1_ONLY)
        assertEquals(PreviewDataSim.SIM1, sim1Only.effectiveDataSim)
        assertEquals(PreviewMobileNetwork.FIVE_G, sim1Only.dataMobileNetwork)
        assertEquals(4, sim1Only.dataSignalLevel)
        assertEquals(PreviewCenterSource.MOBILE, sim1Only.previewCenterSource())
        assertEquals(null, sim1Only.dualLevels)

        val sim2Only = both.copy(simCards = PreviewSimCards.SIM2_ONLY)
        assertEquals(PreviewDataSim.SIM2, sim2Only.effectiveDataSim)
        assertEquals(PreviewMobileNetwork.FOUR_G, sim2Only.dataMobileNetwork)
        assertEquals(1, sim2Only.dataSignalLevel)
        assertEquals(PreviewCenterSource.MOBILE, sim2Only.previewCenterSource())
        assertEquals(null, sim2Only.dualLevels)

        val neither = both.copy(simCards = PreviewSimCards.NONE)
        assertEquals(null, neither.effectiveDataSim)
        assertEquals(0, neither.dataSignalLevel)
        assertFalse(neither.hasSim)
        assertFalse(neither.mobileControlsEnabled)
        assertEquals(PreviewCenterSource.NO_SIM, neither.previewCenterSource())
        assertEquals(PreviewCenterSource.WIFI,
            neither.copy(networkMode = PreviewNetworkMode.WIFI).previewCenterSource())
    }

    @Test
    fun networkTabsKeepSavedIndicesAndShowNoneFirst() {
        assertEquals(0, PreviewNetworkMode.MOBILE.ordinal)
        assertEquals(1, PreviewNetworkMode.WIFI.ordinal)
        assertEquals(2, PreviewNetworkMode.NONE.ordinal)
        assertEquals(
            listOf(PreviewNetworkMode.NONE, PreviewNetworkMode.MOBILE, PreviewNetworkMode.WIFI),
            previewNetworkTabs,
        )
    }

    @Test
    fun noNetworkStillShowsSimSignalWithoutDataConnection() {
        val state = PreviewSandboxUiState(networkMode = PreviewNetworkMode.NONE)
        assertEquals(PreviewCenterSource.EMPTY, state.previewCenterSource())
        assertTrue(state.mobileControlsEnabled)
        assertFalse(state.mobileOptionsVisible)
        assertTrue(state.copy(networkMode = PreviewNetworkMode.WIFI).mobileControlsEnabled)
        assertTrue(state.copy(networkMode = PreviewNetworkMode.MOBILE).mobileOptionsVisible)
    }

    @Test
    fun noNetworkRetainsAirplaneAndNoSimPriority() {
        val state = PreviewSandboxUiState(networkMode = PreviewNetworkMode.NONE)
        assertEquals(
            PreviewCenterSource.NO_SIM,
            state.copy(simCards = PreviewSimCards.NONE).previewCenterSource(),
        )
        assertEquals(
            PreviewCenterSource.AIRPLANE,
            state.copy(airplaneMode = true).previewCenterSource(),
        )
        assertFalse(state.copy(simCards = PreviewSimCards.NONE).mobileControlsEnabled)
        assertFalse(state.copy(airplaneMode = true).mobileControlsEnabled)
    }

    @Test
    fun mobileNetworkSandboxCoversCommonNativeLabelsWithoutChangingLegacyOrdinals() {
        assertEquals(0, PreviewMobileNetwork.NONE.ordinal)
        assertEquals(1, PreviewMobileNetwork.FOUR_G.ordinal)
        assertEquals(2, PreviewMobileNetwork.FIVE_G.ordinal)
        assertEquals(3, PreviewMobileNetwork.FIVE_GA.ordinal)

        assertEquals("", PreviewMobileNetwork.NONE.systemLabel)
        assertEquals("2G", PreviewMobileNetwork.TWO_G.systemLabel)
        assertEquals("E", PreviewMobileNetwork.EDGE.systemLabel)
        assertEquals("3G", PreviewMobileNetwork.THREE_G.systemLabel)
        assertEquals("H+", PreviewMobileNetwork.H_PLUS.systemLabel)
        assertEquals("4G", PreviewMobileNetwork.FOUR_G.systemLabel)
        assertEquals("LTE", PreviewMobileNetwork.LTE.systemLabel)
        assertEquals("5G", PreviewMobileNetwork.FIVE_G.systemLabel)
        assertEquals("5G-A", PreviewMobileNetwork.FIVE_GA.systemLabel)
    }

    @Test
    fun noSimRemainsValidWithWifiSelected() {
        val state =
            PreviewSandboxUiState(
                simCards = PreviewSimCards.NONE,
                networkMode = PreviewNetworkMode.WIFI,
            )

        assertFalse(state.mobileOptionsVisible)
    }

    @Test
    fun mobileSubordinateOptionsFoldWhenUnavailable() {
        val ready =
            PreviewSandboxUiState(
                simCards = PreviewSimCards.SIM1_ONLY,
                airplaneMode = false,
                networkMode = PreviewNetworkMode.MOBILE,
            )

        assertTrue(ready.mobileOptionsVisible)
        assertFalse(ready.copy(simCards = PreviewSimCards.NONE).mobileOptionsVisible)
        assertFalse(ready.copy(airplaneMode = true).mobileOptionsVisible)
    }
}
