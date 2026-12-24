package com.chaners.guiyuan.xposed

import android.graphics.Rect
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.ViewParent
import com.chaners.guiyuan.xposed.battery.BatterySemanticState
import com.chaners.guiyuan.settings.FeatureCfg
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.performance.ModelSurface
import com.chaners.guiyuan.performance.OwnedWorkPath
import com.chaners.guiyuan.xposed.prefs.FeaturePrefsOwner
import com.chaners.guiyuan.xposed.prefs.VisualPrefsOwner
import com.chaners.guiyuan.xposed.network.CenterIndicator
import com.chaners.guiyuan.xposed.network.SysUiCarrierMetrics
import java.lang.ref.WeakReference

internal object HomeRenderSession {
    private const val BATTERY_CONTAINER_CLASS_NAME =
        "com.android.systemui.statusbar.views.MiuiStatusBatteryContainer"
    private const val BATTERY_VIEW_CLASS_NAME =
        "com.android.systemui.statusbar.views.MiuiBatteryMeterView"
    private const val STATUS_ICON_CONTAINER_CLASS_NAME =
        "com.android.systemui.statusbar.views.MiuiStatusIconContainer"

    private const val SOURCE_NATIVE_PRE_DRAW = "native-pre-draw"

    private var current: Session? = null
    private val retirement = RetirementGate<Session>()

    private fun stop(
        session: Session,
        removeVisual: Boolean = true,
        notifyReadinessOnStop: Boolean = true,
    ) {
        retirement.release(session) {
            session.stop(removeVisual, notifyReadinessOnStop)
            0
        }
    }

    // Callbacks remain bound to the attaching generation; no new runtime writer.
    internal class Sinks(
        val onEvent: (String) -> Unit,
        val onLatencySample: ((RuntimeRenderLatencySample) -> Unit)? = null,
        val isDetailedDiagnosticsEnabled: () -> Boolean = { true },
        val onPresentationReadinessChanged: ((Boolean, String) -> Unit)? = null,
        val onHomeFrameDrawn: (() -> Unit)? = null,
        val onBatteryDrawn: ((RenderModel, Long) -> Unit)? = null,
        val onNativeConfigurationChanged: (() -> Unit)? = null,
    )

    /** Resolved host identity is transient; Session retains only weak references. */
    private class HomeNativeViews(
        val host: ViewGroup,
        val batteryContainer: ViewGroup,
        val statusIcons: ViewGroup,
        val batteryView: ViewGroup,
        val batteryCarrier: View,
    )

    /** Initial native/feature facts are sampled once at attachment, never replayed as live state. */
    private class HomeSessionSeed(
        val controlCenterAllowsHome: Boolean,
        val tintState: TintState?,
        val allowLiveTintSeed: Boolean,
        val featureEnabled: Boolean,
    )

    @Synchronized
    fun attach(
        host: Any,
        sinks: Sinks,
        initialControlCenterAllowsHome: Boolean = true,
        initialTintState: TintState? = null,
        allowLiveTintSeed: Boolean = true,
    ): String? {
        if (retirement.pending != null) return "home-render-release-incomplete"
        val hostView = host as? ViewGroup
            ?: return "host-not-view-group"
        val batteryContainer = hostView.directNativeChild(BATTERY_CONTAINER_CLASS_NAME) as? ViewGroup
            ?: return "battery-container-missing"
        val statusIcons = batteryContainer.directNativeChild(STATUS_ICON_CONTAINER_CLASS_NAME) as? ViewGroup
            ?: return "status-icons-missing"
        val batteryView = batteryContainer.directNativeChild(BATTERY_VIEW_CLASS_NAME) as? ViewGroup
            ?: return "battery-view-missing"
        val batteryCarrier =
            SysUiCarrierMetrics.resolveView(batteryView)
                ?: return "battery-core-carrier-missing"

        val moveContract = SysUiPresentationOwner.homeMoveContract()
            ?: return "home-native-move-contract-unavailable"
        val native = HomeNativeViews(hostView, batteryContainer, statusIcons, batteryView, batteryCarrier)
        val existing = current
        if (existing?.matches(native) == true) {
            existing.update(StatusStateStore.snapshot())
            return null
        }

        existing?.let { stop(it) }
        val seed = HomeSessionSeed(
            controlCenterAllowsHome = initialControlCenterAllowsHome,
            tintState = initialTintState,
            allowLiveTintSeed = allowLiveTintSeed,
            featureEnabled = FeaturePrefsOwner.current().enabled,
        )
        val session = Session(native = native, sinks = sinks, seed = seed, moveContract = moveContract)
        current = session
        session.start()
        session.update(StatusStateStore.snapshot())
        return null
    }

    // These calls are scoped to the existing native onLayout transaction.
    // Never call the native gate ourselves or retain a decision across frames.
    internal fun <T> observeNativeLayout(group: ViewGroup, block: () -> T): T {
        val session = current
        return if (Looper.myLooper() === Looper.getMainLooper() && session?.ownsStatusIcons(group) == true) {
            session.observeNativeLayout(block)
        } else {
            block()
        }
    }

    internal fun recordNativeMoveGate(group: ViewGroup, allowed: Boolean) {
        val session = current
        if (Looper.myLooper() === Looper.getMainLooper() && session?.ownsStatusIcons(group) == true) {
            session.recordNativeMoveGate(allowed)
        }
    }

    @Synchronized
    fun onState(
        snapshot: StatusStateStore.Snapshot,
        trace: RuntimeRenderTrace? = null,
    ) {
        current?.update(snapshot, trace)
    }

    @Synchronized
    fun onPresentationStateChanged(trace: RuntimeRenderTrace? = null) {
        current?.update(StatusStateStore.snapshot(), trace)
    }

    @Synchronized
    fun onTintUpdate(update: SysUiTintSource.TintUpdate) {
        current?.updateTint(update)
    }

    @Synchronized
    fun onStatusIconTintUpdate(statusIconTint: Int?) {
        current?.updateStatusIconTint(statusIconTint)
    }

    @Synchronized
    fun onFeatureCfgChanged(cfg: FeatureCfg) {
        current?.setFeatureEnabled(cfg.enabled)
    }

    @Synchronized
    fun onVisualCfgChanged(visual: VisualCfg) {
        current?.updateVisualCfg(visual)
    }

    @Synchronized
    fun onControlCenterAuthorityChanged(homeEligible: Boolean) {
        current?.updateControlCenterHomeEligibility(
            homeEligible = homeEligible,
            source = "source-availability",
        )
    }

    @Synchronized
    fun isOverlayShown(): Boolean = current?.isOverlayShown() == true

    // Native owner readiness is insufficient during scene return: the Home
    // projection must also have valid live content and actual visibility.
    @Synchronized
    fun canDrawHome(): Boolean = current?.canDrawHome() == true

    @Synchronized
    fun visibilityWitness(): String = current?.visibilityWitness() ?: "home-session-unbound"

    @Synchronized
    fun setNativeHandoffActive(active: Boolean) {
        current?.setNativeHandoffActive(active)
    }

    @Synchronized
    fun currentTintState(): TintState? = current?.currentTintState()

    @Synchronized
    fun currentTransitionSourceWitness(): TransitionSourceWitness? =
        current?.transitionSourceWitness()

    @Synchronized
    fun detach(
        preserveVisual: Boolean = false,
        notifyReadinessOnStop: Boolean = true,
    ) {
        val session = current ?: retirement.pending ?: return
        stop(
            session,
            removeVisual = !preserveVisual,
            notifyReadinessOnStop = notifyReadinessOnStop,
        )
        if (current === session) current = null
    }

    internal fun resolveOverlayVisible(
        featureEnabled: Boolean,
        controlCenterAllowsHome: Boolean,
        nativeHandoffActive: Boolean,
    ): Boolean =
        featureEnabled &&
            controlCenterAllowsHome &&
            !nativeHandoffActive

    // Home's ViewGroupOverlay sits outside the native icon group's fade/hide chain.
    // Project that read-only chain without following the Battery view's independent fade.
    internal fun nativeStatusIconOpacity(
        carrierShown: Boolean,
        carrierAlpha: Float,
        iconGroupShown: Boolean,
        iconGroupAlpha: Float,
    ): Float {
        if (!carrierShown || !iconGroupShown ||
            !carrierAlpha.isFinite() || !iconGroupAlpha.isFinite()
        ) return 0f
        return carrierAlpha.coerceIn(0f, 1f) * iconGroupAlpha.coerceIn(0f, 1f)
    }

    // A child onLayout can run before SystemUI's parent finishes its traversal.
    // Retire an already verified Home owner only on actual detach, or at the
    // complete native pre-draw boundary after pending layout has settled.
    internal fun shouldRetireUnresolvedAnchor(
        wasReady: Boolean,
        hostAttached: Boolean,
        carrierAttached: Boolean,
        nativePreDraw: Boolean,
        layoutPending: Boolean,
    ): Boolean =
        wasReady &&
            (!hostAttached || !carrierAttached || (nativePreDraw && !layoutPending))

    internal data class InitialTintSeed(
        val state: TintState,
        val source: String,
    )

    internal fun resolveInitialTintSeed(
        transferred: TintState?,
        allowLiveSeed: Boolean,
        liveState: () -> TintState?,
    ): InitialTintSeed? {
        val transferredValid =
            transferred?.takeIf { it.isVisible }
        if (transferredValid != null) {
            return InitialTintSeed(
                state = transferredValid,
                source = "hotReloadTransfer",
            )
        }
        if (!allowLiveSeed) {
            return null
        }

        val liveValid =
            liveState()
                ?.takeIf { it.isVisible }
                ?: return null
        return InitialTintSeed(
            state = liveValid,
            source = "seed",
        )
    }


    private class Session(
        native: HomeNativeViews,
        private val sinks: Sinks,
        seed: HomeSessionSeed,
        moveContract: HomeNativeMoveContract,
    ) : View.OnAttachStateChangeListener {
        private val initialTintState = seed.tintState
        private val allowLiveTintSeed = seed.allowLiveTintSeed
        private val host = WeakReference(native.host)
        private val batteryContainer = WeakReference(native.batteryContainer)
        private val statusIcons = WeakReference(native.statusIcons)
        private val batteryView = WeakReference(native.batteryView)
        private val batteryCarrier = WeakReference(native.batteryCarrier)
        private var lastCompletedDrawElapsedRealtimeMs = 0L
        private var lastDrawnCharging: Boolean? = null
        private var lastDrawnBatterySemantic: BatterySemanticState? = null
        private val probeView =
            RenderView(
                context = native.host.context,
                initialDiagnosticSurface = ModelSurface.HOME,
                callbacks = RenderView.Callbacks(
                    onNativeConfigurationChanged = {
                        if (HomeRenderSession.current === this) {
                            sinks.onNativeConfigurationChanged?.invoke()
                        }
                    },
                    // Passive draw witness: the Overlay child may report isShown=false
                    // even when the native host actually dispatches its overlay.
                    onModelDrawn = { drawn ->
                        if (HomeRenderSession.current === this &&
                            (drawn.charging != lastDrawnCharging ||
                                drawn.batterySemanticState != lastDrawnBatterySemantic)
                        ) {
                            lastDrawnCharging = drawn.charging
                            lastDrawnBatterySemantic = drawn.batterySemanticState
                            val drawElapsedMs = SystemClock.elapsedRealtime()
                            SysUiPresentationRuntime.emitPassiveDiagnostic {
                                sinks.onBatteryDrawn?.invoke(drawn, drawElapsedMs)
                            }
                        }
                    },
                    onDrawn = {
                        lastCompletedDrawElapsedRealtimeMs = SystemClock.elapsedRealtime()
                        if (
                            !homeFrameDrawnAfterPanel &&
                            HomeRenderSession.current === this &&
                            resolveOverlayVisible(
                                featureEnabled, controlCenterAllowsHome, nativeHandoffActive,
                            ) &&
                            modelReady &&
                            tintReady &&
                            layoutReady &&
                            this@Session.host.get()?.isShown == true
                        ) {
                            homeFrameDrawnAfterPanel = true
                            sinks.onHomeFrameDrawn?.invoke()
                        }
                    },
                    onStateRendered = { latencyMs, committedOnMainThread, sample ->
                        if (sample != null && sinks.onLatencySample != null) {
                            SysUiPresentationRuntime.emitPassiveDiagnostic {
                                sinks.onLatencySample.invoke(sample)
                            }
                        } else {
                            emitEvent {
                                "homeRenderLatency stateToDrawMs=" + latencyMs +
                                    " commitMainThread=" + committedOnMainThread +
                                    " scheduling=sameFramePreferred"
                            }
                        }
                    },
                ),
            )
        private val renderController = RenderController(probeView)
        private var readyLogged = false
        private var layoutLogged = false
        private var deferredStateLogged = false
        private var rejectedTintLogged = false
        private var nativeTintObserved = false
        // Home eligibility follows native CC ownership independently of the
        // separate QS_FAKE projection readiness.
        private var controlCenterAllowsHome = seed.controlCenterAllowsHome
        // All current Home attachments enter native handoff; later coordinator updates remain authoritative.
        private var nativeHandoffActive = true
        private var featureEnabled = seed.featureEnabled
        private var modelReady = false
        private var tintReady = false
        private var layoutReady = false
        private var lastPresentationReady = false
        private var homeFrameDrawnAfterPanel = false
        private val anchorRect = Rect()
        private val observedAnchorRect = Rect()
        private val carrierWindowLocation = IntArray(2)
        private val hostWindowLocation = IntArray(2)
        private var nativeDrawObserver: ViewTreeObserver? = null
        private var deferredNativeAnchor = false
        private val nativeMove = moveContract.bind(probeView)
        private val moveReceipt = HomeLayoutMoveReceipt()
        private var moveFailed = false
        private var anchorHostLeft = 0
        private var anchorParent = WeakReference<ViewParent>(null)
        private var anchorDirection = View.LAYOUT_DIRECTION_LTR

        fun ownsStatusIcons(group: ViewGroup): Boolean = statusIcons.get() === group

        fun <T> observeNativeLayout(block: () -> T): T = moveReceipt.observeLayout(block)

        fun recordNativeMoveGate(allowed: Boolean) = moveReceipt.record(allowed)

        private fun canFollowNativeMove(): Boolean =
            !moveFailed && layoutReady && featureEnabled && controlCenterAllowsHome &&
                !nativeHandoffActive && probeView.visibility == View.VISIBLE

        private fun syncNativeIconOpacity() {
            val carrier = batteryContainer.get()
            val iconGroup = statusIcons.get()
            val nativeOpacity = nativeStatusIconOpacity(
                carrierShown = carrier?.isShown == true,
                carrierAlpha = carrier?.alpha ?: 0f,
                iconGroupShown = iconGroup?.isShown == true,
                iconGroupAlpha = iconGroup?.alpha ?: 0f,
            )
            if (probeView.alpha != nativeOpacity) probeView.alpha = nativeOpacity
        }

        private fun anchorFrameChanged(overlayHost: View): Boolean =
            anchorHostLeft != overlayHost.left || anchorParent.get() !== overlayHost.parent ||
                anchorDirection != overlayHost.layoutDirection

        // The privacy-sensitive icons group can relayout without its parent.
        // Listen on all three native Views, with a separate receipt for each View.
        private val nativeLayoutListener =
            View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                // Child layout callbacks are not evidence that the whole
                // native status-bar frame has finished. An initial recovery
                // cutover happens at the native pre-draw boundary instead.
                if (layoutReady && !canFollowNativeMove()) layoutProbe()
            }
        // SystemUI may translate the carrier during a Control Center rotation
        // without changing this host's measured size or firing onLayout.
        // Read native geometry before drawing; only a changed anchor writes
        // our own overlay bounds.
        private val nativeDrawListener =
            ViewTreeObserver.OnPreDrawListener {
                if (
                    featureEnabled && !moveFailed &&
                    this@Session.host.get()?.isAttachedToWindow == true
                ) {
                    syncNativeIconOpacity()
                    val resolved = resolveNativeAnchor(observedAnchorRect)
                    val frameChanged = this@Session.host.get()?.let(::anchorFrameChanged) == true
                    // Recheck an interrupted native layout even when the
                    // previous invalidation already yielded to native.
                    // The old nativeHandoffActive guard stranded that path
                    // until a later, unrelated onLayout callback.
                    if (!resolved || !layoutReady || observedAnchorRect != anchorRect || frameChanged) {
                        layoutProbe(SOURCE_NATIVE_PRE_DRAW)
                    } else {
                        // No new target: retire this receipt without touching the View
                        // or restarting an existing native MOVE.
                        moveReceipt.take()
                    }
                }
                true
            }

        private fun registerNativeDrawListener() {
            val observer = host.get()
                ?.takeIf { it.isAttachedToWindow }
                ?.viewTreeObserver
                ?.takeIf { it.isAlive }
                ?: return
            if (nativeDrawObserver === observer) return
            unregisterNativeDrawListener()
            nativeDrawObserver = observer
            observer.addOnPreDrawListener(nativeDrawListener)
        }

        private fun unregisterNativeDrawListener() {
            nativeDrawObserver?.let { observer ->
                if (observer.isAlive) observer.removeOnPreDrawListener(nativeDrawListener)
            }
            nativeDrawObserver = null
        }

        fun matches(native: HomeNativeViews): Boolean =
            this.host.get() === native.host &&
                this.batteryContainer.get() === native.batteryContainer &&
                this.statusIcons.get() === native.statusIcons &&
                this.batteryView.get() === native.batteryView &&
                this.batteryCarrier.get() === native.batteryCarrier

        fun start() {
            val overlayHost = host.get() ?: return
            val nativeContainer = batteryContainer.get() ?: return
            val battery = batteryView.get() ?: return
            val carrier = batteryCarrier.get() ?: return

            overlayHost.addOnAttachStateChangeListener(this)
            overlayHost.addOnLayoutChangeListener(nativeLayoutListener)
            nativeContainer.addOnLayoutChangeListener(nativeLayoutListener)
            battery.addOnLayoutChangeListener(nativeLayoutListener)
            carrier.addOnLayoutChangeListener(nativeLayoutListener)
            statusIcons.get()?.addOnLayoutChangeListener(nativeLayoutListener)
            registerNativeDrawListener()
            probeView.visibility = View.GONE
            // Keep the visual outside the native battery child's hide/layout lifecycle.
            overlayHost.overlay.add(probeView)
            syncNativeIconOpacity()
            renderController.updateVisualCfg(
                VisualPrefsOwner.current(),
            )
            resolveInitialTintSeed(
                transferred = initialTintState,
                allowLiveSeed = allowLiveTintSeed,
                liveState = {
                    SysUiTintSource.currentState(battery)?.also { state ->
                        if (state.isVisible) nativeTintObserved = true
                    }
                },
            )?.let { seed ->
                applyTintState(seed.state, seed.source)
            }
            layoutProbe()
        }

        fun currentTintState(): TintState? =
            renderController.currentTintState()

        fun transitionSourceWitness(): TransitionSourceWitness? {
            val motion = statusIcons.get() ?: return null
            val witness = probeView.captureTransitionWitness(motion, host) {
                SysUiPresentationOwner.homeSlots()
            } ?: return null
            val normalLeft = if (witness.positionHost.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                0
            } else {
                witness.positionHost.width - witness.logicalWidthPx
            }
            return witness.copy(positionOffsetX = probeView.left + probeView.translationX - normalLeft)
        }

        fun stop(
            removeVisual: Boolean = true,
            notifyReadinessOnStop: Boolean = true,
        ) {
            layoutReady = false
            releaseAll(
                { if (notifyReadinessOnStop) dispatchPresentationReadiness("stop") },
                { host.get()?.removeOnAttachStateChangeListener(this) },
                { host.get()?.removeOnLayoutChangeListener(nativeLayoutListener) },
                { batteryContainer.get()?.removeOnLayoutChangeListener(nativeLayoutListener) },
                { batteryView.get()?.removeOnLayoutChangeListener(nativeLayoutListener) },
                { batteryCarrier.get()?.removeOnLayoutChangeListener(nativeLayoutListener) },
                { statusIcons.get()?.removeOnLayoutChangeListener(nativeLayoutListener) },
                { unregisterNativeDrawListener() },
                { moveReceipt.clear() },
                { nativeMove.clear(preservePosition = !removeVisual) },
                { if (removeVisual) host.get()?.overlay?.remove(probeView) },
            )
        }

        fun updateControlCenterHomeEligibility(
            homeEligible: Boolean,
            source: String,
        ) {
            if (Looper.myLooper() !== Looper.getMainLooper()) {
                host.get()?.post {
                    updateControlCenterHomeEligibility(
                        homeEligible = homeEligible,
                        source = source,
                    )
                }
                return
            }
            if (HomeRenderSession.current !== this) return
            if (controlCenterAllowsHome == homeEligible) {
                return
            }
            controlCenterAllowsHome = homeEligible
            if (!homeEligible) homeFrameDrawnAfterPanel = false
            if (SandboxHost.active()) update(StatusStateStore.snapshot())
            if (homeEligible) layoutProbe("control-center-return")
            val visible = applyResolvedVisibility()
            emitEvent {
                "homeRenderControlCenterEligibility" +
                    " source=" + source +
                    " homeEligible=" + controlCenterAllowsHome +
                    " visible=" + visible
            }
            dispatchPresentationReadiness("control-center:" + source)
        }

        fun isOverlayShown(): Boolean = probeView.isShown

        fun canDrawHome(): Boolean =
            resolveOverlayVisible(featureEnabled, controlCenterAllowsHome, nativeHandoffActive) &&
                modelReady &&
                tintReady &&
                layoutReady &&
                probeView.visibility == View.VISIBLE &&
                homeFrameDrawnAfterPanel &&
                host.get()?.isAttachedToWindow == true &&
                batteryContainer.get()?.isAttachedToWindow == true &&
                batteryCarrier.get()?.isAttachedToWindow == true &&
                host.get()?.isShown == true

        fun visibilityWitness(): String {
            val root = host.get()
            val nativeContainer = batteryContainer.get()
            return "renderVisibility=${probeView.visibility}" +
                " renderShown=${probeView.isShown}" +
                " renderShownSemantics=overlay-parent-unparented" +
                " lastCompletedDrawElapsedRealtimeMs=$lastCompletedDrawElapsedRealtimeMs" +
                " lastDrawAgeMs=" +
                (if (lastCompletedDrawElapsedRealtimeMs > 0L) {
                    SystemClock.elapsedRealtime() - lastCompletedDrawElapsedRealtimeMs
                } else "never") +
                " renderAlpha=${probeView.alpha}" +
                " renderBounds=${probeView.left}..${probeView.right}" +
                " overlayParent=${probeView.parent?.javaClass?.simpleName}" +
                " rootShown=${root?.isShown}" +
                " rootAlpha=${root?.alpha}" +
                " rootTranslationX=${root?.translationX}" +
                " rootBounds=${root?.left}..${root?.right}" +
                " rootAttached=${root?.isAttachedToWindow}" +
                " nativeContainerShown=${nativeContainer?.isShown}" +
                " statusIconsShown=${statusIcons.get()?.isShown}" +
                " statusIconsAlpha=${statusIcons.get()?.alpha}" +
                " nativeContainerSize=${nativeContainer?.width}x${nativeContainer?.height}" +
                " nativeBatteryWidth=${batteryView.get()?.width}" +
                " nativeHide=${SysUiPresentationOwner.homeBatteryNativeHidden()}" +
                " handoff=$nativeHandoffActive" +
                " homeEligible=$controlCenterAllowsHome" +
                " layoutReady=$layoutReady"
        }

        fun setFeatureEnabled(enabled: Boolean) {
            if (Looper.myLooper() !== Looper.getMainLooper()) {
                host.get()?.post {
                    setFeatureEnabled(enabled)
                }
                return
            }
            if (HomeRenderSession.current !== this) return
            if (featureEnabled == enabled) {
                return
            }
            featureEnabled = enabled
            val visible = applyResolvedVisibility()
            emitEvent {
                "homeRenderFeature enabled=" + featureEnabled +
                    " overlayVisible=" + visible +
                    " nativeHandoffActive=" + nativeHandoffActive
            }
            dispatchPresentationReadiness("feature")
        }

        fun setNativeHandoffActive(active: Boolean) {
            if (nativeHandoffActive == active) {
                return
            }
            nativeHandoffActive = active
            if (SandboxHost.active()) update(StatusStateStore.snapshot())
            // Privacy may already be occupying Home's right end when the module
            // first takes ownership. No subsequent native layout change is
            // guaranteed, so reread its laid-out edge before revealing Guiyuan.
            if (!active) layoutProbe()
            val visible = applyResolvedVisibility()
            emitEvent {
                "homeRenderHandoff nativeActive=" + nativeHandoffActive +
                    " overlayVisible=" + visible
            }
        }

        fun updateVisualCfg(visual: VisualCfg) {
            renderController.updateVisualCfg(visual)
            layoutProbe()
        }

        fun updateTint(update: SysUiTintSource.TintUpdate) {
            val battery = batteryView.get() ?: return
            if (update.sourceView !== battery) {
                return
            }
            if (update.state.isVisible) nativeTintObserved = true
            applyTintState(update.state, "darkReceiver")
        }

        fun updateStatusIconTint(statusIconTint: Int?) {
            val resolved =
                TintAuthority.resolveStatusIconEvent(
                    nativeTintObserved = nativeTintObserved,
                    liveStatusIconTint = statusIconTint,
                ) ?: return
            applyTintState(resolved, "statusIcons")
        }

        private fun applyTintState(
            state: TintState,
            source: String,
        ) {
            val update = renderController.updateTint(state)
            val becameReady = update.resolved != null && !tintReady
            if (becameReady) {
                tintReady = true
            }

            if (update.rejectedInvalidCandidate && !rejectedTintLogged) {
                rejectedTintLogged = true
                emitEvent {
                    "homeRenderTint deferred source=" + source +
                        " applied=#" +
                        tintHexDigits(state.appliedTint) +
                        " reason=transparent retainStable=true"
                }
            }

            if (becameReady) {
                dispatchPresentationReadiness(source)
            }
        }

        fun update(
            snapshot: StatusStateStore.Snapshot,
            trace: RuntimeRenderTrace? = null,
        ) {
            val visibleTrace =
                trace?.takeIf {
                    layoutLogged &&
                        controlCenterAllowsHome
                }
            val update =
                renderController.update(
                    snapshot = snapshot,
                    trace = visibleTrace,
                    surface = ModelSurface.HOME,
                    preview = if (
                        featureEnabled && controlCenterAllowsHome && !nativeHandoffActive
                    ) SandboxHost.model(probeView.context) else null,
                )

            // Lease expiry must restore the latest real model even if this native frame is incomplete.
            if (update.changed) layoutProbe()
            if (!update.candidateComplete) {
                if (update.retainedStable && !deferredStateLogged) {
                    deferredStateLogged = true
                    emitEvent {
                        "homeRenderState deferred incomplete=true " +
                            "retainStable=true"
                    }
                }
                return
            }

            val model = update.model
            if (update.candidateComplete && model != null) {
                modelReady = true
            }
            if (model != null && !readyLogged) {
                readyLogged = true
                emitEvent {
                    "homeRenderProbe ready " +
                        "battery=" + model.batteryPercent +
                        " charging=" + model.charging +
                        " center=" + model.centerIndicator.javaClass.simpleName +
                        " mobileLevel=" + (model.mobileLevel ?: -1) +
                        " effectiveDataSubId=" + model.effectiveDataSubscriptionId +
                        " defaultDataSubId=" + update.defaultDataSubscriptionId
                }
            }
            dispatchPresentationReadiness("model")
        }

        override fun onViewAttachedToWindow(view: View) {
            registerNativeDrawListener()
            layoutProbe()
        }

        override fun onViewDetachedFromWindow(view: View) {
            unregisterNativeDrawListener()
            moveReceipt.clear()
            runMove { nativeMove.clear() }
            if (layoutReady) {
                layoutReady = false
                dispatchPresentationReadiness("host-detached")
            }
        }

        private fun layoutProbe(source: String = "native-layout") =
            PerformanceOwnedWorkCounters.measureOwnedWork(OwnedWorkPath.HOME_LAYOUT) { updateAnchorLayout(source) }

        private fun updateAnchorLayout(source: String) {
            if (moveFailed) return
            val overlayHost = host.get() ?: return
            if (!resolveNativeAnchor(observedAnchorRect)) {
                if (source == SOURCE_NATIVE_PRE_DRAW) moveReceipt.clear()
                handleUnresolvedAnchor(source)
                return
            }
            if (deferredNativeAnchor) {
                deferredNativeAnchor = false
                emitEvent { "homeRenderNativeAnchor state=recovered source=" + source }
            }
            val moved = observedAnchorRect != anchorRect
            val frameChanged = anchorFrameChanged(overlayHost)
            // A child can report its target before the native onLayout gate and
            // other siblings finish. Publish a visible move only at pre-draw.
            if (canFollowNativeMove() && source != SOURCE_NATIVE_PRE_DRAW && (moved || frameChanged)) return
            val decision = if (source == SOURCE_NATIVE_PRE_DRAW) moveReceipt.take() else null
            val sameFrame = layoutReady && anchorParent.get() === overlayHost.parent &&
                anchorDirection == overlayHost.layoutDirection &&
                anchorRect.width() == observedAnchorRect.width() &&
                anchorRect.height() == observedAnchorRect.height()
            val correction = HomeLayoutMovePolicy.correction(
                oldLeft = anchorRect.left,
                newLeft = observedAnchorRect.left,
                oldHostLeft = anchorHostLeft,
                newHostLeft = overlayHost.left,
            )
            val animate = moved && sameFrame && canFollowNativeMove() && decision == true
            if (moved) commitObservedAnchorRect(source)
            probeView.layoutAtAnchor(anchorRect)
            anchorHostLeft = overlayHost.left
            if (anchorParent.get() !== overlayHost.parent) {
                anchorParent = WeakReference(overlayHost.parent)
            }
            anchorDirection = overlayHost.layoutDirection
            if (moved || !sameFrame) {
                if (!runMove {
                        when {
                            animate && correction != 0f -> nativeMove.retarget(correction)
                            !animate -> nativeMove.clear()
                        }
                    }
                ) return
                if (moved && layoutReady) {
                    emitEvent {
                        "homeRenderNativeMove gate=" + (decision?.toString() ?: "unobserved") +
                            " animated=" + (animate && correction != 0f) +
                            " correctionPx=" + correction +
                            " translationX=" + probeView.translationX
                    }
                }
            }
            publishAnchorLayoutReady()
        }

        private fun commitObservedAnchorRect(source: String) {
            anchorRect.set(observedAnchorRect)
            if (layoutLogged) {
                emitEvent {
                    "homeRenderNativeAnchor source=" + source +
                        " carrierLeft=" + anchorRect.left +
                        " carrierRight=" + anchorRect.right +
                        " carrierWidth=" + anchorRect.width() +
                        " hostWidth=" + (host.get()?.width ?: -1)
                }
            }
        }

        /** Called only after the anchor, probe frame and inherited move have been committed. */
        private fun publishAnchorLayoutReady() {
            layoutReady = true
            if (!layoutLogged) {
                layoutLogged = true
                emitEvent {
                    "homeRenderProbe attached " +
                        "slot=homeSystemIconsOverlay anchor=system_icon_area.end " +
                        "carrier=MiuiNotificationStatusContainer.overlay " +
                        "widthAuthority=battery_icon_container " +
                        "motion=system-ui-inherited " +
                        RenderNativeEvidence.anchorSummary(anchorRect, probeView) +
                        " opacity=" + RENDER_OPACITY
                }
            }
            dispatchPresentationReadiness("layout")
        }

        private fun handleUnresolvedAnchor(source: String) {
            val nativeLayoutPending =
                host.get()?.isLayoutRequested == true ||
                    batteryContainer.get()?.isLayoutRequested == true ||
                    statusIcons.get()?.isLayoutRequested == true ||
                    batteryCarrier.get()?.isLayoutRequested == true
            val hostAttached = batteryContainer.get()?.isAttachedToWindow == true
            val carrierAttached = batteryCarrier.get()?.isAttachedToWindow == true
            if (
                shouldRetireUnresolvedAnchor(
                    wasReady = layoutReady,
                    hostAttached = hostAttached,
                    carrierAttached = carrierAttached,
                    nativePreDraw = source == SOURCE_NATIVE_PRE_DRAW,
                    layoutPending = nativeLayoutPending,
                )
            ) {
                layoutReady = false
                deferredNativeAnchor = false
                emitEvent {
                    "homeRenderNativeAnchor state=invalid source=" + source +
                        " nativeLayoutPending=" + nativeLayoutPending +
                        " hostAttached=" + hostAttached +
                        " carrierAttached=" + carrierAttached
                }
                dispatchPresentationReadiness("native-anchor-invalid")
            } else if (layoutReady && !deferredNativeAnchor) {
                deferredNativeAnchor = true
                emitEvent {
                    "homeRenderNativeAnchor state=deferred source=" + source +
                        " nativeLayoutPending=" + nativeLayoutPending
                }
            }
        }

        private fun runMove(action: () -> Unit): Boolean =
            runCatching(action).onFailure { error ->
                SysUiFatal.rethrow(error)
                if (!moveFailed) {
                    moveFailed = true
                    moveReceipt.clear()
                    layoutReady = false
                    probeView.updateRenderVisibility(false)
                    emitEvent { "homeRenderNativeMove state=failed reason=" + error.javaClass.simpleName }
                    dispatchPresentationReadiness("native-move-failed")
                }
            }.isSuccess

        private fun applyResolvedVisibility(): Boolean {
            val visible =
                !moveFailed && resolveOverlayVisible(
                    featureEnabled = featureEnabled,
                    controlCenterAllowsHome = controlCenterAllowsHome,
                    nativeHandoffActive = nativeHandoffActive,
                )
            probeView.updateRenderVisibility(visible)
            if (!visible) {
                moveReceipt.clear()
                if (!runMove { nativeMove.clear() }) return false
            }
            return visible
        }

        private fun dispatchPresentationReadiness(source: String) {
            val ownerReady =
                ProjectionReadinessPolicy.structuralReady(
                    featureEnabled = featureEnabled,
                    modelReady = modelReady,
                    tintReady = tintReady,
                    layoutReady = layoutReady,
                    hostAttached = batteryContainer.get()?.isAttachedToWindow == true,
                )
            if (ownerReady == lastPresentationReady) {
                return
            }
            lastPresentationReady = ownerReady
            emitEvent {
                "homeRenderReadiness source=" + source +
                    " ownerReady=" + ownerReady +
                    " overlayEligible=" +
                    controlCenterAllowsHome +
                    " modelReady=" + modelReady +
                    " tintReady=" + tintReady +
                    " layoutReady=" + layoutReady +
                    " controlCenterHomeEligible=" + controlCenterAllowsHome +
                    " featureEnabled=" + featureEnabled
            }
            sinks.onPresentationReadinessChanged?.invoke(ownerReady, source)
        }

        private inline fun emitEvent(message: () -> String) {
            SysUiPresentationRuntime.emitPassiveDiagnostic {
                if (sinks.isDetailedDiagnosticsEnabled()) sinks.onEvent(message())
            }
        }

        private fun resolveNativeAnchor(out: Rect): Boolean {
            val overlayHost = host.get() ?: return false
            val nativeContainer = batteryContainer.get() ?: return false
            val carrier = batteryCarrier.get() ?: return false
            if (!overlayHost.isAttachedToWindow || !nativeContainer.isAttachedToWindow ||
                !carrier.isAttachedToWindow
            ) return false
            val hostWidth = overlayHost.width
            val hostHeight = overlayHost.height
            val baseCarrierWidth =
                SysUiCarrierMetrics
                    .resolveWidthPx(carrier)
                    ?.coerceAtMost(hostWidth)
                    ?: return false
            if (
                !overlayHost.isLaidOut ||
                hostWidth <= 0 ||
                hostHeight <= 0 ||
                baseCarrierWidth <= 0
            ) {
                return false
            }

            val isRtl = overlayHost.layoutDirection == View.LAYOUT_DIRECTION_RTL
            val privacyOccupiesEnd =
                SysUiPresentationOwner.homePrivacyOccupiesEnd(nativeContainer)
            val resolved =
                if (privacyOccupiesEnd == true) {
                    val nativeIcons = statusIcons.get() ?: return false
                    if (nativeIcons.parent !== nativeContainer ||
                        !nativeIcons.isAttachedToWindow || !nativeIcons.isLaidOut ||
                        nativeIcons.width <= 0
                    ) return false
                    nativeIcons.getLocationInWindow(carrierWindowLocation)
                    overlayHost.getLocationInWindow(hostWindowLocation)
                    val iconStart = carrierWindowLocation[0] - hostWindowLocation[0]
                    HomePrivacyAnchorPolicy.resolve(
                        hostWidthPx = hostWidth,
                        hostHeightPx = hostHeight,
                        baseCarrierWidthPx = baseCarrierWidth,
                        statusIconsEndPx =
                            if (isRtl) iconStart else iconStart + nativeIcons.width,
                        isRtl = isRtl,
                    )
                } else {
                    // Width is already resolved by resolveWidthPx above,
                    // which accepts a valid native measuredWidth while the
                    // battery_icon_container's laid-out width is transiently
                    // zero during the charging-island layout traversal.
                    // system_icon_area owns Home placement and island motion.
                    // Battery child translation/fade on island exit must not
                    // invalidate or move the independently hosted overlay.
                    SteadyLayoutResolver.resolve(
                        hostWidthPx = hostWidth,
                        hostHeightPx = hostHeight,
                        baseCarrierWidthPx = baseCarrierWidth,
                        isRtl = isRtl,
                    )
                } ?: return false
            out.set(resolved.left, 0, resolved.right, hostHeight)
            return out.width() > 0 && out.height() > 0
        }
    }

    private const val RENDER_OPACITY = 1f
}
