package com.chaners.guiyuan.xposed

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import android.widget.FrameLayout
import com.chaners.guiyuan.xposed.network.CenterIndicator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class HomeFrameHandoffTest {
    @Test
    fun recordedTransparentHomeFrameCannotRetireVisibleFake() {
        Robolectric.buildActivity(Activity::class.java).setup().use { activity ->
            val context = activity.get()
            val host = FrameLayout(context)
            val container = FrameLayout(context)
            val icons = FrameLayout(context)
            val battery = FrameLayout(context)
            val carrier = View(context)
            battery.addView(carrier)
            container.addView(icons)
            container.addView(battery)
            host.addView(container)
            context.setContentView(host)
            val native = HomeNativeAttachment(HomeNativeViews(host, container, icons, battery, carrier))

            var frameRecorded = false
            val render = RenderView(context, callbacks = RenderView.Callbacks(
                onDrawn = { frameRecorded = true },
            ))
            host.overlay.add(render)
            render.setModel(RenderModel(
                batteryPercent = 87,
                charging = false,
                centerIndicator = CenterIndicator.Empty,
                mobileLevel = 3,
                effectiveDataSubscriptionId = 1,
            ))
            render.setTintState(TintState(appliedTint = 0xff222222.toInt()))
            render.layoutAtAnchor(Rect(0, 0, 120, 120), 0, 0)

            // Zero expansion has committed, but OEM end-side content is still hidden.
            container.visibility = View.INVISIBLE
            native.syncNativeIconOpacity(render)
            assertEquals(0f, render.alpha, 0f)
            assertFalse(HomeRenderSession.hasVisibleFrame(frameRecorded, render.alpha))
            val bitmap = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
            render.draw(Canvas(bitmap))
            bitmap.recycle()
            assertTrue("the real draw callback recorded content", frameRecorded)
            assertFakeOwner(frameRecorded, render.alpha, expected = true)

            // Native visibility may change without recording another display list.
            container.visibility = View.VISIBLE
            assertTrue(container.isShown && icons.isShown)
            native.syncNativeIconOpacity(render)
            assertEquals(1f, render.alpha, 0f)
            assertFakeOwner(frameRecorded, render.alpha, expected = false)
            // The same visible frame must not retire the incoming native FAKE.
            assertFakeOwner(
                frameRecorded, render.alpha, expected = true,
                boundary = CcHomeHandoffPolicy.ZeroBoundary.NONE,
            )

            icons.alpha = 0f
            native.syncNativeIconOpacity(render)
            assertFakeOwner(frameRecorded, render.alpha, expected = true)

            // Native fade-in returns the already recorded Home frame, no redraw required.
            icons.alpha = 0.5f
            native.syncNativeIconOpacity(render)
            assertEquals(0.5f, render.alpha, 0f)
            assertFakeOwner(frameRecorded, render.alpha, expected = false)
            assertFakeOwner(frameRecorded = false, opacity = render.alpha, expected = true)
        }
    }

    private fun assertFakeOwner(
        frameRecorded: Boolean,
        opacity: Float,
        expected: Boolean,
        boundary: CcHomeHandoffPolicy.ZeroBoundary = CcHomeHandoffPolicy.ZeroBoundary.RETURNED,
    ) {
        val homeDrawable = HomeRenderSession.hasVisibleFrame(frameRecorded, opacity)
        assertEquals(expected, CcRenderSession.resolveFakeVisible(
            nativeRequested = true,
            projectionReady = true,
            panelVisualOwner = CcHomeHandoffPolicy.keepFakeVisual(
                nativePanelVisible = true,
                zeroBoundary = boundary,
            ) { homeDrawable },
        ))
    }
}
