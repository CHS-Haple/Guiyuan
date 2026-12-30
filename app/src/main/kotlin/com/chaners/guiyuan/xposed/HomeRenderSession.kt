package com.chaners.guiyuan.xposed

import android.graphics.Rect
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.ViewParent
import com.chaners.guiyuan.xposed.NativeStatusInventory.BATTERY_CONTAINER_CLASS
import com.chaners.guiyuan.xposed.NativeStatusInventory.BATTERY_VIEW_CLASS
import com.chaners.guiyuan.xposed.NativeStatusInventory.MIUI_ICON_CONTAINER_CLASS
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
        val isDetailedDiagEnabled: () -> Boolean = { true },
        val onReadinessChanged: ((Boolean, String) -> Unit)? = null,
        val onHomeFrameDrawn: (() -> Unit)? = null,
        val onHomeFrameVisibilityChanged: (() -> Unit)? = null,
        val onBatteryDrawn: ((RenderModel, Long) -> Unit)? = null,
        val onNativeConfigurationChanged: (() -> Unit)? = null,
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
        initialCcAllowsHome: Boolean = true,
        initialTintState: TintState? = null,
        allowLiveTintSeed: Boolean = true,
    ): String? {
        if (retirement.pending != null) return "home-render-release-incomplete"
        val hostView = host as? ViewGroup
            ?: return "host-not-view-group"
        val batteryContainer = hostView.directNativeChild(BATTERY_CONTAINER_CLASS) as? ViewGroup
            ?: return "battery-container-missing"
        val statusIcons = batteryContainer.directNativeChild(MIUI_ICON_CONTAINER_CLASS) as? ViewGroup
            ?: return "status-icons-missing"
        val batteryView = batteryContainer.directNativeChild(BATTERY_VIEW_CLASS) as? ViewGroup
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
            controlCenterAllowsHome = initialCcAllowsHome,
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
    fun onCcAuthorityChanged(homeEligible: Boolean) {
        current?.updateCcHomeEligibility(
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
    fun currentSourceWitness(): TransitionSourceWitness? =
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

    // A recorded overlay display list can still have zero native opacity.
    internal fun hasVisibleFrame(frameDrawn: Boolean, opacity: Float): Boolean =
        frameDrawn && opacity > 0f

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
        private val nativeViews = HomeNativeAttachment(native)
        private var lastDrawRealtimeMs = 0L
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
                        lastDrawRealtimeMs = SystemClock.elapsedRealtime()
                        if (
                            !homeFrameRecorded &&
                            HomeRenderSession.current === this &&
                            resolveOverlayVisible(
                                featureEnabled, controlCenterAllowsHome, nativeHandoffActive,
                            ) &&
                            modelReady &&
                            tintReady &&
                            layoutReady &&
                            nativeViews.host.get()?.isShown == true
                        ) {
                            homeFrameRecorded = true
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
        private var homeFrameRecorded = false
        private val anchorRect = Rect()
        private val observedAnchorRect = Rect()
        private var deferredNativeAnchor = false
        private val nativeMove = moveContract.bind(probeView)
        private val moveReceipt = HomeLayoutMoveReceipt()
        private var moveFailed = false
        private var anchorHostLeft = 0
        private var anchorParent = WeakReference<ViewParent>(null)
        private var anchorDirection = View.LAYOUT_DIRECTION_LTR

        fun ownsStatusIcons(group: ViewGroup): Boolean = nativeViews.statusIcons.get() === group

        fun <T> observeNativeLayout(block: () -> T): T = moveReceipt.observeLayout(block)

        fun recordNativeMoveGate(allowed: Boolean) = moveReceipt.record(allowed)

        private fun canFollowNativeMove(): Boolean =
            !moveFailed && layoutReady && featureEnabled && controlCenterAllowsHome &&
                !nativeHandoffActive && probeView.visibility == View.VISIBLE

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
                    nativeViews.host.get()?.isAttachedToWindow == true
                ) {
                    val wasVisible = hasVisibleFrame(homeFrameRecorded, probeView.alpha)
                    nativeViews.syncNativeIconOpacity(probeView)
                    val visibilityChanged =
                        wasVisible != hasVisibleFrame(homeFrameRecorded, probeView.alpha)
                    val resolved = nativeViews.resolveNativeAnchor(observedAnchorRect)
                    val frameChanged = nativeViews.host.get()?.let(::anchorFrameChanged) == true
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
                    // An opacity-only native change can reuse the recorded
                    // display list without another RenderView.onDraw.
                    if (visibilityChanged && HomeRenderSession.current === this) {
                        sinks.onHomeFrameVisibilityChanged?.invoke()
                    }
                }
                true
            }

        fun matches(native: HomeNativeViews): Boolean = nativeViews.matches(native)

        fun start() {
            val overlayHost = nativeViews.host.get() ?: return
            val nativeContainer = nativeViews.batteryContainer.get() ?: return
            val battery = nativeViews.batteryView.get() ?: return
            val carrier = nativeViews.batteryCarrier.get() ?: return

            overlayHost.addOnAttachStateChangeListener(this)
            overlayHost.addOnLayoutChangeListener(nativeLayoutListener)
            nativeContainer.addOnLayoutChangeListener(nativeLayoutListener)
            battery.addOnLayoutChangeListener(nativeLayoutListener)
            carrier.addOnLayoutChangeListener(nativeLayoutListener)
            nativeViews.statusIcons.get()?.addOnLayoutChangeListener(nativeLayoutListener)
            nativeViews.registerNativeDrawListener(nativeDrawListener)
            probeView.visibility = View.GONE
            // Keep the visual outside the native battery child's hide/layout lifecycle.
            overlayHost.overlay.add(probeView)
            nativeViews.syncNativeIconOpacity(probeView)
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

        fun transitionSourceWitness(): TransitionSourceWitness? = nativeViews.transitionSourceWitness(probeView)

        fun stop(
            removeVisual: Boolean = true,
            notifyReadinessOnStop: Boolean = true,
        ) {
            layoutReady = false
            releaseAll(
                { if (notifyReadinessOnStop) dispatchPresentationReadiness("stop") },
                { nativeViews.host.get()?.removeOnAttachStateChangeListener(this) },
                { nativeViews.host.get()?.removeOnLayoutChangeListener(nativeLayoutListener) },
                { nativeViews.batteryContainer.get()?.removeOnLayoutChangeListener(nativeLayoutListener) },
                { nativeViews.batteryView.get()?.removeOnLayoutChangeListener(nativeLayoutListener) },
                { nativeViews.batteryCarrier.get()?.removeOnLayoutChangeListener(nativeLayoutListener) },
                { nativeViews.statusIcons.get()?.removeOnLayoutChangeListener(nativeLayoutListener) },
                { nativeViews.unregisterNativeDrawListener(nativeDrawListener) },
                { moveReceipt.clear() },
                { nativeMove.clear(preservePosition = !removeVisual) },
                { if (removeVisual) nativeViews.host.get()?.overlay?.remove(probeView) },
            )
        }

        fun updateCcHomeEligibility(
            homeEligible: Boolean,
            source: String,
        ) {
            if (Looper.myLooper() !== Looper.getMainLooper()) {
                nativeViews.host.get()?.post {
                    updateCcHomeEligibility(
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
            if (!homeEligible) homeFrameRecorded = false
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
                hasVisibleFrame(homeFrameRecorded, probeView.alpha) &&
                nativeViews.host.get()?.isAttachedToWindow == true &&
                nativeViews.batteryContainer.get()?.isAttachedToWindow == true &&
                nativeViews.batteryCarrier.get()?.isAttachedToWindow == true &&
                nativeViews.host.get()?.isShown == true

        fun visibilityWitness(): String {
            val root = nativeViews.host.get()
            val nativeContainer = nativeViews.batteryContainer.get()
            return "renderVisibility=${probeView.visibility}" +
                " renderShown=${probeView.isShown}" +
                " renderShownSemantics=overlay-parent-unparented" +
                " lastCompletedDrawElapsedRealtimeMs=$lastDrawRealtimeMs" +
                " lastDrawAgeMs=" +
                (if (lastDrawRealtimeMs > 0L) {
                    SystemClock.elapsedRealtime() - lastDrawRealtimeMs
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
                " statusIconsShown=${nativeViews.statusIcons.get()?.isShown}" +
                " statusIconsAlpha=${nativeViews.statusIcons.get()?.alpha}" +
                " nativeContainerSize=${nativeContainer?.width}x${nativeContainer?.height}" +
                " nativeBatteryWidth=${nativeViews.batteryView.get()?.width}" +
                " nativeHide=${SysUiPresentationOwner.homeBatteryNativeHidden()}" +
                " handoff=$nativeHandoffActive" +
                " homeEligible=$controlCenterAllowsHome" +
                " layoutReady=$layoutReady"
        }

        fun setFeatureEnabled(enabled: Boolean) {
            if (Looper.myLooper() !== Looper.getMainLooper()) {
                nativeViews.host.get()?.post {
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
            val battery = nativeViews.batteryView.get() ?: return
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
            nativeViews.registerNativeDrawListener(nativeDrawListener)
            layoutProbe()
        }

        override fun onViewDetachedFromWindow(view: View) {
            nativeViews.unregisterNativeDrawListener(nativeDrawListener)
            moveReceipt.clear()
            runMove { nativeMove.clear() }
            if (layoutReady) {
                layoutReady = false
                dispatchPresentationReadiness("host-detached")
            }
        }

        private fun layoutProbe(source: String = "native-layout") =
            PerfOwnedWorkCounters.measureOwnedWork(OwnedWorkPath.HOME_LAYOUT) { updateAnchorLayout(source) }

        private fun updateAnchorLayout(source: String) {
            if (moveFailed) return
            val overlayHost = nativeViews.host.get() ?: return
            if (!nativeViews.resolveNativeAnchor(observedAnchorRect)) {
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
                        " hostWidth=" + (nativeViews.host.get()?.width ?: -1)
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
                nativeViews.host.get()?.isLayoutRequested == true ||
                    nativeViews.batteryContainer.get()?.isLayoutRequested == true ||
                    nativeViews.statusIcons.get()?.isLayoutRequested == true ||
                    nativeViews.batteryCarrier.get()?.isLayoutRequested == true
            val hostAttached = nativeViews.batteryContainer.get()?.isAttachedToWindow == true
            val carrierAttached = nativeViews.batteryCarrier.get()?.isAttachedToWindow == true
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
                    hostAttached = nativeViews.batteryContainer.get()?.isAttachedToWindow == true,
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
            sinks.onReadinessChanged?.invoke(ownerReady, source)
        }

        private inline fun emitEvent(message: () -> String) {
            SysUiPresentationRuntime.emitPassiveDiagnostic {
                if (sinks.isDetailedDiagEnabled()) sinks.onEvent(message())
            }
        }
    }

    private const val RENDER_OPACITY = 1f
}
