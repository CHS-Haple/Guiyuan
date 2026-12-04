package com.chaners.guiyuan.xposed.network

import com.chaners.guiyuan.settings.WifiStandardMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WifiStandardStateTest {
    @Test
    fun offAndSystemUseTheirOwnDisplayPolicy() {
        val state = WifiStandardState(system = 0, raw = 5)
        assertNull(state.displayed(WifiStandardMode.OFF))
        assertNull(state.displayed(WifiStandardMode.FOLLOW_SYSTEM))
        assertEquals(5, state.displayed(WifiStandardMode.ALWAYS))
        assertEquals(6, WifiStandardState(system = 6, raw = 6).displayed(WifiStandardMode.FOLLOW_SYSTEM))
    }

    @Test
    fun explicitNativeSuppressionIsNotUnknown() {
        assertNull(WifiStandardState(system = 7, raw = 0).displayed(WifiStandardMode.ALWAYS))
        assertEquals(7, WifiStandardState(system = 7).displayed(WifiStandardMode.ALWAYS))
        assertNull(WifiStandardState(system = 0).displayed(WifiStandardMode.ALWAYS))
        assertNull(WifiStandardState().displayed(WifiStandardMode.ALWAYS))
    }

    @Test
    fun nativeNumberDomainRejectsUnsupportedOrUnprovenValues() {
        listOf(0, 4, 5, 6, 7).forEach {
            assertEquals(it, WifiStandardState.nativeValue(it))
        }
        listOf(null, -1, 1, 8, "6", 6L).forEach {
            assertNull(WifiStandardState.nativeValue(it))
        }
    }
}
