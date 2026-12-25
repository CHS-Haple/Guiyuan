package com.chaners.guiyuan.settings

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FontFamilyNamesTest {
    @Test
    fun prefersTypographicFamilyAndPreservesCallerBuffer() {
        val font = ByteBuffer.allocate(256).order(ByteOrder.BIG_ENDIAN)
        putFamily(font, 0, 40, listOf(1 to "Legacy", 16 to "Preferred"))
        val input = font.asReadOnlyBuffer()
        assertEquals(setOf("preferred"), FontFamilyNames.read(input, 0))
        assertEquals("Preferred", FontFamilyNames.displayName(input, 0))
        assertEquals(0, input.position())
        assertEquals(256, input.limit())
    }

    @Test
    fun resolvesOnlyTheRequestedCollectionFace() {
        val font = ByteBuffer.allocate(512).order(ByteOrder.BIG_ENDIAN)
        font.putInt(0, 0x74746366)
        font.putInt(4, 0x00010000)
        font.putInt(8, 2)
        font.putInt(12, 32)
        font.putInt(16, 80)
        putFamily(font, 32, 128, listOf(1 to "First"))
        putFamily(font, 80, 256, listOf(1 to "Second"))
        assertEquals(setOf("first"), FontFamilyNames.read(font, 0))
        assertEquals(setOf("second"), FontFamilyNames.read(font, 1))
        assertEquals("Second", FontFamilyNames.displayName(font, 1))
        assertNull(FontFamilyNames.displayName(font, 2))
        assertTrue(FontFamilyNames.read(font, 2).isEmpty())
    }

    @Test
    fun rejectsInvalidSignaturesAndTruncatedNameTables() {
        val font = ByteBuffer.allocate(128).order(ByteOrder.BIG_ENDIAN)
        putFamily(font, 0, 40, listOf(1 to "Family"))
        font.putInt(0, 0)
        assertTrue(FontFamilyNames.read(font, 0).isEmpty())
        font.putInt(0, 0x00010000)
        font.putInt(24, 4)
        assertTrue(FontFamilyNames.read(font, 0).isEmpty())
        font.putInt(20, Int.MAX_VALUE)
        assertTrue(FontFamilyNames.read(font, 0).isEmpty())
    }

    private fun putFamily(font: ByteBuffer, start: Int, offset: Int, records: List<Pair<Int, String>>) {
        font.putInt(start, 0x00010000)
        font.putShort(start + 4, 1)
        font.putInt(start + 12, 0x6e616d65)
        font.putInt(start + 20, offset)
        val storage = 6 + records.size * 12
        font.putShort(offset + 2, records.size.toShort())
        font.putShort(offset + 4, storage.toShort())
        var bytesWritten = 0
        records.forEachIndexed { index, (id, value) ->
            val at = offset + 6 + index * 12
            val bytes = value.toByteArray(Charsets.UTF_16BE)
            font.putShort(at, 3)
            font.putShort(at + 6, id.toShort())
            font.putShort(at + 8, bytes.size.toShort())
            font.putShort(at + 10, bytesWritten.toShort())
            font.duplicate().apply { position(offset + storage + bytesWritten) }.put(bytes)
            bytesWritten += bytes.size
        }
        font.putInt(start + 24, storage + bytesWritten)
    }
}
