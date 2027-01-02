package com.chaners.guiyuan.ui.screens

import android.app.Application
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.text.TextRange
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.SignalDotArrangement
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class FeatureSearchPrerequisitesTest {
    @Test
    fun hiddenMovableDotOptionsExposeTheDualArrangementChoice() = runBlocking {
        val search = PageSearch(RuntimeEnvironment.getApplication())
        search.open()
        repeat(2) { pass ->
            if (pass == 1) search.prepare()
            for ((query, target) in listOf(
                "信号点偏移" to R.string.mobile_signal_dot_vertical_offset,
                "固定开口" to R.string.battery_lower_opening_title,
            )) {
                search.queryState.setTextAndPlaceCursorAtEnd(query)
                assertTrue(search.matches(target))
                assertFalse(search.matches(R.string.dual_row_signal_dot_arrangement_title))
                assertTrue(search.matchesDualArrangement(SignalDotArrangement.BOTH_SIDES, false))
                assertFalse(search.matchesDualArrangement(SignalDotArrangement.CURVED, false))
            }
            search.queryState.setTextAndPlaceCursorAtEnd("流量图标大小")
            assertTrue(search.matchesBothSidesActivity())
            assertTrue(search.matchesDualArrangement(SignalDotArrangement.HORIZONTAL, true))
            assertFalse(search.matchesDualArrangement(SignalDotArrangement.BOTH_SIDES, true))
            search.queryState.setTextAndPlaceCursorAtEnd("5G 位置")
            assertTrue(search.matches(R.string.mobile_type_vertical_offset))
            assertTrue(search.matches(R.string.mobile_type_bottom_offset))
        }
    }

    @Test
    fun nativeQueryStateKeepsPrefixLimitAndClearsOnClose() {
        val search = PageSearch(RuntimeEnvironment.getApplication())
        search.open()
        val state = search.queryState
        state.edit {
            replace(0, length, "a".repeat(90))
            selection = TextRange(length)
            with(SearchQueryFilter) { transformInput() }
        }

        assertEquals("a".repeat(80), search.query)
        assertEquals(TextRange(80), state.selection)
        assertTrue(search.filtering)

        state.edit {
            replace(0, 0, "b")
            with(SearchQueryFilter) { transformInput() }
        }
        assertEquals("b" + "a".repeat(79), search.query)
        assertTrue(state.undoState.canUndo)

        search.close()
        assertEquals("", search.query)
        assertFalse(search.filtering)
        search.open()
        assertFalse(state.undoState.canUndo)
        assertFalse(state.undoState.canRedo)
        state.undoState.undo()
        assertEquals("", search.query)
        assertFalse(search.filtering)
    }
}
