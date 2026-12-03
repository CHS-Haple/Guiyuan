package com.chaners.guiyuan.ui.screens

import com.chaners.guiyuan.settings.FontWeightSupport
import org.junit.Assert.assertEquals
import org.junit.Test

class NativeWeightSliderModelTest {
    @Test
    fun nativeDefaultDoesNotInventThirdDiscreteChoice() {
        val ui = FeatureWeightUi(
            NativeWeightRow.WIFI_STANDARD, true, FontWeightSupport.Discrete(listOf(400, 700)),
            400f..700f, null, "", 660,
        )
        val model = NativeWeightSliderModel.resolve(0, ui)
        assertEquals(listOf(400, 700), model.discreteValues)
        assertEquals(1f, model.position, 0f)
        assertEquals(400, model.storedValue(0f))
        assertEquals(0, model.storedValue(1f))
    }

    @Test
    fun ordinarySliderRetainsOriginalWeightValues() {
        val ui = FeatureWeightUi(
            NativeWeightRow.BATTERY, true, FontWeightSupport.Discrete(listOf(400, 700)),
            400f..700f, null, "",
        )
        val model = NativeWeightSliderModel.resolve(700, ui)
        assertEquals(700, model.storedValue(1f))
        assertEquals(400, model.storedValue(0.5f))
    }
}
