package com.chaners.guiyuan.xposed

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.widget.ImageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class ParticipantImageDrawableFrameTest {
    @Test
    fun sharedFrameUsesDrawableBoundsMatrixAndPaddingWithIntrinsicFallback() {
        val context = RuntimeEnvironment.getApplication()
        val drawable = BitmapDrawable(context.resources, Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888))
        val image = ImageView(context).apply {
            scaleType = ImageView.ScaleType.MATRIX
            setPadding(3, 4, 0, 0)
            setImageDrawable(drawable)
            layout(0, 0, 100, 100)
            imageMatrix = Matrix().apply { setTranslate(5f, 6f) }
        }
        drawable.setBounds(1, 2, 11, 8)
        assertEquals(RectF(9f, 12f, 19f, 18f), ParticipantVisualSnapshot.imageDrawableFrame(image, drawable))

        drawable.setBounds(0, 0, 0, 0)
        assertEquals(
            RectF(8f, 10f, 8f + drawable.intrinsicWidth, 10f + drawable.intrinsicHeight),
            ParticipantVisualSnapshot.imageDrawableFrame(image, drawable),
        )
        assertNull(ParticipantVisualSnapshot.imageDrawableFrame(image, ColorDrawable()))
    }
}
