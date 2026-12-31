package com.chaners.guiyuan.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SliderTouchGateTest {
    @Test
    fun nativeThumbWindowAndEmptyTrackResolveInPhysicalCoordinates() {
        assertEquals(82 to 118, sliderThumbWindow(0.5f, 200, 28, 0.61f, false))
        assertEquals(39 to 75, sliderThumbWindow(0.25f, 200, 28, 0.61f, false))
        assertEquals(125 to 161, sliderThumbWindow(0.25f, 200, 28, 0.61f, true))
        assertEquals(0f, sliderTrackFraction(14f, 200, 28, false), 0.0001f)
        assertEquals(1f, sliderTrackFraction(186f, 200, 28, false), 0.0001f)
        assertEquals(0.25f, sliderTrackFraction(57f, 200, 28, false), 0.0001f)
        assertEquals(0.75f, sliderTrackFraction(57f, 200, 28, true), 0.0001f)
        assertEquals(0 to 28, sliderThumbWindow(0f, 28, 28, 0.61f, false))
    }

    @Test
    fun trackTapKeepsNativeStepsAndMagneticAnchors() {
        val range = NumericSliderRange(0f..100f, NumericSliderUnit.INTEGER, steps = 9)
        assertEquals(50f, sliderTapValue(0.46f, range), 0.0001f)
        assertEquals(100f, sliderTapValue(1.1f, range), 0.0001f)
        val magnet = range.copy(steps = 0, keyPoints = listOf(0f, 50f, 100f), magnetThreshold = 0.02f)
        assertEquals(50f, sliderTapValue(0.49f, magnet), 0.0001f)
        assertEquals(47f, sliderTapValue(0.47f, magnet), 0.0001f)
    }

    @Test
    fun emptyTrackTapCommitsOnlyOnUnconsumedRelease() {
        val down = touch(40f, 40f, true, false)
        val up = touch(41f, 40f, false)
        assertSame(up, tap(down, listOf(PointerEventPass.Main to up)))
        assertTrue(down.isConsumed)
        assertTrue(up.isConsumed)
    }

    @Test
    fun dragInEitherDirectionLeavesMovementUnconsumed() {
        for (move in listOf(touch(70f, 41f, true), touch(41f, 70f, true))) {
            val down = touch(40f, 40f, true, false)
            assertNull(tap(down, listOf(PointerEventPass.Main to move)))
            assertFalse(move.isConsumed)
        }
    }

    @Test
    fun ancestorCanCancelEvenBeforeSlop() {
        val down = touch(40f, 40f, true, false)
        val move = touch(41f, 41f, true)
        val claimed = touch(41f, 41f, true).apply { consume() }
        assertNull(tap(down, listOf(PointerEventPass.Main to move, PointerEventPass.Final to claimed)))
        assertFalse(move.isConsumed)
    }
}

class BatteryColorGestureTest {
    @Test
    fun paletteCursorIsTheOnlyContinuousDragStart() {
        val center = batteryPaletteCursor(180f, 50f, 200f, 100f)
        assertEquals(Offset(100f, 50f), center)
        assertEquals(Offset(3f, -4f), batteryPaletteGrab(Offset(103f, 46f), center, 24f))
        assertNull(batteryPaletteGrab(Offset(100f, 80f), center, 24f))
        assertEquals(Offset(200f, 100f), batteryPaletteCursor(360f, 100f, 200f, 100f))
    }

    @Test
    fun paletteTapClaimsDownBeforeSheetClickInterceptor() {
        val down = touch(40f, 40f, true, false)
        val release = touch(40f, 42f, false)
        val writes = mutableListOf<Pair<Color, Float>>()
        runScript(down, listOf(PointerEventPass.Main to release), sheetClickInterceptor = true) {
            trackPaletteGesture(down, Offset(180f, 50f)) { color, hue -> writes += color to hue }
        }
        assertTrue(down.isConsumed)
        assertTrue(release.isConsumed)
        assertEquals(listOf(batteryPaletteSample(release.position, 200, 200)), writes)
    }

    @Test
    fun paletteScrollDoesNotWriteColorEvenWithClaimedDown() {
        val down = touch(40f, 40f, true, false)
        val scroll = touch(40f, 70f, true)
        val writes = mutableListOf<Pair<Color, Float>>()
        runScript(down, listOf(PointerEventPass.Main to scroll), sheetClickInterceptor = true) {
            trackPaletteGesture(down, Offset(180f, 50f)) { color, hue -> writes += color to hue }
        }
        assertTrue(down.isConsumed)
        assertTrue(writes.isEmpty())
        assertFalse(scroll.isConsumed)
    }

    @Test
    fun paletteTapWithinCursorHitRegionStillSelectsPoint() {
        val point = Offset(106f, 105f)
        val down = pointer(point, point, true, false)
        val up = pointer(point, point, false, true)
        val writes = mutableListOf<Pair<Color, Float>>()
        runScript(down, listOf(PointerEventPass.Main to up), sheetClickInterceptor = true) {
            trackPaletteGesture(down, Offset(180f, 50f)) { color, hue -> writes += color to hue }
        }
        assertTrue(down.isConsumed)
        assertTrue(up.isConsumed)
        assertEquals(listOf(batteryPaletteSample(point, 200, 200)), writes)
    }

    @Test
    fun consumedCursorReleaseDoesNotWriteColor() {
        val point = Offset(106f, 105f)
        val down = pointer(point, point, true, false)
        val up = pointer(point, point, false, true).apply { consume() }
        val writes = mutableListOf<Pair<Color, Float>>()
        runScript(down, listOf(PointerEventPass.Main to up), sheetClickInterceptor = true) {
            trackPaletteGesture(down, Offset(180f, 50f)) { color, hue -> writes += color to hue }
        }
        assertTrue(writes.isEmpty())
    }

    @Test
    fun paletteThumbDragKeepsGrabOffsetAndOwnsMovement() {
        val selection = Offset(180f, 50f)
        val down = pointer(Offset(103f, 104f), Offset(103f, 104f), true, false)
        val move = pointer(Offset(123f, 114f), down.position, true, true)
        val up = pointer(move.position, move.position, false, true)
        val writes = mutableListOf<Pair<Color, Float>>()
        runScript(down, listOf(PointerEventPass.Main to move, PointerEventPass.Main to up)) {
            trackPaletteGesture(down, selection) { color, hue -> writes += color to hue }
        }
        assertTrue(move.isConsumed)
        assertEquals(listOf(batteryPaletteSample(Offset(120f, 110f), 200, 200)), writes)
    }
}

private fun touch(x: Float, y: Float, pressed: Boolean, previousPressed: Boolean = true) =
    pointer(Offset(x, y), Offset(40f, 40f), pressed, previousPressed)

private fun pointer(position: Offset, previous: Offset, pressed: Boolean, previousPressed: Boolean) =
    PointerInputChange(
        id = PointerId(0), uptimeMillis = 16, position = position, pressed = pressed,
        previousUptimeMillis = 0, previousPosition = previous,
        previousPressed = previousPressed, isInitiallyConsumed = false,
    )

private fun tap(
    down: PointerInputChange,
    events: List<Pair<PointerEventPass, PointerInputChange>>,
): PointerInputChange? = runScript(down, events) { awaitTrackTap(down) }

private fun <T> runScript(
    down: PointerInputChange,
    events: List<Pair<PointerEventPass, PointerInputChange>>,
    sheetClickInterceptor: Boolean = false,
    block: suspend AwaitPointerEventScope.() -> T,
): T {
    val scope = PointerScript(down, events, sheetClickInterceptor)
    var answer: Result<T>? = null
    block.startCoroutine(scope, object : Continuation<T> {
        override val context = EmptyCoroutineContext
        override fun resumeWith(result: Result<T>) {
            answer = result
        }
    })
    return requireNotNull(answer).getOrThrow()
}

private class PointerScript(
    private val down: PointerInputChange,
    events: List<Pair<PointerEventPass, PointerInputChange>>,
    private val sheetClickInterceptor: Boolean,
) : AwaitPointerEventScope, Density by Density(1f) {
    private var firstAwait = true
    private var parentClick = false
    private val pending = ArrayDeque(events)
    override val size = IntSize(200, 200)
    override var currentEvent = PointerEvent(listOf(down))
        private set
    override val viewConfiguration = object : ViewConfiguration {
        override val longPressTimeoutMillis = 500L
        override val doubleTapTimeoutMillis = 300L
        override val doubleTapMinTimeMillis = 40L
        override val touchSlop = 8f
    }

    override suspend fun awaitPointerEvent(pass: PointerEventPass): PointerEvent {
        if (firstAwait) {
            firstAwait = false
            // RC08 BottomSheetColumn runs detectTapGestures at the parent Main pass.
            // It claims an unconsumed down and skips downs already owned by the child.
            parentClick = sheetClickInterceptor && !down.isConsumed
            if (parentClick) down.consume()
            if (parentClick && pass == PointerEventPass.Final) return currentEvent
        }
        val (expected, change) = pending.removeFirst()
        assertEquals(expected, pass)
        if (parentClick && !change.pressed) change.consume()
        currentEvent = PointerEvent(listOf(change))
        return currentEvent
    }
}
