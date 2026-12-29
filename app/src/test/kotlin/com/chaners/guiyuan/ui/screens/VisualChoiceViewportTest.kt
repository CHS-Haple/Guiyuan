package com.chaners.guiyuan.ui.screens

import android.app.Application
import android.util.Size
import com.chaners.guiyuan.settings.ContentLayout
import com.chaners.guiyuan.settings.SignalDotArrangement
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.xposed.RenderView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class VisualChoiceViewportTest {
    @Test
    fun choicePreviewsKeepSandboxReadoutHeadroom() {
        val context = RuntimeEnvironment.getApplication()
        val density = context.resources.displayMetrics.density
        val source = Size(
            (PreviewReferenceSize.width.value * density).roundToInt(),
            (PreviewReferenceSize.height.value * density).roundToInt(),
        )
        val resources = PreviewSysUiResources(context)
        val choices = listOf(
            false to SignalDotArrangement.CURVED,
            false to SignalDotArrangement.HORIZONTAL,
            true to SignalDotArrangement.CURVED,
            true to SignalDotArrangement.HORIZONTAL,
            true to SignalDotArrangement.BOTH_SIDES,
        )
        for (layout in ContentLayout.entries) {
            for ((dual, arrangement) in choices) {
                val sample = PreviewSandboxUiState(
                    simCards = if (dual) PreviewSimCards.BOTH else PreviewSimCards.SIM1_ONLY,
                ).toRenderModel(resources, PreviewRenderOptions(dualSignalEnabled = dual))
                val view = RenderView(context, preview = true)
                view.setPreviewSourceSize(source)
                view.setScaleMobileTypeWithCanvas(true)
                view.layout(0, 0, 100, 84)
                view.syncPreviewViewport()
                view.setModel(sample)
                val logical = view.currentLogicalViewportHeightPx()
                val top = view.currentLogicalViewportTopInsetPx()
                val bottom = source.height - logical - top
                assertEquals(source.width, logical)
                assertTrue("$layout: missing readout margin", top > 0 && bottom > 0)
                view.setVisualCfg(VisualCfg(
                    layout = layout,
                    dualSignal = dual,
                    dualRowDotArrangement = if (dual) arrangement else SignalDotArrangement.BOTH_SIDES,
                    singleRowDotArrangement = if (dual) SignalDotArrangement.CURVED else arrangement,
                ))
                assertTrue("$layout/$arrangement: top readout overflows",
                    view.requiredTopOverflowPx(source.width, logical) <= top)
                assertTrue("$layout/$arrangement: bottom readout overflows",
                    view.requiredBottomOverflowPx(source.width, logical) <= bottom)
            }
        }
    }
}
