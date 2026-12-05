package com.chaners.guiyuan.xposed

import android.app.Application
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Real View invalidations, not a synthetic visibility policy model. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class RenderViewVisibilityTest {
    @Test
    fun repeatedVisibleReadinessDoesNotRequestMoreFrames() {
        val view = RenderView(RuntimeEnvironment.getApplication())
        val shadow = shadowOf(view)
        assertEquals(View.VISIBLE, view.visibility)
        shadow.clearWasInvalidated()

        repeat(30) { view.updateRenderVisibility(true) }

        assertFalse(shadow.wasInvalidated())
    }

    @Test
    fun reappearanceStillInvalidatesAfterHiddenOrInvisibleState() {
        val view = RenderView(RuntimeEnvironment.getApplication())
        val shadow = shadowOf(view)
        for (hidden in listOf(View.GONE, View.INVISIBLE)) {
            view.visibility = hidden
            shadow.clearWasInvalidated()

            view.updateRenderVisibility(true)

            assertEquals(View.VISIBLE, view.visibility)
            assertTrue(shadow.wasInvalidated())
            shadow.clearWasInvalidated()
            view.updateRenderVisibility(true)
            assertFalse(shadow.wasInvalidated())
        }
    }

    @Test
    fun hiddenRequestStillDropsViewOutOfPresentation() {
        val view = RenderView(RuntimeEnvironment.getApplication())
        view.updateRenderVisibility(false)
        assertEquals(View.GONE, view.visibility)
        view.updateRenderVisibility(false)
        assertEquals(View.GONE, view.visibility)
    }
}
