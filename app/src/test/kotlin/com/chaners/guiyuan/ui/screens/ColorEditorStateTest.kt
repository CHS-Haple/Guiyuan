package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import top.yukonga.miuix.kmp.color.space.Hsv

class ColorEditorStateTest {
    @Test
    fun staleRepositoryEchoDoesNotMoveTheRightEdgeCursor() {
        val old = Color(0xFFFFD0D0).toArgb()
        var persisted: Int? = old
        val editor = colorEditor(old)
        val (red, hue) = batteryPaletteSample(Offset(100f, 40f), 100, 100)
        editor.applyColor(red.toArgb(), hue) { persisted = it }

        // The preference Flow can deliver the previous selection after the newer
        // color has already been synchronously written to SharedPreferences.
        editor.syncColor(old) { persisted }

        assertEquals(persisted, editor.wheel.editing.value)
        assertEquals(360f, editor.wheel.hue.floatValue, 0f)
        assertEquals(100f, batteryPaletteCursor(360f, editor.wheel.saturation.floatValue, 100f, 100f).x, 0f)
        assertEquals(colorChannelText(persisted), editor.channels.snapshot())
        editor.syncColor(persisted) { error("Matching observations must not reread preferences") }
        assertEquals(360f, editor.wheel.hue.floatValue, 0f)
    }

    @Test
    fun realExternalColorAndForegroundChangesStillReplaceTheDraft() {
        val editor = colorEditor(Color.Red.toArgb())
        editor.applyHsv(Hsv(360f, 50f, 100f)) {}
        val green = Color.Green.toArgb()
        editor.syncColor(green) { green }
        assertEquals(green, editor.wheel.editing.value)
        assertEquals(120f, editor.wheel.hue.floatValue, 0.001f)
        assertEquals(colorChannelText(green), editor.channels.snapshot())

        editor.syncColor(null) { null }
        assertNull(editor.wheel.editing.value)
        assertEquals(colorChannelText(null), editor.channels.snapshot())
    }

    @Test
    fun hsvAdjustmentsKeepTheSelectedRedEndpoint() {
        val editor = colorEditor(Color.Red.toArgb())
        val writes = mutableListOf<Int>()
        editor.applyHsv(Hsv(360f, 48f, 100f), { writes += it })
        editor.applyHsv(Hsv(editor.wheel.hue.floatValue, 32f, 100f), { writes += it })
        editor.applyHsv(Hsv(editor.wheel.hue.floatValue, 32f, 40f), { writes += it })
        assertEquals(360f, editor.wheel.hue.floatValue, 0f)

        // An explicit selection of the left red endpoint is still respected.
        editor.applyHsv(Hsv(0f, 32f, 40f), { writes += it })
        assertEquals(0f, editor.wheel.hue.floatValue, 0f)
        assertEquals(writes[2], writes[3])
        assertEquals(writes.last(), editor.wheel.editing.value)
    }

    private fun colorEditor(color: Int) = ColorEditorState(
        ColorWheelState(mutableStateOf(color), mutableFloatStateOf(0f), mutableFloatStateOf(100f)),
        ColorChannelState(colorChannelText(color)),
    )
}
