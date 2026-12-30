package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegerEditorTest {
    @Test
    fun restoredOpenEditorKeepsEditedTextAndSelection() {
        val original = IntegerEditor(TextFieldState(), mutableStateOf(false))
        original.open(400)
        original.draft.edit {
            replace(0, length, "475")
            selection = TextRange(1, 3)
        }
        val saved = with(TextFieldState.Saver) {
            requireNotNull(SaverScope { true }.save(original.draft))
        }
        val restored = IntegerEditor(
            requireNotNull(TextFieldState.Saver.restore(saved)),
            mutableStateOf(original.editing),
        )
        assertTrue(restored.editing)
        assertEquals("475", restored.draft.text.toString())
        assertEquals(TextRange(1, 3), restored.draft.selection)
    }

    @Test
    fun explicitReopenUsesCurrentValueAfterCancel() {
        val editor = IntegerEditor(TextFieldState(), mutableStateOf(false))
        editor.open(400)
        editor.draft.edit { replace(0, length, "475") }
        editor.dismiss()
        assertFalse(editor.editing)
        editor.open(500)
        assertTrue(editor.editing)
        assertEquals("500", editor.draft.text.toString())
        assertEquals(TextRange(3), editor.draft.selection)
    }
    @Test
    fun repeatedOpenDoesNotResetAnActiveDraft() {
        val editor = IntegerEditor(TextFieldState(), mutableStateOf(false))
        editor.open(400)
        editor.draft.edit { replace(0, length, "475") }
        editor.open(500)
        assertTrue(editor.editing)
        assertEquals("475", editor.draft.text.toString())
    }
}
