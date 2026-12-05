package com.chaners.guiyuan.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test
import top.yukonga.miuix.kmp.basic.TopAppBarState

class DiagnosticsScrollTest {
    @Test
    fun actualListEdgesRestoreTheSameTopBarState() {
        val state = TopAppBarState(-80f, -80f, -400f)
        state.syncDiagnosticScrollEndpoint(atTop = true, offset = 0, pinned = false)
        assertEquals(0f, state.heightOffset, 0f)
        assertEquals(0f, state.contentOffset, 0f)
        state.syncDiagnosticScrollEndpoint(atTop = false, offset = 240, pinned = false)
        assertEquals(-80f, state.heightOffset, 0f)
        assertEquals(-240f, state.contentOffset, 0f)
        state.syncDiagnosticScrollEndpoint(atTop = true, offset = 0, pinned = false)
        assertEquals(0f, state.collapsedFraction, 0f)
    }

    @Test
    fun compactBarRemainsPinnedAndShortListDoesNotPretendToScroll() {
        val state = TopAppBarState(0f, 0f, 0f)
        state.syncDiagnosticScrollEndpoint(atTop = false, offset = 100, pinned = true)
        assertEquals(0f, state.heightOffset, 0f)
        assertEquals(-100f, state.contentOffset, 0f)
        state.syncDiagnosticScrollEndpoint(atTop = true, offset = 0, pinned = true)
        assertEquals(0f, state.contentOffset, 0f)
    }
}
