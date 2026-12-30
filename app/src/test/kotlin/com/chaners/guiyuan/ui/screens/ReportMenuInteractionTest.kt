package com.chaners.guiyuan.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportMenuInteractionTest {
    @Test
    fun initialMountIsNotAnOpenedSession() {
        val menu = ReportMenuInteraction()
        assertTrue(menu.requestOpen())
        menu.finishDismiss()
        assertTrue(menu.mounted.value)
        assertFalse(menu.opened)
        menu.show()
        assertTrue(menu.opened)
        menu.dismiss()
        menu.finishDismiss()
        assertFalse(menu.mounted.value)
    }

    @Test
    fun acceptedSessionCanCloseBeforeItsFirstVisualFrame() {
        val menu = ReportMenuInteraction()
        var calls = 0
        assertTrue(menu.requestOpen())
        menu.show()
        menu.select { calls++ }
        // Completion does not require a separate view-owned "was visible" marker.
        assertTrue(menu.opened)
        menu.finishDismiss()
        assertEquals(1, calls)
        assertFalse(menu.mounted.value)
        assertFalse(menu.opened)
        assertTrue(menu.requestOpen())
    }

    @Test
    fun selectedActionRunsOnceAfterDismissal() {
        val menu = ReportMenuInteraction()
        var calls = 0
        assertTrue(menu.requestOpen())
        assertFalse(menu.requestOpen())
        menu.show()
        assertTrue(menu.expanded)
        menu.select { calls++ }
        menu.select { calls += 10 }
        assertEquals(0, calls)
        assertFalse(menu.expanded)
        assertTrue(menu.mounted.value)
        assertFalse(menu.requestOpen())
        menu.finishDismiss()
        menu.finishDismiss()
        assertEquals(1, calls)
        assertFalse(menu.mounted.value)
        assertTrue(menu.requestOpen())
    }

    @Test
    fun dismissedMenuCanReopenBeforeExitFinishes() {
        val menu = ReportMenuInteraction()
        assertTrue(menu.requestOpen())
        menu.show()
        menu.dismiss()
        assertTrue(menu.requestOpen())
        assertTrue(menu.expanded)
        menu.finishDismiss()
        assertTrue(menu.mounted.value)
        menu.dismiss()
        menu.finishDismiss()
        assertFalse(menu.mounted.value)
    }

    @Test
    fun cancelOrDisposeDoesNotDeliverStaleAction() {
        val menu = ReportMenuInteraction()
        var calls = 0
        assertTrue(menu.requestOpen())
        menu.show()
        menu.dismiss()
        menu.finishDismiss()
        assertEquals(0, calls)
        assertTrue(menu.requestOpen())
        menu.show()
        menu.select { calls++ }
        menu.retire()
        menu.finishDismiss()
        assertEquals(0, calls)
        assertFalse(menu.mounted.value)
    }
}
