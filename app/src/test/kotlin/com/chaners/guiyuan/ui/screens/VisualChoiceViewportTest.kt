package com.chaners.guiyuan.ui.screens

import android.app.Application
import android.util.Size
import com.chaners.guiyuan.settings.ContentLayout
import com.chaners.guiyuan.settings.SignalDotArrangement
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.xposed.RenderModel
import com.chaners.guiyuan.xposed.RenderView
import com.chaners.guiyuan.xposed.StatusPainter
import com.chaners.guiyuan.xposed.StatusPainter.TransitionComponent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class VisualChoiceViewportTest {
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun contentLayoutIllustrationsExposeTheThreeMobileDataPositions() {
        val painter = StatusPainter(RuntimeEnvironment.getApplication(), preview = true)
        val expected = listOf(
            ContentLayout.NETWORK_CENTER to listOf(TransitionComponent.BATTERY_NUMBER, TransitionComponent.CENTER, TransitionComponent.MOBILE),
            ContentLayout.MOBILE_CENTER to listOf(TransitionComponent.BATTERY_NUMBER, TransitionComponent.MOBILE, TransitionComponent.CENTER),
            ContentLayout.BATTERY_CENTER to listOf(TransitionComponent.CENTER, TransitionComponent.BATTERY_NUMBER, TransitionComponent.MOBILE),
        )
        expected.forEach { (layout, components) ->
            val visual = layoutChoiceVisual(layout)
            assertEquals(if (layout == ContentLayout.BATTERY_CENTER) 3f else 0f, visual.mobileTypeOffsetY, 0f)
            val bounds = painter.transitionComponentSpecs(120, 120, SingleChoiceModel, visual)
                .associate { it.component to it.sourceBounds }
            assertTrue("$layout: missing optical bounds, got ${bounds.keys}", bounds.keys.containsAll(components))
            val positions = components.map { bounds.getValue(it).centerY }
            assertTrue("$layout: expected top/center/bottom, got $positions",
                positions[0] < positions[1] && positions[1] < positions[2])
            if (layout == ContentLayout.BATTERY_CENTER) {
                val zeroOffset = painter.transitionComponentSpecs(120, 120, SingleChoiceModel, visual.copy(mobileTypeOffsetY = 0f))
                    .associate { it.component to it.sourceBounds }
                assertTrue(bounds.getValue(TransitionComponent.CENTER).centerY <
                    zeroOffset.getValue(TransitionComponent.CENTER).centerY)
                assertEquals(zeroOffset.getValue(TransitionComponent.BATTERY_NUMBER).centerY,
                    bounds.getValue(TransitionComponent.BATTERY_NUMBER).centerY, 0.001f)
                assertEquals(zeroOffset.getValue(TransitionComponent.MOBILE).centerY,
                    bounds.getValue(TransitionComponent.MOBILE).centerY, 0.001f)
            }
            assertFits(visual, SingleChoiceModel)
        }
    }

    @Test
    fun allFiveFixedSignalIllustrationsFitTheSandboxReference() {
        val choices = listOf(
            false to SignalDotArrangement.CURVED,
            false to SignalDotArrangement.HORIZONTAL,
            true to SignalDotArrangement.CURVED,
            true to SignalDotArrangement.HORIZONTAL,
            true to SignalDotArrangement.BOTH_SIDES,
        )
        choices.forEach { (dual, arrangement) ->
            val visual = signalChoiceVisual(dual, arrangement)
            val model = if (dual) DualChoiceModel else SingleChoiceModel
            assertEquals(dual, model.dualMobileLevels != null)
            assertEquals(ContentLayout.NETWORK_CENTER, visual.layout)
            assertFits(visual, model)
        }
    }

    private fun assertFits(visual: VisualCfg, model: RenderModel) {
        val context = RuntimeEnvironment.getApplication()
        val density = context.resources.displayMetrics.density
        val source = Size(
            (PreviewReferenceSize.width.value * density).roundToInt(),
            (PreviewReferenceSize.height.value * density).roundToInt(),
        )
        val view = RenderView(context, preview = true)
        view.setPreviewSourceSize(source)
        view.setScaleMobileTypeWithCanvas(true)
        view.layout(0, 0, 100, 84)
        view.syncPreviewViewport()
        view.setModel(model)
        val logical = view.currentLogicalViewportHeightPx()
        val top = view.currentLogicalViewportTopInsetPx()
        val bottom = source.height - logical - top
        assertEquals(source.width, logical)
        assertTrue("missing readout margin", top > 0 && bottom > 0)
        view.setVisualCfg(visual)
        assertTrue("top readout overflows", view.requiredTopOverflowPx(source.width, logical) <= top)
        assertTrue("bottom readout overflows", view.requiredBottomOverflowPx(source.width, logical) <= bottom)
    }
}
