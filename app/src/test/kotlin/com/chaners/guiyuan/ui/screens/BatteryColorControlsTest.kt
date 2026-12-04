package com.chaners.guiyuan.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.chaners.guiyuan.settings.BatteryColorSchemeEntry
import com.chaners.guiyuan.settings.BatteryColorSchemeSource
import com.chaners.guiyuan.settings.BatteryColorSlot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryColorControlsTest {
    @Test
    fun paletteEdgesPreserveOpaqueColorAndUnwrappedHue() {
        val left = batteryPaletteSample(Offset(-1f, 200f), 100, 100)
        val right = batteryPaletteSample(Offset(101f, 200f), 100, 100)
        assertEquals(Color.Red.toArgb(), left.first.toArgb())
        assertEquals(Color.Red.toArgb(), right.first.toArgb())
        assertEquals(0f, left.second, 0f)
        assertEquals(360f, right.second, 0f)
        val top = batteryPaletteSample(Offset(50f, -1f), 100, 100)
        assertEquals(Color.White.toArgb(), top.first.toArgb())
        assertEquals(180f, top.second, 0f)
    }

    @Test
    fun hexParsingProducesOpaqueColorsAndRejectsInvalidInput() {
        assertEquals(0xFF34C759.toInt(), batteryColorFromHex("#34C759"))
        assertEquals(0xFF34C759.toInt(), batteryColorFromHex("34c759"))
        assertNull(batteryColorFromHex("FF34C759"))
        assertNull(batteryColorFromHex("GG0000"))
    }

    @Test
    fun rgbParsingProducesOpaqueColorsAndRejectsInvalidInput() {
        assertEquals(
            0xFFFF0080.toInt(),
            batteryColorFromRgb("255", "0", "128"),
        )
        assertNull(batteryColorFromRgb("256", "0", "0"))
        assertNull(batteryColorFromRgb("", "0", "0"))
    }

    @Test
    fun nativeChannelDraftOnlyCommitsCompleteUserEdits() {
        val seed = 0xFF2468AC.toInt()
        val previous = colorChannelText(seed)
        assertNull(previous.colorAfterEdit(previous, seed))
        assertNull(previous.copy(hex = "24").colorAfterEdit(previous, seed))
        assertNull(previous.copy(red = "256").colorAfterEdit(previous, seed))
        assertEquals(0xFF34C759.toInt(), previous.copy(hex = "34C759").colorAfterEdit(previous, seed))
        assertEquals(0xFF0068AC.toInt(), previous.copy(red = "0").colorAfterEdit(previous, seed))
        val projected = colorChannelText(0xFF34C759.toInt())
        assertNull(projected.colorAfterEdit(previous, 0xFF34C759.toInt()))
        // A projection may be coalesced with the next RGB edit.
        assertEquals(0xFF00C759.toInt(), projected.copy(red = "0").colorAfterEdit(previous, 0xFF34C759.toInt()))
        assertNull(colorChannelText(null).colorAfterEdit(previous, null))
    }

    @Test
    fun rgbBreakdownRoundTripsOpaqueColor() {
        assertEquals(
            Triple(36, 104, 172),
            batteryColorRgb(0xFF2468AC.toInt()),
        )
        assertEquals(
            0xFF2468AC.toInt(),
            batteryColorFromRgb("36", "104", "172"),
        )
    }

    @Test
    fun followSystemWithoutStoredCustomHasNoEditorSeed() {
        assertNull(
            batteryColorEditorSeed(
                BatteryColorSchemeEntry(
                    source = BatteryColorSchemeSource.FOLLOW_SYSTEM,
                    customColor = null,
                ),
                BatteryColorSlot.NORMAL,
            ),
        )
    }

    @Test
    fun followSystemDoesNotExposeRememberedCustomAsActiveEditorColor() {
        assertNull(
            batteryColorEditorSeed(
                BatteryColorSchemeEntry(
                    source = BatteryColorSchemeSource.FOLLOW_SYSTEM,
                    customColor = 0xFF2468AC.toInt(),
                ),
                BatteryColorSlot.NORMAL,
            ),
        )
    }

    @Test
    fun customStyleCanRestoreRememberedFixedColor() {
        val entry = BatteryColorSchemeEntry(
            source = BatteryColorSchemeSource.FOLLOW_SYSTEM,
            customColor = 0xFF2468AC.toInt(),
        )
        assertEquals(
            0xFF2468AC.toInt(),
            batteryColorEditorSeed(entry.copy(source = BatteryColorSchemeSource.CUSTOM), BatteryColorSlot.NORMAL),
        )
    }

    @Test
    fun foregroundIsCustomColorChoiceNotPresetStyle() {
        assertEquals(4, BATTERY_COLOR_STYLE_OPTIONS.size)
        assertFalse(BatteryColorSchemeSource.FOLLOW_SYSTEM in BATTERY_COLOR_STYLE_OPTIONS)
        assertEquals(BatteryColorSchemeSource.CUSTOM, batteryColorStyleSource(BatteryColorSchemeSource.FOLLOW_SYSTEM))
        BATTERY_COLOR_STYLE_OPTIONS.forEach { assertEquals(it, batteryColorStyleSource(it)) }
        assertEquals(10, COMMON_BATTERY_COLORS.size)
        assertEquals(1, COMMON_BATTERY_COLORS.count { it == null })
        assertNull(COMMON_BATTERY_COLORS.last())
        assertFalse(0xFF8E8E93.toInt() in COMMON_BATTERY_COLORS)
    }

    @Test
    fun hexFormatterDropsAlphaButKeepsRgb() {
        assertEquals("#2468AC", batteryColorHex(0x7F2468AC))
    }
}
