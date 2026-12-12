package com.chaners.guiyuan.ui.components.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val SelectionVisibilityThreshold = 0.001f

// Adapted from AndroidLiquidGlass and MIUIX's DampedDragAnimation example (Apache-2.0).
internal class LiquidDragMotion(
    private val scope: CoroutineScope,
    initialValue: Float,
    private val range: ClosedRange<Float>,
    private val canDrag: (Offset) -> Boolean,
    private val onStarted: LiquidDragMotion.(Offset) -> Unit,
    private val onStopped: LiquidDragMotion.() -> Unit,
    private val onCancelled: LiquidDragMotion.() -> Unit,
    private val onDrag: LiquidDragMotion.(Offset) -> Unit,
) {
    private val valueSpec = spring(1f, 1000f, SelectionVisibilityThreshold)
    private val velocitySpec = spring(0.5f, 300f, SelectionVisibilityThreshold * 10f)
    private val pressSpec = spring(1f, 1000f, 0.001f)
    private val scaleXSpec = spring(0.6f, 250f, 0.001f)
    private val scaleYSpec = spring(0.7f, 250f, 0.001f)

    // The UI gesture's requested destination is synchronous; Animatable schedules frames later.
    private var requestedValue = initialValue.coerceIn(range)
    private val valueAnim = Animatable(initialValue, SelectionVisibilityThreshold)
    private val velocityAnim = Animatable(0f, 5f)
    private val pressAnim = Animatable(0f, 0.001f)
    private val scaleXAnim = Animatable(1f, 0.001f)
    private val scaleYAnim = Animatable(1f, 0.001f)
    private val mutex = MutatorMutex()
    private val velocityTracker = VelocityTracker()
    private var releaseJob: Job? = null

    val value: Float get() = valueAnim.value
    val targetValue: Float get() = requestedValue
    val pressProgress: Float get() = pressAnim.value
    val scaleX: Float get() = scaleXAnim.value
    val scaleY: Float get() = scaleYAnim.value
    val velocity: Float get() = velocityAnim.value

    val modifier: Modifier =
        Modifier.pointerInput(this) {
            inspectLiquidDrag(
                onStart = { down ->
                    press()
                    onStarted(down.position)
                },
                onEnd = {
                    onStopped()
                    release()
                },
                onCancel = {
                    onCancelled()
                    release()
                },
            ) { change, dragAmount ->
                if (canDrag(change.position) && canDrag(change.previousPosition)) {
                    onDrag(dragAmount)
                }
            }
        }

    fun press() {
        releaseJob?.cancel()
        velocityTracker.resetTracking()
        animatePress(pressed = true)
    }

    fun release() {
        releaseJob?.cancel()
        releaseJob = scope.launch {
            withFrameNanos { }
            if (value != targetValue) {
                val threshold = (range.endInclusive - range.start) * 0.025f
                snapshotFlow { valueAnim.value }
                    .filter { abs(it - valueAnim.targetValue) < threshold }
                    .first()
            }
            animatePress(pressed = false)
        }
    }

    // Retarget the existing springs directly so interruption retains their current velocity.
    // The release job only waits for selection settle; it does not own the springs.
    private fun animatePress(pressed: Boolean) {
        val progress = if (pressed) 1f else 0f
        val scale = if (pressed) LiquidFeedbackSpec.PressedLensScale else 1f
        scope.launch(start = CoroutineStart.UNDISPATCHED) { pressAnim.animateTo(progress, pressSpec) }
        scope.launch(start = CoroutineStart.UNDISPATCHED) { scaleXAnim.animateTo(scale, scaleXSpec) }
        scope.launch(start = CoroutineStart.UNDISPATCHED) { scaleYAnim.animateTo(scale, scaleYSpec) }
    }

    fun updateValue(value: Float) {
        val target = value.coerceIn(range)
        if (target == requestedValue) return
        requestedValue = target
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            valueAnim.animateTo(target, valueSpec) {
                updateVelocity()
            }
            // Only a completed position animation clears its final velocity sample.
            velocityAnim.snapTo(0f)
        }
    }

    fun animateToValue(value: Float) {
        val target = value.coerceIn(range)
        requestedValue = target
        scope.launch {
            mutex.mutate {
                press()
                launch { valueAnim.animateTo(target, valueSpec) }
                if (velocity != 0f) {
                    launch { velocityAnim.animateTo(0f, velocitySpec) }
                }
                release()
            }
        }
    }

    private fun updateVelocity() {
        velocityTracker.addPosition(
            android.os.SystemClock.uptimeMillis(),
            Offset(value, 0f),
        )
        val width = range.endInclusive - range.start
        val target = if (width == 0f) 0f else velocityTracker.calculateVelocity().x / width
        scope.launch(start = CoroutineStart.UNDISPATCHED) { velocityAnim.snapTo(target) }
    }
}
