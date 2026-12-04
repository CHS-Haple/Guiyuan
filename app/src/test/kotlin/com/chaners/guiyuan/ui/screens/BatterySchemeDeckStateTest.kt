package com.chaners.guiyuan.ui.screens

import com.chaners.guiyuan.settings.BatteryBuiltInColorScheme
import com.chaners.guiyuan.settings.BatteryCustomColorScheme
import com.chaners.guiyuan.settings.entriesFromBuiltIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatterySchemeDeckStateTest {
    @Test
    fun builtInDeckKeepsFixedOrderAndAddDestination() {
        val pages = buildSchemeDeckPages(emptyList())
        assertEquals(
            listOf(
                BatteryBuiltInColorScheme.HYPEROS.key,
                BatteryBuiltInColorScheme.IOS.key,
                BatteryBuiltInColorScheme.LOW_SATURATION.key,
            ),
            pages.dropLast(1).map { it.key },
        )
        assertTrue(pages.last() is BatterySchemePage.Add)
    }

    @Test
    fun insertedCustomSchemesKeepExistingPageKeys() {
        val first = BatteryCustomColorScheme(
            id = 1,
            name = "First",
            baseTemplate = BatteryBuiltInColorScheme.IOS,
            entries = entriesFromBuiltIn(BatteryBuiltInColorScheme.IOS),
        )
        val second = BatteryCustomColorScheme(
            id = 3,
            name = "Second",
            baseTemplate = BatteryBuiltInColorScheme.HYPEROS,
            entries = entriesFromBuiltIn(BatteryBuiltInColorScheme.HYPEROS),
        )
        val old = buildSchemeDeckPages(listOf(first))
        val updated = buildSchemeDeckPages(listOf(first, second))
        assertEquals(old.take(4).map { it.key }, updated.take(4).map { it.key })
        assertEquals(listOf(first.key, second.key), updated.drop(3).dropLast(1).map { it.key })
        assertTrue(updated.last() is BatterySchemePage.Add)
    }
}
