package com.chaners.guiyuan.xposed

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.util.Size
import android.view.View
import android.view.animation.AnimationUtils
import android.view.animation.Interpolator
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.performance.ModelSurface
import com.chaners.guiyuan.xposed.battery.BatteryColorPolicy
import com.chaners.guiyuan.xposed.network.CenterIndicator

internal class RenderView(
    context: Context,
    private val callbacks: Callbacks? = null,
    private val preview: Boolean = false,
    initialDiagnosticSurface: ModelSurface? = null,
) : View(context) {
    // One immutable callback route per rendering generation; no retained global observer.
    internal class Callbacks(
        val onDrawn: ((View) -> Unit)? = null,
        val onModelDrawn: ((RenderModel) -> Unit)? = null,
        val onShownChanged: ((View) -> Unit)? = null,
        val onStateRendered: ((
            latencyMs: Long,
            committedOnMainThread: Boolean,
            sample: RuntimeRenderLatencySample?,
        ) -> Unit)? = null,
        val onNativeConfigurationChanged: (() -> Unit)? = null,
    )

    private val painter = StatusPainter(context, preview = preview)
    private val centerEnterInterpolator: Interpolator =
        AnimationUtils.loadInterpolator(
            context,
            android.R.interpolator.linear_out_slow_in,
        )
    private val centerExitInterpolator: Interpolator =
        AnimationUtils.loadInterpolator(
            context,
            android.R.interpolator.fast_out_linear_in,
        )

    @Volatile
    private var model: RenderModel? = null

    @Volatile
    private var diagnosticSurface: ModelSurface? = initialDiagnosticSurface

    internal fun setDiagnosticSurface(surface: ModelSurface) {
        diagnosticSurface = surface
    }

    private var previousCenterIndicator: CenterIndicator? = null
    private var centerTransitionFraction = 1f
    private var centerTransitionAnimator: ValueAnimator? = null

    @Volatile
    private var tintState: TintState? = null

    @Volatile
    private var visual = VisualCfg()

    // Color preferences depend on configuration, not on each animation frame.
    private var colorPrefsSource = visual
    private var colorPrefs = BatteryColorPolicy.preferencesFor(visual)
    private var colorCache: ColorCache? = null

    @Volatile
    private var logicalViewportWidthPx: Int = 0

    @Volatile
    private var logicalViewportHeightPx: Int = 0

    @Volatile
    private var logicalViewportTopInsetPx: Int = 0

    @Volatile
    private var scaleMobileTypeWithCanvas = false

    // Preview-only virtual canvas; the View remains at its final pixel size.
    private var previewSourceSize: Size? = null

    @Volatile
    private var pendingStateUptimeMs: Long = 0

    @Volatile
    private var pendingStateCommittedOnMainThread: Boolean = false

    @Volatile
    private var pendingTrace: RuntimeRenderTrace? = null

    @Volatile
    private var pendingModelCommittedNanos: Long = 0L

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false)
    }

    fun setModel(
        model: RenderModel?,
        trace: RuntimeRenderTrace? = null,
    ) {
        if (this.model == model) {
            return
        }

        val previousModel = this.model
        this.model = model
        if (callbacks?.onStateRendered != null) {
            pendingStateUptimeMs = SystemClock.uptimeMillis()
            pendingStateCommittedOnMainThread =
                Looper.myLooper() === Looper.getMainLooper()
            pendingTrace = trace
            pendingModelCommittedNanos =
                if (trace == null) {
                    0L
                } else {
                    SystemClock.elapsedRealtimeNanos()
                }
        }

        val previousCenter = previousModel?.centerIndicator
        val nextCenter = model?.centerIndicator
        if (Looper.myLooper() === Looper.getMainLooper()) {
            applyCenterTransitionPolicy(
                previous = previousCenter,
                current = nextCenter,
            )
        } else {
            post {
                if (this.model?.centerIndicator == nextCenter) {
                    applyCenterTransitionPolicy(
                        previous = previousCenter,
                        current = nextCenter,
                    )
                }
            }
        }

        requestRedraw(RedrawOrigin.MODEL)
    }

    fun setTintState(state: TintState) {
        if (tintState == state) {
            return
        }
        tintState = state
        requestRedraw(RedrawOrigin.TINT)
    }

    fun setVisualCfg(next: VisualCfg) {
        if (preview) painter.updatePreviewTypography(next.typography)
        if (visual == next) {
            return
        }
        visual = next
        requestRedraw(RedrawOrigin.VISUAL)
    }

    fun setScaleMobileTypeWithCanvas(enabled: Boolean) {
        if (scaleMobileTypeWithCanvas == enabled) {
            return
        }
        scaleMobileTypeWithCanvas = enabled
        requestRedraw(RedrawOrigin.VIEWPORT)
    }

    fun setPreviewSourceSize(size: Size?) {
        if (!preview || previewSourceSize == size) return
        previewSourceSize = size?.takeIf { it.width > 0 && it.height > 0 }
        syncPreviewViewport()
        requestRedraw(RedrawOrigin.VIEWPORT)
    }

    fun syncPreviewViewport() {
        if (!preview || width <= 0 || height <= 0) return
        val sourceWidth = previewSourceSize?.width ?: width
        val sourceHeight = previewSourceSize?.height ?: height
        val logicalSize = minOf(sourceWidth, sourceHeight)
        setLogicalViewport(
            widthPx = sourceWidth,
            heightPx = logicalSize,
            topInsetPx = (sourceHeight - logicalSize).coerceAtLeast(0) / 2,
        )
    }

    fun setLogicalViewport(
        widthPx: Int,
        heightPx: Int,
        topInsetPx: Int,
    ) {
        val resolvedWidth = widthPx.coerceAtLeast(0)
        val resolvedHeight = heightPx.coerceAtLeast(0)
        val resolvedTopInset = topInsetPx.coerceAtLeast(0)
        if (
            logicalViewportWidthPx == resolvedWidth &&
            logicalViewportHeightPx == resolvedHeight &&
            logicalViewportTopInsetPx == resolvedTopInset
        ) {
            return
        }
        logicalViewportWidthPx = resolvedWidth
        logicalViewportHeightPx = resolvedHeight
        logicalViewportTopInsetPx = resolvedTopInset
        requestRedraw(RedrawOrigin.VIEWPORT)
    }

    fun currentLogicalViewportWidthPx(): Int =
        logicalViewportWidthPx.takeIf { it > 0 } ?: width

    fun currentLogicalViewportHeightPx(): Int =
        logicalViewportHeightPx.takeIf { it > 0 } ?: height

    fun currentLogicalViewportTopInsetPx(): Int =
        logicalViewportTopInsetPx.coerceAtLeast(0)

    fun requiredTopOverflowPx(
        logicalWidthPx: Int,
        logicalHeightPx: Int,
    ): Int {
        val current = model ?: return 0
        return painter.requiredTopOverflowPx(
            width = logicalWidthPx,
            height = logicalHeightPx,
            model = current,
            visual = this.visual,
            previousCenterIndicator = previousCenterIndicator,
            // Reserve both full endpoints so the animated glyph is not clipped.
            centerExitAmount = 1f,
            centerEnterAmount = 1f,
            scaleMobileTypeWithCanvas = scaleMobileTypeWithCanvas,
        )
    }

    fun requiredBottomOverflowPx(
        logicalWidthPx: Int,
        logicalHeightPx: Int,
    ): Int {
        val current = model ?: return 0
        return painter.requiredBottomOverflowPx(
            width = logicalWidthPx,
            height = logicalHeightPx,
            model = current,
            visual = visual,
            previousCenterIndicator = previousCenterIndicator,
            scaleMobileTypeWithCanvas = scaleMobileTypeWithCanvas,
        )
    }

    fun clearPendingLatency() {
        pendingStateUptimeMs = 0L
        pendingTrace = null
        pendingModelCommittedNanos = 0L
    }

    private fun applyCenterTransitionPolicy(
        previous: CenterIndicator?,
        current: CenterIndicator?,
    ) {
        when (
            CenterTransitionPolicy.decide(
                previous = previous,
                current = current,
                activeSource = previousCenterIndicator,
                transitionRunning = centerTransitionAnimator != null,
            )
        ) {
            CenterTransitionPolicy.Decision.START ->
                startCenterTransition(checkNotNull(previous))

            CenterTransitionPolicy.Decision.KEEP -> {
                if (!preview) PerformanceActivityCounters.directTransitionInvalidation()
                invalidate()
            }

            CenterTransitionPolicy.Decision.SNAP ->
                cancelCenterTransition()
        }
    }

    private fun startCenterTransition(previous: CenterIndicator) {
        centerTransitionAnimator?.cancel()
        previousCenterIndicator = previous
        centerTransitionFraction = 0f

        centerTransitionAnimator =
            ValueAnimator
                .ofFloat(0f, 1f)
                .apply {
                    duration = CENTER_TRANSITION_DURATION_MS
                    addUpdateListener { animator ->
                        centerTransitionFraction =
                            (animator.animatedValue as Float)
                                .coerceIn(0f, 1f)
                        if (!preview) PerformanceActivityCounters.directTransitionInvalidation()
                        invalidate()
                    }
                    addListener(
                        object : AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: Animator) {
                                if (centerTransitionAnimator === animation) {
                                    centerTransitionAnimator = null
                                    previousCenterIndicator = null
                                    centerTransitionFraction = 1f
                                    if (!preview) PerformanceActivityCounters.directTransitionInvalidation()
                                    invalidate()
                                }
                            }
                        },
                    )
                    start()
                }
    }

    private fun cancelCenterTransition() {
        centerTransitionAnimator?.cancel()
        centerTransitionAnimator = null
        previousCenterIndicator = null
        centerTransitionFraction = 1f
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        painter.clearNativeResources()
        callbacks?.onShownChanged?.invoke(this)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        callbacks?.onShownChanged?.invoke(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        painter.clearNativeResources()
        if (preview) painter.updatePreviewTypography(visual.typography)
        callbacks?.onNativeConfigurationChanged?.invoke()
        requestRedraw(RedrawOrigin.VISUAL)
    }

    override fun onDetachedFromWindow() {
        cancelCenterTransition()
        super.onDetachedFromWindow()
    }

    internal fun recordVisibilityRedraw(revealed: Boolean) {
        if (!preview) PerformanceActivityCounters.visibilityRedraw(revealed)
    }

    private fun requestRedraw(origin: RedrawOrigin) {
        if (!preview) PerformanceActivityCounters.redrawRequested(origin)
        if (Looper.myLooper() === Looper.getMainLooper()) {
            invalidate()
        } else {
            postInvalidateOnAnimation()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val current = model ?: return
        val tint = tintState ?: return
        val currentVisual = visual
        if (currentVisual !== colorPrefsSource) {
            colorPrefs = BatteryColorPolicy.preferencesFor(currentVisual)
            colorPrefsSource = currentVisual
        }

        if (preview) {
            drawCurrentModel(canvas, current, tint, currentVisual)
        } else {
            PerformanceActivityCounters.measureDraw(diagnosticSurface) { drawCurrentModel(canvas, current, tint, currentVisual) }
        }
        callbacks?.onModelDrawn?.invoke(current)
        callbacks?.onDrawn?.invoke(this)
        reportDrawLatency()
    }

    // Only canvas presentation belongs here; callbacks and latency reporting
    // remain with onDraw so the post-render lifecycle and event order do not move.
    private fun drawCurrentModel(
        canvas: Canvas,
        current: RenderModel,
        tint: TintState,
        currentVisual: VisualCfg,
    ) {
        val transitionFraction =
            centerTransitionFraction.coerceIn(0f, 1f)
        val logicalWidth = currentLogicalViewportWidthPx()
        val logicalHeight = currentLogicalViewportHeightPx()
        val logicalTopInset = currentLogicalViewportTopInsetPx()
        val viewportSave = canvas.save()
        if (preview) {
            previewSourceSize?.let { source ->
                val scale = minOf(
                    width.toFloat() / source.width,
                    height.toFloat() / source.height,
                )
                canvas.translate(
                    (width - source.width * scale) / 2f,
                    (height - source.height * scale) / 2f,
                )
                canvas.scale(scale, scale)
            }
        }
        if (logicalTopInset > 0) {
            canvas.translate(0f, logicalTopInset.toFloat())
        }
        val colors = resolveRenderColors(current, tint, currentVisual)

        painter.draw(
            canvas = canvas,
            width = logicalWidth,
            height = logicalHeight,
            model = current,
            colors = colors,
            opacity = 1f,
            visual = currentVisual,
            previousCenterIndicator = previousCenterIndicator,
            centerExitAmount =
                1f -
                    centerExitInterpolator
                        .getInterpolation(transitionFraction),
            centerEnterAmount =
                centerEnterInterpolator
                    .getInterpolation(transitionFraction),
            scaleMobileTypeWithCanvas = scaleMobileTypeWithCanvas,
        )
        canvas.restoreToCount(viewportSave)
    }

    private fun resolveRenderColors(
        current: RenderModel,
        tint: TintState,
        currentVisual: VisualCfg,
    ): RenderColors =
        colorCache
            ?.takeIf { cache ->
                cache.model === current &&
                    cache.tint === tint &&
                    cache.visual === currentVisual
            }?.colors
            ?: ColorPolicy.resolve(
                model = current,
                tintState = tint,
                visualSettings = currentVisual,
                batteryColorPreferences = colorPrefs,
            ).also { resolved ->
                colorCache = ColorCache(current, tint, currentVisual, resolved)
            }

    private fun reportDrawLatency() {
        val report = callbacks?.onStateRendered ?: return
        val committedAt = pendingStateUptimeMs
        if (committedAt != 0L) {
            pendingStateUptimeMs = 0L
            val trace = pendingTrace
            val modelCommittedNanos = pendingModelCommittedNanos
            pendingTrace = null
            pendingModelCommittedNanos = 0L
            val sample =
                if (trace != null && modelCommittedNanos != 0L) {
                    RuntimeRenderLatencySample.from(
                        trace = trace,
                        modelCommittedNanos = modelCommittedNanos,
                        drawNanos = SystemClock.elapsedRealtimeNanos(),
                        committedOnMainThread = pendingStateCommittedOnMainThread,
                    )
                } else {
                    null
                }
            report(
                (SystemClock.uptimeMillis() - committedAt).coerceAtLeast(0L),
                pendingStateCommittedOnMainThread,
                sample,
            )
        }
    }

    // Only state inputs affect colors; motion interpolators do not.
    private class ColorCache(
        val model: RenderModel,
        val tint: TintState,
        val visual: VisualCfg,
        val colors: RenderColors,
    )

    private companion object {
        const val CENTER_TRANSITION_DURATION_MS = 100L
    }
}
