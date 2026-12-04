// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.chaners.guiyuan.ui.glass

import top.yukonga.miuix.kmp.glass.GlassMotion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Measured in the scrolling content's logical coordinates; updated only by layout. */
internal class NavigationRailSlot {
    var left = 0f
    var top = 0f
    var width = 0f
    var height = 0f
}

/** One press and one pair of indicator springs for the entire panel/capsule lifetime. */
internal class NavigationRailInteraction(
    widths: List<Float>,
    val contentStart: Float,
    val endPadding: Float,
    selectedIndex: Int,
    private val scope: CoroutineScope,
) {
    var widths: List<Float> = widths
        private set
    val slots = List(widths.size) { NavigationRailSlot() }
    val rowInteractions = List(widths.size) { MutableInteractionSource() }
    private val starts = FloatArray(widths.size + 1).also { starts ->
        starts[0] = contentStart
        for (index in widths.indices) starts[index + 1] = starts[index] + widths[index]
    }
    val width: Float get() = starts.last() + endPadding
    val left = Animatable(starts[selectedIndex])
    val right = Animatable(starts[selectedIndex + 1])

    fun updateWidths(updated: List<Float>) {
        require(updated.size == slots.size)
        if (this.widths === updated) return
        this.widths = updated
        for (index in updated.indices) starts[index + 1] = starts[index] + updated[index]
    }

    var pressedIndex by mutableIntStateOf(-1)
        private set
    var releaseGeneration by mutableIntStateOf(0)
        private set
    var previewRow by mutableFloatStateOf(selectedIndex.toFloat())
        private set

    fun indexAt(x: Float, y: Float): Int {
        var nearest = -1
        var distance = Float.POSITIVE_INFINITY
        for (index in slots.indices) {
            val slot = slots[index]
            if (x < slot.left || x >= slot.left + slot.width || y < slot.top || y >= slot.top + slot.height) continue
            // Flying rows can cross. Prefer the visible slot centre, never the hidden icon column.
            val dx = (x - slot.left - slot.width / 2f) / slot.width.coerceAtLeast(1f)
            val dy = (y - slot.top - slot.height / 2f) / slot.height.coerceAtLeast(1f)
            val candidate = dx * dx + dy * dy
            if (candidate < distance) {
                nearest = index
                distance = candidate
            }
        }
        return nearest
    }

    fun positionAt(index: Int, x: Float): Float {
        val slot = slots[index]
        return starts[index] + ((x - slot.left) / slot.width.coerceAtLeast(1f)).coerceIn(0f, 1f) * widths[index]
    }

    fun indexAt(position: Float): Int = navigationSlotAt(position - contentStart, widths).toInt().coerceIn(widths.indices)

    fun press(index: Int) {
        pressedIndex = index
        previewRow = index.toFloat()
        settle(index)
    }

    fun release() {
        pressedIndex = -1
        releaseGeneration++
    }

    /** Smooth Y-axis destination preview inside the existing rail pointer state. */
    fun dragExpanded(y: Float) {
        if (slots.any { it.height <= 0f }) return
        val destination = liquidRailPreviewAt(y, slots.size) { index ->
            val slot = slots[index]
            slot.top + slot.height / 2f
        }
        previewRow = destination
        pressedIndex = destination.roundToInt().coerceIn(slots.indices)
    }

    fun settle(index: Int) {
        animate(starts[index], starts[index + 1])
    }

    fun drag(position: Float, grabOffset: Float, delta: Float, previousIndex: Int) {
        val index = indexAt(position)
        val chipWidth = navigationDragWidth(position - contentStart, widths)
        val travelStart = contentStart - endPadding
        val target = navigationDragTarget(
            left = position - grabOffset,
            width = chipWidth,
            minLeft = travelStart,
            maxRight = width,
            delta = delta,
            changedItem = index != previousIndex,
        )
        pressedIndex = index
        animate(target.left, target.right, target.leftSpring, target.rightSpring)
    }

    fun start(index: Int): Float = starts[index]

    private fun animate(
        start: Float,
        end: Float,
        leftSpring: SpringSpec<Float> = GlassMotion.edgeSpring(start <= left.value),
        rightSpring: SpringSpec<Float> = GlassMotion.edgeSpring(end > right.value),
    ) {
        if (left.targetValue != start) scope.launch { left.animateTo(start, leftSpring) }
        if (right.targetValue != end) scope.launch { right.animateTo(end, rightSpring) }
    }
}
