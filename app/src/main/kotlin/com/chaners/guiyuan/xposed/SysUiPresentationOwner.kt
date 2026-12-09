package com.chaners.guiyuan.xposed

import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.chaners.guiyuan.xposed.SysUiFatal.rethrow as rethrowFatal
import com.chaners.guiyuan.xposed.SysUiPresentationRuntime.optionalNativeRead
import com.chaners.guiyuan.xposed.prefs.VisualPrefsOwner
import com.chaners.guiyuan.xposed.network.NativeIslandEvidence
import com.chaners.guiyuan.xposed.network.SysUiCarrierMetrics
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedInterface.Hooker
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.lang.reflect.Field

// Owns mutable native presentation; SysUiPresentationRuntime only wires source hooks.
internal object SysUiPresentationOwner {
    private const val HOME_HOST =
        "com.android.systemui.statusbar.views.MiuiNotificationStatusContainer"
    private const val STATUS_ICON_CONTAINER =
        "com.android.systemui.statusbar.views.MiuiStatusIconContainer"
    private const val BATTERY_CONTAINER =
        "com.android.systemui.statusbar.views.MiuiStatusBatteryContainer"
    private const val BATTERY_VIEW =
        "com.android.systemui.statusbar.views.MiuiBatteryMeterView"
    private const val LEGACY_SLOT = "combined_status"
    private const val MEASURE_HOOK_ID =
        "combinedstatus.homePresentation.statusIconsMeasure"
    private const val LAYOUT_HOOK_ID =
        "combinedstatus.homePresentation.statusIconsLayout"
    private const val BATTERY_HIDE_HOOK_ID =
        "combinedstatus.homePresentation.batteryHideState"
    private const val PRIVACY_STATE_HOOK_ID =
        "combinedstatus.homePresentation.nativePrivacyState"
    private const val ISLAND_SHOWING_HOOK_ID =
        "combinedstatus.homePresentation.fakeIslandShowing"
    private const val CONTROL_CENTER_FAKE_SURFACE = "control-center-fake"
    private const val HOME_SURFACE = "home"
    private const val BASE_HOOK_COUNT = 5
    private const val HOME_MOVE_GATE_HOOK_ID = "combinedstatus.homePresentation.nativeMoveGate"
    private const val REASON_MAIN_THREAD_REQUIRED = "main-thread-required"
    private const val REASON_HOOKS_NOT_READY = "hooks-not-ready"
    private const val REASON_IGNORED_SLOTS_FIELD_UNAVAILABLE = "ignored-slots-field-unavailable"
    private const val REASON_BATTERY_HIDE_FIELD_UNAVAILABLE = "battery-hide-field-unavailable"
    private const val REASON_BATTERY_CORE_WIDTH_UNAVAILABLE = "battery-core-width-unavailable"
    private const val REASON_IGNORED_SLOTS_LIST_UNAVAILABLE = "ignored-slots-list-unavailable"
    private const val LOG_REPRESENTED_SLOTS = "representedSlots="
    private const val LOG_MASKED_VIEWS = " maskedViews="
    private const val REASON_ADD_IGNORED_SLOTS_METHOD_UNAVAILABLE = "add-ignored-slots-method-unavailable"
    private const val LOG_RESTORED_VIEWS = " restoredViews="
    private const val HOT_RELOAD_OLD_GENERATION = "hotReload-oldGeneration"
    private const val FAIL_NATIVE_SOURCE_PREFIX = "fail-native:"
    private const val REASON_STATUS_ICON_GROUP_RELEASED = "status-icon-group-released"
    private const val LOG_CARRIER_RESERVATION_END_PADDING = "carrierReservation=status-icons-end-padding "
    private const val LOG_NATIVE_IGNORED_SLOT_EXCLUSION = " slotExclusion=session-native-ignored-slots "
    private const val LOG_BATTERY_CARRIER_CLIP_AUTHORITY = "carrierAuthority=battery_icon_container visualMask=clipBounds "
    private const val LOG_NEXT_NATIVE_STATUS_ICON_LAYOUT = " next=native-status-icons-onLayout"
    private const val LOG_APPLIED_PADDING_END = " appliedPaddingEnd="

    private val representedSlots =
        linkedSetOf("wifi", "mobile", "stacked_mobile", "airplane", "no_sim")

    private var measureHook: HookHandle? = null
    private var layoutHook: HookHandle? = null
    private var batteryHideHook: HookHandle? = null
    private var privacyStateHook: HookHandle? = null
    private var islandShowingHook: HookHandle? = null
    private var homeMoveGateHook: HookHandle? = null
    private var homeMoveContract: HomeNativeMoveContract? = null
    private var ignoredSlotsField: Field? = null
    private var addIgnoredSlotsMethod: java.lang.reflect.Method? = null
    private var setIgnoredSlotsMethod: java.lang.reflect.Method? = null
    private var batteryHideField: Field? = null
    private var privacyStateField: Field? = null
    private var current: Session? = null
    private var keyguardFamilyCurrent: Session? = null
    private var keyguardFamilySurface: KeyguardFamilySurface? = null
    private var controlCenterCurrent: Session? = null
    // Retired receipts stay reachable; only a successful release admits a new owner.
    private val homeRetirement = RetirementGate<Session>()
    private val familyRetirement = RetirementGate<Session>()
    private val ccRetirement = RetirementGate<Session>()
    private var controlCenterSinks: ActivationSinks? = null
    private var eventSink: ((String) -> Unit)? = null
    private var failNativeSink: ((String) -> Unit)? = null
    private var keyguardFamilySinks: ActivationSinks? = null
    private var controlCenterSourceScene = SourceScene.UNKNOWN
    private var steadyPeerMirrorActive = false
    private var steadyPeerMirrorHiddenSlots: Set<String> = emptySet()

    private class ActivationSinks(
        val event: ((String) -> Unit)?,
        val failNative: (String) -> Unit,
        val ready: (Result.Active) -> Unit,
    )

    private fun stopHome(session: Session, source: String, requestLayout: Boolean = true): Int =
        homeRetirement.release(session) { session.stop(source, requestLayout) }

    private fun stopFamily(session: Session, source: String, requestLayout: Boolean = true): Int =
        familyRetirement.release(session) { session.stop(source, requestLayout) }

    private fun stopCc(session: Session, source: String, requestLayout: Boolean = true): Int =
        ccRetirement.release(session) { session.stop(source, requestLayout) }

    // Keep independent releases running while retaining each non-fatal failure.
    @Suppress("TooGenericExceptionCaught")
    private inline fun releaseAttempt(failures: MutableList<Throwable>, action: () -> Unit) {
        try {
            action()
        } catch (error: Throwable) {
            rethrowFatal(error)
            failures.add(error)
        }
    }

    // All scene activations use the same readiness-to-result contract.
    private fun startResult(session: Session, maskedViews: Int, reused: Boolean): Result =
        if (session.isLayoutCutoverReady()) {
            Result.Active(
                representedSlots = representedSlots.size,
                maskedViews = maskedViews,
                reused = reused,
            )
        } else {
            Result.Prepared(
                representedSlots = representedSlots.size,
                reused = reused,
            )
        }

    // Diagnostic sinks must not interrupt native layout or its readiness callbacks.
    internal inline fun emitDiagnostic(block: () -> Unit) {
        SysUiPresentationRuntime.emitPassiveDiagnostic(block)
    }

    private fun guardedDiagnostic(
        sink: ((String) -> Unit)?,
    ): ((String) -> Unit)? =
        sink?.let { callback ->
            { event: String -> emitDiagnostic { callback(event) } }
        }

    private val baseHookCount: Int
        get() = listOfNotNull(
            measureHook,
            layoutHook,
            batteryHideHook,
            islandShowingHook,
            privacyStateHook,
        ).size

    val installedHookCount: Int
        @Synchronized get() = baseHookCount + if (homeMoveGateHook != null) 1 else 0

    @Synchronized
    internal fun homeMoveContract(): HomeNativeMoveContract? =
        homeMoveContract.takeIf { homeMoveGateHook != null }

    @Synchronized
    internal fun homeSlots(): Set<String> =
        current?.ownedRepresentedSlots() ?: emptySet()

    @Synchronized
    internal fun homeClaimed(): Boolean =
        current?.hasPresentationClaim() == true

    @Synchronized
    internal fun homeReleased(): Boolean =
        current == null && homeRetirement.pending == null

    @Synchronized
    internal fun keyguardFamilyReleased(): Boolean =
        keyguardFamilyCurrent == null && familyRetirement.pending == null

    @Synchronized
    internal fun ccReleased(): Boolean =
        controlCenterCurrent == null && ccRetirement.pending == null

    @Synchronized
    internal fun allScenesReleased(): Boolean =
        current == null &&
            controlCenterCurrent == null &&
            keyguardFamilyCurrent == null &&
            homeRetirement.pending == null &&
            ccRetirement.pending == null &&
            familyRetirement.pending == null

    internal fun homeCarrierVisible(): Boolean =
        current?.isNativeCarrierPresentationVisible() == true

    @Synchronized
    internal fun homeBatteryNativeHidden(): Boolean? = current?.nativeHomeBatteryHidden()

    @Synchronized
    internal fun homePrivacyOccupiesEnd(batteryHost: ViewGroup): Boolean? =
        current
            ?.takeIf { session -> session.ownsBatteryContainer(batteryHost) }
            ?.nativeHomePrivacyOccupiesEnd()

    @Synchronized
    internal fun keyguardSlots(): Set<String> =
        if (keyguardFamilySurface == KeyguardFamilySurface.KEYGUARD) {
            keyguardFamilyCurrent?.ownedRepresentedSlots() ?: emptySet()
        } else {
            emptySet()
        }

    @Synchronized
    internal fun aodSlots(): Set<String> =
        if (keyguardFamilySurface == KeyguardFamilySurface.AOD) {
            keyguardFamilyCurrent?.ownedRepresentedSlots() ?: emptySet()
        } else {
            emptySet()
        }

    @Synchronized
    internal fun keyguardClaimed(): Boolean =
        keyguardFamilySurface == KeyguardFamilySurface.KEYGUARD &&
            keyguardFamilyCurrent?.hasPresentationClaim() == true

    @Synchronized
    internal fun aodClaimed(): Boolean =
        keyguardFamilySurface == KeyguardFamilySurface.AOD &&
            keyguardFamilyCurrent?.hasPresentationClaim() == true

    @Synchronized
    internal fun aodClaimed(host: SysUiKeyguardHostResolver.ResolvedHost): Boolean =
        claimedAodSessionLocked(host) != null

    // All callers hold this owner's monitor; use the same verified session for the action.
    private fun claimedAodSessionLocked(host: SysUiKeyguardHostResolver.ResolvedHost): Session? {
        if (keyguardFamilySurface != KeyguardFamilySurface.AOD) return null
        return keyguardFamilyCurrent?.takeIf { session ->
            session.hasPresentationClaim() &&
                session.matches(
                    host = host.host,
                    statusIcons = host.statusIcons,
                    batteryContainer = host.systemIcons,
                    battery = host.battery,
                    batteryCarrier = host.batteryCarrier,
                )
        }
    }

    @Synchronized
    fun onAodIconTransition(
        host: SysUiKeyguardHostResolver.ResolvedHost,
        toLockScreen: Boolean,
    ) {
        claimedAodSessionLocked(host)?.onAodIconTransition(toLockScreen)
    }

    @Synchronized
    fun releaseAodBatteryMask(host: SysUiKeyguardHostResolver.ResolvedHost) {
        claimedAodSessionLocked(host)?.releaseAodBatteryMask()
    }

    @Synchronized
    fun updateCcSourceScene(sourceScene: SourceScene) {
        if (controlCenterSourceScene == sourceScene) return
        controlCenterSourceScene = sourceScene

        // The steady-peer mirror samples Home native island state, so it is valid
        // only while Home is the authoritative Control Center source.
        if (sourceScene != SourceScene.HOME) {
            steadyPeerMirrorActive = false
            steadyPeerMirrorHiddenSlots = emptySet()
            controlCenterCurrent?.updateSteadyPeerMirror(
                active = false,
                hiddenSlots = emptySet(),
            )
            return
        }

        val snapshot =
            current?.captureSteadyPeerMirror()
                ?: SteadyPeerMirrorSnapshot(false, emptySet())
        steadyPeerMirrorActive = snapshot.active
        steadyPeerMirrorHiddenSlots = snapshot.hiddenSlots
        controlCenterCurrent?.updateSteadyPeerMirror(
            active = snapshot.active,
            hiddenSlots = snapshot.hiddenSlots,
        )
    }

    @Synchronized
    fun onVisualCfgChanged() {
        current?.syncEndReservation()
        keyguardFamilyCurrent?.syncEndReservation()
        controlCenterCurrent?.syncEndReservation()
    }

    @Synchronized
    fun install(
        module: XposedModule,
        classLoader: ClassLoader,
        onEvent: ((String) -> Unit)? = null,
        onFailNative: ((String) -> Unit)? = null,
    ): String? {
        if (baseHookCount == BASE_HOOK_COUNT && ignoredSlotsField != null) {
            eventSink = guardedDiagnostic(onEvent)
            failNativeSink = onFailNative
            return null
        }
        if (installedHookCount != 0) {
            return "partial-hook-state"
        }

        val contract = when (val resolved = SysUiPresentationContracts.resolveInstallation(
            classLoader, STATUS_ICON_CONTAINER, BATTERY_CONTAINER,
        )) {
            is SysUiPresentationContracts.InstallationResult.Failure -> return resolved.reason
            is SysUiPresentationContracts.InstallationResult.Ready -> resolved
        }

        eventSink = guardedDiagnostic(onEvent)
        failNativeSink = onFailNative
        ignoredSlotsField = contract.fields.ignoredSlotsField
        addIgnoredSlotsMethod = contract.fields.addIgnoredSlotsMethod
        setIgnoredSlotsMethod = contract.fields.setIgnoredSlotsMethod
        batteryHideField = contract.fields.batteryHideField
        privacyStateField = contract.fields.privacyStateField

        return registerPresentationHooks(
            module,
            contract.methods,
        )
    }

    private fun registerPresentationHooks(
        module: XposedModule,
        methods: SysUiPresentationContracts.PresentationHookMethods,
    ): String? {
        val installed = ArrayList<HookHandle>(BASE_HOOK_COUNT)
        fun register(
            method: java.lang.reflect.Method,
            id: String,
            failurePrefix: String,
            hooker: () -> Hooker,
        ): String? {
            val handle =
                runCatching {
                    module.hook(method).setId(id).intercept(hooker())
                }.getOrElse { error ->
                    if (installed.isEmpty()) {
                        clearInstallState()
                        rethrowFatal(error)
                        return failurePrefix + (error.message ?: error.javaClass.simpleName)
                    }
                    val failure = rollbackInstall(
                        failurePrefix + (error.message ?: error.javaClass.simpleName),
                        installed,
                    )
                    rethrowFatal(error)
                    return failure
                }
            installed.add(handle)
            return null
        }

        register(methods.onMeasure, MEASURE_HOOK_ID, "measure-hook-") {
            layoutHooker(refreshMasksAfter = false)
        }?.let { return it }
        register(methods.onLayout, LAYOUT_HOOK_ID, "layout-hook-") {
            layoutHooker(refreshMasksAfter = true)
        }?.let { return it }
        register(methods.batterySetIsHide, BATTERY_HIDE_HOOK_ID, "battery-hide-hook-") {
            batteryLayoutStateHooker("battery-hide-post-native")
        }?.let { return it }
        register(methods.getIslandShowing, ISLAND_SHOWING_HOOK_ID, "island-showing-hook-") {
            islandShowingHooker()
        }?.let { return it }
        register(methods.nativePrivacyMethod, PRIVACY_STATE_HOOK_ID, "privacy-state-hook-") {
            batteryLayoutStateHooker("privacy-state-post-native")
        }?.let { return it }

        measureHook = installed[0]
        layoutHook = installed[1]
        batteryHideHook = installed[2]
        islandShowingHook = installed[3]
        privacyStateHook = installed[4]
        installHomeMoveGate(module, methods.onLayout.declaringClass)
        return null
    }

    // This contract is Home-only. A missing MOVE API must not disable the
    // independently verified Keyguard/AOD and Control Center presentations.
    private fun installHomeMoveGate(module: XposedModule, statusClass: Class<*>) {
        val contract = optionalNativeRead { HomeNativeMoveContract.resolve(statusClass) }
        if (contract == null) {
            emitDiagnostic { eventSink?.invoke("homePresentation nativeMove unavailable=contract") }
            return
        }
        val handle = SysUiPresentationRuntime.attemptHookInstall {
            module.hook(contract.gate).setId(HOME_MOVE_GATE_HOOK_ID).intercept(Hooker { chain ->
                val result = chain.proceed()
                // Observe only the original decision; the OEM gate mutates initTime.
                val group = chain.thisObject as? ViewGroup
                if (group != null && result is Boolean) HomeRenderSession.recordNativeMoveGate(group, result)
                result
            })
        }.getOrNull()
        if (handle == null) {
            emitDiagnostic { eventSink?.invoke("homePresentation nativeMove unavailable=hook") }
            return
        }
        homeMoveGateHook = handle
        homeMoveContract = contract
    }

    // All three surfaces require the same native carrier width and mutable slot list.
    // Keep their failure reasons and retry policy distinct; this does not claim ownership.
    private fun nativeLayoutPrerequisiteFailure(
        field: Field,
        statusIcons: ViewGroup,
        batteryCarrier: View,
        surfaceName: String? = null,
        retryAfterLayout: Boolean = false,
    ): Result.Failure? {
        if (SysUiCarrierMetrics.resolveWidthPx(batteryCarrier) == null) {
            val reason = surfaceName?.let { "$it-$REASON_BATTERY_CORE_WIDTH_UNAVAILABLE" }
                ?: REASON_BATTERY_CORE_WIDTH_UNAVAILABLE
            return Result.Failure(reason, retryAfterLayout)
        }
        if (optionalNativeRead { field.get(statusIcons) as? MutableList<*> } == null) {
            val reason = surfaceName?.let { "$it-$REASON_IGNORED_SLOTS_LIST_UNAVAILABLE" }
                ?: REASON_IGNORED_SLOTS_LIST_UNAVAILABLE
            return Result.Failure(reason, retryAfterLayout)
        }
        return null
    }

    @Synchronized
    fun activate(
        host: Any,
        requestNativeStatusIconLayout: Boolean = false,
    ): Result {
        if (Looper.myLooper() !== Looper.getMainLooper()) {
            return Result.Failure(REASON_MAIN_THREAD_REQUIRED)
        }
        if (homeRetirement.pending != null) return Result.Failure("home-release-incomplete")
        if (baseHookCount != BASE_HOOK_COUNT) {
            return Result.Failure(REASON_HOOKS_NOT_READY)
        }
        if (homeMoveContract() == null) return Result.Failure("home-native-move-contract-unavailable")
        val hostView =
            host as? ViewGroup
                ?: return Result.Failure("host-not-view-group")
        if (hostView.javaClass.name != HOME_HOST) {
            return Result.Failure("home-host-mismatch")
        }
        val statusIcons =
            NativeParticipantAccess.groupFor(host)
                ?: return Result.Failure("status-icon-group-missing")
        if (statusIcons.javaClass.name != STATUS_ICON_CONTAINER) {
            return Result.Failure("status-icon-group-type-mismatch")
        }
        val batteryContainer =
            hostView.directNativeChild(BATTERY_CONTAINER) as? ViewGroup
                ?: return Result.Failure("battery-container-missing")
        val battery =
            batteryContainer.directNativeChild(BATTERY_VIEW)
                ?: return Result.Failure("battery-view-missing")
        val batteryCarrier =
            SysUiCarrierMetrics.resolveView(battery)
                ?: return Result.Failure("battery-core-carrier-missing")
        val field =
            ignoredSlotsField
                ?: return Result.Failure(REASON_IGNORED_SLOTS_FIELD_UNAVAILABLE)
        val hideField =
            batteryHideField
                ?: return Result.Failure(REASON_BATTERY_HIDE_FIELD_UNAVAILABLE)
        nativeLayoutPrerequisiteFailure(field, statusIcons, batteryCarrier)?.let { return it }

        return startHomePresentation(
            native = PresentationNativeViews(hostView, statusIcons, batteryContainer, battery, batteryCarrier),
            field = field,
            hideField = hideField,
            requestNativeStatusIconLayout = requestNativeStatusIconLayout,
        )
    }

    /** Only preflighted native participants can enter Home's session ownership path. */
    private fun startHomePresentation(
        native: PresentationNativeViews,
        field: Field,
        hideField: Field,
        requestNativeStatusIconLayout: Boolean,
    ): Result {
        // Only the verified same-host reload prearm requests layout directly on
        // the native status-icon owner. Ordinary activation keeps the existing
        // battery-container lifecycle to avoid unrelated native relayouts.
        val nativeLayoutTarget =
            if (requestNativeStatusIconLayout) native.statusIcons else native.batteryContainer
        val existing = current
        if (existing?.matches(native.host, native.statusIcons, native.batteryContainer, native.battery, native.batteryCarrier) == true) {
            if (!existing.syncEndReservation()) {
                return Result.Failure("home-reuse-sync-failed-native-restored")
            }
            val masked = existing.refreshClipMasks()
            if (
                current !== existing
            ) {
                return Result.Failure("home-reuse-aborted-after-fail-native")
            }
            nativeLayoutTarget.requestLayout()
            return Result.Active(representedSlots.size, masked, true)
        }

        existing?.let { stopHome(it, "host-replaced") }
        val session =
            Session(
                native = native,
                contract = PresentationNativeContracts(
                    field, null, null, IgnoreScope.CALL, hideField,
                ),
                surface = PresentationSurface("home", "homePresentation", false),
                callbacks = PresentationCallbacks(
                    onEvent = { event -> eventSink?.invoke(event) },
                    onFailure = ::onSessionFailure,
                ),
            )
        current = session
        val masked = session.start()
        if (
            current !== session
        ) {
            return Result.Failure("home-activation-aborted-after-fail-native")
        }
        nativeLayoutTarget.requestLayout()
        eventSink?.invoke(
            "homePresentation active nativeCarrier=MiuiStatusBatteryContainer " +
                "renderHost=MiuiNotificationStatusContainer.overlay " +
                LOG_REPRESENTED_SLOTS + representedSlots.joinToString(",") +
                LOG_MASKED_VIEWS + masked +
                " slotExclusion=scoped-native-measure-layout " +
                    LOG_CARRIER_RESERVATION_END_PADDING +
                    "carrierAuthority=battery_icon_container visualMask=clipBounds",
        )
        return Result.Active(representedSlots.size, masked, false)
    }

    @Synchronized
    fun activateKeyguard(
        resolved: SysUiKeyguardHostResolver.ResolvedHost,
        deferNativeLayoutOwnershipUntilCommit: Boolean = false,
        onEvent: (String) -> Unit,
        onFailNative: (String) -> Unit,
        onReady: (Result.Active) -> Unit,
    ): Result =
        activateKeyguardFamily(
            surface = KeyguardFamilySurface.KEYGUARD,
            resolved = resolved,
            preMaskBeforeLayout = false,
            deferNativeLayoutOwnershipUntilCommit =
                deferNativeLayoutOwnershipUntilCommit,
            handlers = KeyguardFamilyHandlers(onEvent, onFailNative, onReady),
        )

    @Synchronized
    fun deactivateKeyguard(source: String): Result =
        deactivateKeyguardFamily(
            surface = KeyguardFamilySurface.KEYGUARD,
            source = source,
        )

    @Synchronized
    fun commitKeyguardDeferredLayoutOwnership(): Result {
        val session =
            keyguardFamilyCurrent
                ?: return Result.Inactive(0)
        if (keyguardFamilySurface != KeyguardFamilySurface.KEYGUARD) {
            return Result.Failure("keyguard-family-surface-mismatch")
        }
        val masked =
            session.commitDeferredNativeLayoutOwnership()
                ?: return Result.Failure(
                    "keyguard-deferred-layout-commit-unavailable",
                )
        if (
            keyguardFamilyCurrent !== session ||
                keyguardFamilySurface != KeyguardFamilySurface.KEYGUARD
        ) {
            return Result.Failure(
                "keyguard-deferred-layout-commit-aborted-after-fail-native",
            )
        }
        return startResult(session, masked, reused = true)
    }

    @Synchronized
    fun activateAod(
        resolved: SysUiKeyguardHostResolver.ResolvedHost,
        preMaskBeforeLayout: Boolean = false,
        onEvent: (String) -> Unit,
        onFailNative: (String) -> Unit,
        onReady: (Result.Active) -> Unit,
    ): Result =
        activateKeyguardFamily(
            surface = KeyguardFamilySurface.AOD,
            resolved = resolved,
            preMaskBeforeLayout = preMaskBeforeLayout,
            deferNativeLayoutOwnershipUntilCommit = false,
            handlers = KeyguardFamilyHandlers(onEvent, onFailNative, onReady),
        )

    @Synchronized
    fun deactivateAod(source: String): Result =
        deactivateKeyguardFamily(
            surface = KeyguardFamilySurface.AOD,
            source = source,
        )

    private fun activateKeyguardFamily(
        surface: KeyguardFamilySurface,
        resolved: SysUiKeyguardHostResolver.ResolvedHost,
        preMaskBeforeLayout: Boolean,
        deferNativeLayoutOwnershipUntilCommit: Boolean,
        handlers: KeyguardFamilyHandlers,
    ): Result {
        if (Looper.myLooper() !== Looper.getMainLooper()) {
            return Result.Failure(REASON_MAIN_THREAD_REQUIRED)
        }
        if (familyRetirement.pending != null) return Result.Failure(surface.surfaceName + "-release-incomplete")
        if (baseHookCount != BASE_HOOK_COUNT) {
            return Result.Failure(REASON_HOOKS_NOT_READY)
        }

        val field =
            ignoredSlotsField
                ?: return Result.Failure(REASON_IGNORED_SLOTS_FIELD_UNAVAILABLE)
        val addMethod =
            addIgnoredSlotsMethod
                ?: return Result.Failure(REASON_ADD_IGNORED_SLOTS_METHOD_UNAVAILABLE)
        val setMethod =
            setIgnoredSlotsMethod
                ?: return Result.Failure("set-ignored-slots-method-unavailable")
        val hideField =
            batteryHideField
                ?: return Result.Failure(REASON_BATTERY_HIDE_FIELD_UNAVAILABLE)
        nativeLayoutPrerequisiteFailure(
            field, resolved.statusIcons, resolved.batteryCarrier, surfaceName = surface.surfaceName,
        )?.let { return it }

        keyguardFamilySinks = ActivationSinks(
            guardedDiagnostic(handlers.onEvent),
            handlers.onFailNative,
            handlers.onReady,
        )
        return startKeyguardFamilyPresentation(
            surface = surface,
            resolved = resolved,
            preMaskBeforeLayout = preMaskBeforeLayout,
            deferNativeLayoutOwnershipUntilCommit = deferNativeLayoutOwnershipUntilCommit,
            contract = PresentationNativeContracts(
                field, addMethod, setMethod, IgnoreScope.SESSION, hideField,
            ),
        )
    }

    /** Select or retire the one family owner before its native layout handoff. */
    private fun keyguardFamilySession(
        existing: Session?,
        surface: KeyguardFamilySurface,
        resolved: SysUiKeyguardHostResolver.ResolvedHost,
        contract: PresentationNativeContracts,
    ): Session {
        return if (
            existing?.matches(
                host = resolved.host,
                statusIcons = resolved.statusIcons,
                batteryContainer = resolved.systemIcons,
                battery = resolved.battery,
                batteryCarrier = resolved.batteryCarrier,
            ) == true
        ) {
            keyguardFamilySurface = surface
            existing.retargetPresentation(
                surfaceName = surface.surfaceName,
                eventPrefix = surface.eventPrefix,
            )
            existing
        } else {
            existing?.let { stopFamily(it, surface.surfaceName + "-host-replaced") }
            Session(
                native = PresentationNativeViews(
                    resolved.host, resolved.statusIcons, resolved.systemIcons, resolved.battery, resolved.batteryCarrier,
                ),
                contract = contract,
                surface = PresentationSurface(surface.surfaceName, surface.eventPrefix, false),
                callbacks = PresentationCallbacks(
                    onEvent = { event -> keyguardFamilySinks?.event?.invoke(event) },
                    onFailure = ::onKeyguardFamilySessionFailure,
                ),
            ).also { created ->
                keyguardFamilyCurrent = created
                keyguardFamilySurface = surface
            }
        }
    }

    private fun startKeyguardFamilyPresentation(
        surface: KeyguardFamilySurface,
        resolved: SysUiKeyguardHostResolver.ResolvedHost,
        preMaskBeforeLayout: Boolean,
        deferNativeLayoutOwnershipUntilCommit: Boolean,
        contract: PresentationNativeContracts,
    ): Result {
        val existing = keyguardFamilyCurrent
        val session = keyguardFamilySession(existing, surface, resolved, contract)
        val reused = session === existing
        val masked =
            session.start(
                deferVisualMaskUntilLayout = true,
                preMaskBeforeLayout = preMaskBeforeLayout,
                deferNativeLayoutOwnershipUntilCommit =
                    deferNativeLayoutOwnershipUntilCommit,
                onLayoutReady = { maskedViews ->
                    onKeyguardFamilyLayoutReady(
                        session = session,
                        surface = surface,
                        maskedViews = maskedViews,
                        reused = reused,
                    )
                },
            )
        if (
            keyguardFamilyCurrent !== session ||
                keyguardFamilySurface != surface
        ) {
            return Result.Failure(
                surface.surfaceName +
                    (if (reused) "-reuse-aborted-after-fail-native" else "-activation-aborted-after-fail-native"),
            )
        }
        return startResult(session, masked, reused = reused)
    }

    private fun deactivateKeyguardFamily(
        surface: KeyguardFamilySurface,
        source: String,
    ): Result {
        if (keyguardFamilySurface != surface) {
            return Result.Inactive(0)
        }
        val session = keyguardFamilyCurrent ?: return Result.Inactive(0)
        keyguardFamilyCurrent = null
        keyguardFamilySurface = null
        return try {
            val restored = stopFamily(session, source)
            keyguardFamilySinks?.event?.invoke(
                surface.eventPrefix + " inactive source=" + source +
                    LOG_RESTORED_VIEWS + restored,
            )
            Result.Inactive(restored)
        } finally {
            keyguardFamilySinks = null
        }
    }

    @Synchronized
    fun ownsBatteryContainer(candidate: ViewGroup): Boolean =
        current?.ownsBatteryContainer(candidate) == true

    @Synchronized
    fun ownsKeyguardBatteryContainer(candidate: ViewGroup): Boolean =
        keyguardFamilySurface == KeyguardFamilySurface.KEYGUARD &&
            keyguardFamilyCurrent?.ownsBatteryContainer(candidate) == true

    /** CC presentation receives native targets but never takes ownership of their lifecycle. */
    internal data class CcPresentationTarget(
        val host: ViewGroup,
        val statusIcons: ViewGroup,
        val batteryContainer: ViewGroup,
        val battery: View,
        val batteryCarrier: View,
    )

    internal data class CcPresentationHandlers(
        val onEvent: (String) -> Unit,
        val isDetailedDiagnosticsEnabled: () -> Boolean,
        val onFailNative: (String) -> Unit,
        val onReady: (Result.Active) -> Unit,
    )

    private class KeyguardFamilyHandlers(
        val onEvent: (String) -> Unit,
        val onFailNative: (String) -> Unit,
        val onReady: (Result.Active) -> Unit,
    )

    @Synchronized
    fun activateCc(
        target: CcPresentationTarget,
        handlers: CcPresentationHandlers,
    ): Result {
        val (host, statusIcons, batteryContainer, battery, batteryCarrier) = target
        if (Looper.myLooper() !== Looper.getMainLooper()) {
            return Result.Failure(REASON_MAIN_THREAD_REQUIRED)
        }
        if (ccRetirement.pending != null) return Result.Failure("control-center-release-incomplete")
        if (baseHookCount != BASE_HOOK_COUNT) {
            return Result.Failure(REASON_HOOKS_NOT_READY, retryAfterLayout = true)
        }
        if (host !== batteryContainer || host.javaClass.name != BATTERY_CONTAINER) {
            return Result.Failure("fake-status-bar-area-mismatch")
        }
        if (statusIcons.javaClass.name != STATUS_ICON_CONTAINER) {
            return Result.Failure("status-icon-group-type-mismatch")
        }
        if (battery.javaClass.name != BATTERY_VIEW) {
            return Result.Failure("battery-view-type-mismatch")
        }

        val field =
            ignoredSlotsField
                ?: return Result.Failure(REASON_IGNORED_SLOTS_FIELD_UNAVAILABLE)
        val addMethod =
            addIgnoredSlotsMethod
                ?: return Result.Failure(REASON_ADD_IGNORED_SLOTS_METHOD_UNAVAILABLE)
        val setMethod =
            setIgnoredSlotsMethod
                ?: return Result.Failure("set-ignored-slots-method-unavailable")
        val hideField =
            batteryHideField
                ?: return Result.Failure(REASON_BATTERY_HIDE_FIELD_UNAVAILABLE)
        nativeLayoutPrerequisiteFailure(
            field, statusIcons, batteryCarrier, retryAfterLayout = true,
        )?.let { return it }

        return startCcPresentation(
            target = target,
            handlers = handlers,
            contract = PresentationNativeContracts(
                field, addMethod, setMethod, IgnoreScope.SESSION, hideField,
            ),
        )
    }

    /** Native readiness and reuse are one CC owner transition after exact preflight. */
    private fun startCcPresentation(
        target: CcPresentationTarget,
        handlers: CcPresentationHandlers,
        contract: PresentationNativeContracts,
    ): Result {
        val (host, statusIcons, batteryContainer, battery, batteryCarrier) = target
        val (onEvent, isDetailedDiagnosticsEnabled, onFailNative, onReady) = handlers
        controlCenterSinks = ActivationSinks(guardedDiagnostic(onEvent), onFailNative, onReady)

        val existing = controlCenterCurrent
        val sameHost =
            existing?.matches(
                host = host,
                statusIcons = statusIcons,
                batteryContainer = batteryContainer,
                battery = battery,
                batteryCarrier = batteryCarrier,
            ) == true
        if (!sameHost && (host.width <= 0 || host.layoutParams?.width != host.width)) {
            // The fake carrier must finish the native width layout before projection.
            return Result.Failure("fake-carrier-native-layout-pending", retryAfterLayout = true)
        }
        val session = if (sameHost) {
            existing
        } else {
            existing?.let { stopCc(it, "host-replaced") }
            Session(
                native = PresentationNativeViews(host, statusIcons, batteryContainer, battery, batteryCarrier),
                contract = contract,
                surface = PresentationSurface("control-center-fake", "controlCenterPresentation", true),
                callbacks = PresentationCallbacks(
                    onEvent = { event -> controlCenterSinks?.event?.invoke(event) },
                    onFailure = ::onCcSessionFailure,
                    isDetailedDiagnosticsEnabled = isDetailedDiagnosticsEnabled,
                ),
            ).also { created ->
                controlCenterCurrent = created
            }
        }
        val masked =
            session.start(
                deferVisualMaskUntilLayout = true,
                onLayoutReady = { maskedViews ->
                    onCcLayoutReady(
                        session = session,
                        maskedViews = maskedViews,
                        reused = sameHost,
                    )
                },
            )
        if (
            controlCenterCurrent !== session
        ) {
            return Result.Failure(
                if (sameHost) "control-center-reuse-aborted-after-fail-native"
                else "control-center-activation-aborted-after-fail-native",
            )
        }
        return startResult(session, masked, reused = sameHost)
    }

    @Synchronized
    fun adoptCcLayoutAfterHotReload(): Result {
        val session =
            controlCenterCurrent
                ?: return Result.Inactive(0)
        val masked =
            session.adoptTransferredCompactLayout()
                ?: return Result.Failure(
                    "transferred-compact-layout-adoption-failed",
                )
        if (
            controlCenterCurrent !== session
        ) {
            return Result.Failure(
                "transferred-compact-layout-aborted-after-fail-native",
            )
        }
        return Result.Active(
            representedSlots = representedSlots.size,
            maskedViews = masked,
            reused = true,
        )
    }

    @Synchronized
    fun deactivateCc(source: String): Result {
        val session =
            controlCenterCurrent
                ?: return Result.Inactive(0)
        controlCenterCurrent = null
        return try {
            val restored = stopCc(session, source)
            controlCenterSinks?.event?.invoke(
                "controlCenterPresentation inactive source=" + source +
                    LOG_RESTORED_VIEWS + restored,
            )
            Result.Inactive(restored)
        } finally {
            controlCenterSinks = null
        }
    }

    @Synchronized
    fun failCcPresentation(reason: String): Boolean {
        val session = controlCenterCurrent ?: return false
        onCcSessionFailure(session, reason)
        return true
    }

    @Synchronized
    fun deactivate(source: String): Result {
        val session = current ?: return Result.Inactive(0)
        current = null
        steadyPeerMirrorActive = false
        steadyPeerMirrorHiddenSlots = emptySet()
        controlCenterCurrent?.updateSteadyPeerMirror(active = false, hiddenSlots = emptySet())
        val restored = stopHome(session, source)
        eventSink?.invoke(
            "homePresentation inactive source=" + source +
                LOG_RESTORED_VIEWS + restored,
        )
        return Result.Inactive(restored)
    }

    @Synchronized
    @Suppress("TooGenericExceptionCaught")
    fun releaseGenerationForHotReload(
        requestLayout: Boolean = true,
    ): Int {
        val failures = ArrayList<Throwable>(1)
        fun stop(release: () -> Int): Int =
            try {
                release()
            } catch (error: Throwable) {
                rethrowFatal(error)
                failures.add(error)
                0
            }

        val cc = controlCenterCurrent ?: ccRetirement.pending
        controlCenterCurrent = null
        val controlCenterRestored = stop {
            cc?.let { stopCc(it, HOT_RELOAD_OLD_GENERATION, requestLayout) } ?: 0
        }

        val home = current ?: homeRetirement.pending
        current = null
        val homeRestored = stop {
            home?.let { stopHome(it, HOT_RELOAD_OLD_GENERATION, requestLayout) } ?: 0
        }

        val keyguard = keyguardFamilyCurrent ?: familyRetirement.pending
        keyguardFamilyCurrent = null
        keyguardFamilySurface = null
        val keyguardFamilyRestored = stop {
            keyguard?.let { stopFamily(it, HOT_RELOAD_OLD_GENERATION, requestLayout) } ?: 0
        }

        clearPresentationCallbacksAndPeerState()

        throwIfCleanupIncomplete("hotReload-release-incomplete", failures)
        return homeRestored + keyguardFamilyRestored + controlCenterRestored
    }

    // Preserve unhook receipts when cleanup fails; release independent owners.
    @Synchronized
    @Suppress("TooGenericExceptionCaught")
    fun resetRuntimeState(source: String) {
        val failures = ArrayList<Throwable>(1)
        fun unhook(handle: HookHandle?): HookHandle? {
            if (handle == null) return null
            return try {
                handle.unhook()
                null
            } catch (error: Throwable) {
                rethrowFatal(error)
                failures.add(error)
                handle
            }
        }
        // Retry only receipts retired before this reset, not a second time on the same event.
        val priorCc = ccRetirement.pending?.takeIf { it !== controlCenterCurrent }
        val priorFamily = familyRetirement.pending?.takeIf { it !== keyguardFamilyCurrent }
        val priorHome = homeRetirement.pending?.takeIf { it !== current }
        releaseAttempt(failures) { deactivateCc(source) }
        releaseAttempt(failures) { deactivateAod(source) }
        releaseAttempt(failures) { deactivateKeyguard(source) }
        releaseAttempt(failures) { deactivate(source) }
        releaseAttempt(failures) { priorCc?.let { stopCc(it, source) } }
        releaseAttempt(failures) { priorFamily?.let { stopFamily(it, source) } }
        releaseAttempt(failures) { priorHome?.let { stopHome(it, source) } }
        val failedMeasure = unhook(measureHook)
        val failedLayout = unhook(layoutHook)
        val failedBatteryHide = unhook(batteryHideHook)
        val failedIsland = unhook(islandShowingHook)
        val failedPrivacyState = unhook(privacyStateHook)
        val failedHomeMoveGate = unhook(homeMoveGateHook)
        clearInstallState()
        // Unremoved Hooks still belong to this source: do not reinstall duplicates.
        measureHook = failedMeasure
        layoutHook = failedLayout
        batteryHideHook = failedBatteryHide
        islandShowingHook = failedIsland
        privacyStateHook = failedPrivacyState
        homeMoveGateHook = failedHomeMoveGate
        throwIfCleanupIncomplete("presentation-reset-incomplete", failures)
    }

    @Synchronized
    fun cleanupLegacyParticipant(host: Any): LegacyCleanupResult {
        val group =
            NativeParticipantAccess.groupFor(host)
                ?: return LegacyCleanupResult.Failure("status-icon-group-missing")
        val legacyView = NativeStatusSlots.findSlotView(group, LEGACY_SLOT)
        val handles =
            when (val resolution = NativeParticipantAccess.resolve(host)) {
                is NativeParticipantAccess.ResolveResult.Ready -> resolution.handles
                is NativeParticipantAccess.ResolveResult.Failure -> {
                    return if (legacyView == null) {
                        LegacyCleanupResult.NotPresent
                    } else {
                        LegacyCleanupResult.Failure(resolution.reason)
                    }
                }
            }
        val holder = NativeStatusSlots.iconHolder(handles, LEGACY_SLOT)
        if (legacyView == null && holder == null) {
            return LegacyCleanupResult.NotPresent
        }
        val removal =
            NativeStatusSlots.removal(handles.controller.javaClass)
                ?: return LegacyCleanupResult.Failure("legacy-removal-contract-missing")
        val removed =
            runCatching {
                NativeStatusSlots.invokeRemoval(handles, removal, LEGACY_SLOT)
                NativeStatusSlots.clearBindableEntries(handles, LEGACY_SLOT)
                NativeStatusSlots.findSlotView(group, LEGACY_SLOT) == null &&
                    NativeStatusSlots.iconHolder(handles, LEGACY_SLOT) == null
            }.getOrElse { error ->
                rethrowFatal(error)
                false
            }
        return if (removed) {
            LegacyCleanupResult.Removed
        } else {
            LegacyCleanupResult.Failure("legacy-removal-verification-failed")
        }
    }

    // A post-native owner failure must not replace the framework method's result.
    @Suppress("TooGenericExceptionCaught")
    private inline fun afterNativeCallback(
        session: Session?,
        source: String,
        action: () -> Unit,
    ) {
        if (session == null) return
        try {
            action()
        } catch (error: Throwable) {
            rethrowFatal(error)
            session.reportCallbackFailure(source, error)
            try {
                synchronized(this) {
                    when {
                        current === session -> onSessionFailure(session, source)
                        controlCenterCurrent === session -> onCcSessionFailure(session, source)
                        keyguardFamilyCurrent === session -> onKeyguardFamilySessionFailure(session, source)
                    }
                }
            } catch (cleanup: Throwable) {
                rethrowFatal(cleanup)
                session.reportCallbackFailure(source, error, cleanup)
            }
        }
    }

    // Both native callbacks use the same surface precedence under the owner monitor.
    private inline fun findPresentationSession(matches: (Session) -> Boolean): Session? =
        synchronized(this) {
            controlCenterCurrent?.takeIf(matches)
                ?: current?.takeIf(matches)
                ?: keyguardFamilyCurrent?.takeIf(matches)
        }

    private fun layoutHooker(refreshMasksAfter: Boolean): Hooker =
        Hooker { chain ->
            val target = optionalNativeRead { chain.thisObject as? ViewGroup }
                ?: return@Hooker chain.proceed()
            val session =
                findPresentationSession { candidate -> candidate.owns(target) }
                    ?: return@Hooker chain.proceed()

            val result = session.withRepresentedSlotsIgnored {
                if (refreshMasksAfter) HomeRenderSession.observeNativeLayout(target) { chain.proceed() }
                else chain.proceed()
            }
            if (refreshMasksAfter) emitDiagnostic { session.observeNativeFakeCarrierGeometry() }
            afterNativeCallback(
                session,
                if (refreshMasksAfter) "layout-post-native" else "measure-post-native",
            ) {
                if (refreshMasksAfter) {
                    syncPeerMirrorAfterLayout(session)
                }
                if (
                    refreshMasksAfter &&
                    session.reconcileCcNativeLayout() &&
                    session.validateNativeLayoutBeforeVisualMask()
                ) {
                    val masked = session.refreshClipMasks()
                    session.onNativeLayoutCompleted(masked)
                }
            }
            result
        }

    private fun islandShowingHooker(): Hooker =
        Hooker { chain ->
            val nativeResult = chain.proceed()
            val nativeShowing =
                nativeResult as? Boolean
                    ?: return@Hooker nativeResult
            val target =
                optionalNativeRead { chain.thisObject as? ViewGroup }
                    ?: return@Hooker nativeResult
            val session =
                synchronized(this) {
                    controlCenterCurrent
                        ?.takeIf { candidate -> candidate.owns(target) }
                } ?: return@Hooker nativeResult
            val exposed =
                SteadyPeerMirrorPolicy.exposeFakeIslandShowing(
                    nativeIslandShowing = nativeShowing,
                    steadyMirrorActive = session.isSteadyPeerMirrorActive(),
                )
            if (nativeShowing && !exposed) {
                session.reportSteadyPeerMirrorIslandSuppression()
            }
            exposed
        }

    private fun syncPeerMirrorAfterLayout(session: Session): Boolean {
        val role =
            synchronized(this) {
                when {
                    current === session -> HOME_SURFACE
                    controlCenterCurrent === session -> CONTROL_CENTER_FAKE_SURFACE
                    else -> null
                }
            } ?: return false

        if (role == HOME_SURFACE) {
            if (synchronized(this) { controlCenterSourceScene != SourceScene.HOME }) return false

            val snapshot = session.captureSteadyPeerMirror()
            var changed = false
            val fake =
                synchronized(this) {
                    changed =
                        steadyPeerMirrorActive != snapshot.active ||
                            steadyPeerMirrorHiddenSlots != snapshot.hiddenSlots
                    steadyPeerMirrorActive = snapshot.active
                    steadyPeerMirrorHiddenSlots = snapshot.hiddenSlots
                    if (changed) {
                        emitDiagnostic {
                            eventSink?.invoke(
                                "steadyPeerMirror source=home active=" + snapshot.active +
                                    " hiddenSlots=[" +
                                    snapshot.hiddenSlots.sorted().joinToString(",") +
                                    "] authority=home-native-island-state",
                            )
                        }
                    }
                    controlCenterCurrent
                }
            fake?.updateSteadyPeerMirror(
                active = snapshot.active,
                hiddenSlots = snapshot.hiddenSlots,
            )
            return changed
        }

        val snapshot =
            synchronized(this) {
                if (controlCenterSourceScene == SourceScene.HOME) {
                    SteadyPeerMirrorSnapshot(
                        active = steadyPeerMirrorActive,
                        hiddenSlots = steadyPeerMirrorHiddenSlots,
                    )
                } else {
                    SteadyPeerMirrorSnapshot(false, emptySet())
                }
            }
        session.updateSteadyPeerMirror(
            active = snapshot.active,
            hiddenSlots = snapshot.hiddenSlots,
        )
        return false
    }
    private fun batteryLayoutStateHooker(source: String): Hooker =
        Hooker { chain ->
            val target = optionalNativeRead { chain.thisObject as? ViewGroup }
                ?: return@Hooker chain.proceed()
            val result = chain.proceed()
            val session =
                findPresentationSession { candidate -> candidate.ownsBatteryContainer(target) }
            afterNativeCallback(session, source) {
                session?.syncEndReservation()
            }
            result
        }

    @Synchronized
    private fun onSessionFailure(session: Session, reason: String) {
        if (current !== session) return
        current = null
        steadyPeerMirrorActive = false
        steadyPeerMirrorHiddenSlots = emptySet()
        releaseAll(
            { controlCenterCurrent?.updateSteadyPeerMirror(active = false, hiddenSlots = emptySet()) },
            { stopHome(session, FAIL_NATIVE_SOURCE_PREFIX + reason) },
            { eventSink?.invoke("homePresentation failNative reason=" + reason) },
            { failNativeSink?.invoke(reason) },
        )
    }

    @Synchronized
    private fun onKeyguardFamilySessionFailure(session: Session, reason: String) {
        if (keyguardFamilyCurrent !== session) return
        val surface = keyguardFamilySurface ?: return
        keyguardFamilyCurrent = null
        keyguardFamilySurface = null
        try {
            releaseAll(
                { stopFamily(session, FAIL_NATIVE_SOURCE_PREFIX + reason) },
                {
                    keyguardFamilySinks?.event?.invoke(
                        surface.eventPrefix + " failNative reason=" + reason,
                    )
                },
                { keyguardFamilySinks?.failNative?.invoke(reason) },
            )
        } finally {
            keyguardFamilySinks = null
        }
    }

    @Synchronized
    private fun onKeyguardFamilyLayoutReady(
        session: Session,
        surface: KeyguardFamilySurface,
        maskedViews: Int,
        reused: Boolean,
    ) {
        if (
            keyguardFamilyCurrent !== session ||
            keyguardFamilySurface != surface
        ) {
            return
        }
        val active =
            Result.Active(
                representedSlots = representedSlots.size,
                maskedViews = maskedViews,
                reused = reused,
            )
        keyguardFamilySinks?.event?.invoke(
            surface.eventPrefix +
                " active carrier=MiuiStatusBatteryContainer.overlay " +
                LOG_REPRESENTED_SLOTS + representedSlots.joinToString(",") +
                LOG_MASKED_VIEWS + maskedViews +
                LOG_NATIVE_IGNORED_SLOT_EXCLUSION +
                LOG_CARRIER_RESERVATION_END_PADDING +
                LOG_BATTERY_CARRIER_CLIP_AUTHORITY +
                "motion=keyguard-system-icons-inherited cutover=" +
                if (surface == KeyguardFamilySurface.AOD) {
                    "stable-aod-layout-ready"
                } else {
                    "compact-layout-ready"
                },
        )
        keyguardFamilySinks?.ready?.invoke(active)
    }

    @Synchronized
    private fun onCcLayoutReady(
        session: Session,
        maskedViews: Int,
        reused: Boolean,
    ) {
        if (controlCenterCurrent !== session) {
            return
        }
        val active =
            Result.Active(
                representedSlots = representedSlots.size,
                maskedViews = maskedViews,
                reused = reused,
            )
        controlCenterSinks?.event?.invoke(
            "controlCenterPresentation active carrier=QS_FAKE.system_icon_area " +
                LOG_REPRESENTED_SLOTS + representedSlots.joinToString(",") +
                LOG_MASKED_VIEWS + maskedViews +
                LOG_NATIVE_IGNORED_SLOT_EXCLUSION +
                "carrierReservation=status-icons-end-padding(native-fake-width-observed) " +
                LOG_BATTERY_CARRIER_CLIP_AUTHORITY +
                "cutover=compact-layout-ready nativeLayoutReservationOwner=single",
        )
        controlCenterSinks?.ready?.invoke(active)
    }

    @Synchronized
    private fun onCcSessionFailure(session: Session, reason: String) {
        if (controlCenterCurrent !== session) return
        controlCenterCurrent = null
        try {
            releaseAll(
                { stopCc(session, FAIL_NATIVE_SOURCE_PREFIX + reason) },
                { controlCenterSinks?.event?.invoke("controlCenterPresentation failNative reason=" + reason) },
                { controlCenterSinks?.failNative?.invoke(reason) },
            )
        } finally {
            controlCenterSinks = null
        }
    }

    private fun rollbackInstall(
        reason: String,
        handles: List<HookHandle>,
    ): String {
        val remaining = handles.filter { it.unhookFailed() }
        clearInstallState()
        measureHook = remaining.firstOrNull { it.id == MEASURE_HOOK_ID }
        layoutHook = remaining.firstOrNull { it.id == LAYOUT_HOOK_ID }
        batteryHideHook = remaining.firstOrNull { it.id == BATTERY_HIDE_HOOK_ID }
        islandShowingHook = remaining.firstOrNull { it.id == ISLAND_SHOWING_HOOK_ID }
        privacyStateHook = remaining.firstOrNull { it.id == PRIVACY_STATE_HOOK_ID }
        return if (remaining.isEmpty()) reason else reason + "-hook-cleanup-failed"
    }

    private fun clearPresentationCallbacksAndPeerState() {
        controlCenterSinks = null
        eventSink = null
        failNativeSink = null
        keyguardFamilySinks = null
        controlCenterSourceScene = SourceScene.UNKNOWN
        steadyPeerMirrorActive = false
        steadyPeerMirrorHiddenSlots = emptySet()
    }

    private fun clearInstallState() {
        measureHook = null
        layoutHook = null
        batteryHideHook = null
        islandShowingHook = null
        privacyStateHook = null
        homeMoveGateHook = null
        homeMoveContract = null
        ignoredSlotsField = null
        addIgnoredSlotsMethod = null
        setIgnoredSlotsMethod = null
        batteryHideField = null
        privacyStateField = null
        controlCenterCurrent = null
        keyguardFamilyCurrent = null
        keyguardFamilySurface = null
        clearPresentationCallbacksAndPeerState()
    }

    /** Transient native identities; Session copies only weak references. */
    private class PresentationNativeViews(
        val host: ViewGroup,
        val statusIcons: ViewGroup,
        val batteryContainer: ViewGroup,
        val battery: View,
        val batteryCarrier: View,
    )

    /** Verified ROM contract and its owned ignored-slot scope. */
    private class PresentationNativeContracts(
        val ignoredSlotsField: Field,
        val addIgnoredSlotsMethod: java.lang.reflect.Method?,
        val setIgnoredSlotsMethod: java.lang.reflect.Method?,
        val ignoreScope: IgnoreScope,
        val batteryHideField: Field,
    )

    private class PresentationSurface(
        val surfaceName: String,
        val eventPrefix: String,
        val retainReservationOnWidthLoss: Boolean,
    )

    private class PresentationCallbacks(
        val onEvent: (String) -> Unit,
        val onFailure: (Session, String) -> Unit,
        val isDetailedDiagnosticsEnabled: () -> Boolean = { true },
    )

    private class Session(
        native: PresentationNativeViews,
        contract: PresentationNativeContracts,
        surface: PresentationSurface,
        callbacks: PresentationCallbacks,
    ) : View.OnAttachStateChangeListener {
        private val ignoredSlotsField = contract.ignoredSlotsField
        private val addIgnoredSlotsMethod = contract.addIgnoredSlotsMethod
        private val setIgnoredSlotsMethod = contract.setIgnoredSlotsMethod
        private val ignoreScope = contract.ignoreScope
        private val batteryHideField = contract.batteryHideField
        private var surfaceName = surface.surfaceName
        private var eventPrefix = surface.eventPrefix
        private val retainReservationOnWidthLoss = surface.retainReservationOnWidthLoss
        private val onEvent = callbacks.onEvent
        private val onFailure = callbacks.onFailure
        private val isDetailedDiagnosticsEnabled = callbacks.isDetailedDiagnosticsEnabled
        private val host = WeakReference(native.host)
        private val statusIcons = WeakReference(native.statusIcons)
        private val batteryContainer = WeakReference(native.batteryContainer)
        private val battery = WeakReference(native.battery)
        private val batteryCarrier = WeakReference(native.batteryCarrier)
        private fun onFailNative(reason: String) = onFailure(this, reason)

        private enum class Lifecycle {
            CREATED,
            RUNNING,
            STOPPED,
        }

        private var lifecycle = Lifecycle.CREATED
        private val active: Boolean
            get() = lifecycle != Lifecycle.STOPPED
        private val started: Boolean
            get() = lifecycle != Lifecycle.CREATED
        private var deferVisualMaskUntilLayout = false
        private var compactLayoutReady = false
        private var layoutReadyCallback: ((Int) -> Unit)? = null
        private var lastReservationDelta: Int? = null
        private var steadyPeerMirrorActive = false
        private var steadyPeerMirrorHiddenSlots: Set<String> = emptySet()
        private var mirrorIslandSuppressionLogged = false
        private var nativePadding: PaddingState? = null
        private var appliedPadding: PaddingState? = null
        private val homeReservationClip = HomeReservationClipLease()
        // One temporary FAKE width receipt; native owns every unleased epoch.
        private var ccNativeWidthPx: Int? = null
        private var ccAppliedWidthPx: Int? = null
        private var lastObservedNativeFakeWidthPx: Int? = null
        private var batteryWidthUnavailable = false
        private var aodPeersReleased = false
        private var aodBatteryReleased = false
        private var nativeLayoutOwnershipDeferred = false
        private var ownedPersistentIgnoredSlots: List<String>? = null
        private val clipStates = mutableListOf<ClipState>()
        private val mirroredPeerClipStates = mutableListOf<ClipState>()
        // Both views report width changes to the same reservation owner.
        private val reservationWidthListener =
            View.OnLayoutChangeListener {
                    _,
                    left,
                    _,
                    right,
                    _,
                    oldLeft,
                    _,
                    oldRight,
                    _,
                ->
                if (right - left != oldRight - oldLeft) {
                    syncEndReservation()
                }
            }

        // Native QS_FAKE's own width changes on rotation, independently of
        // battery/carrier layout. Reconcile its receipt after a complete frame.
        private val ccFakeHostLayoutListener =
            View.OnLayoutChangeListener {
                    _,
                    left,
                    _,
                    right,
                    _,
                    oldLeft,
                    _,
                    oldRight,
                    _,
                ->
                if (right - left != oldRight - oldLeft) awaitCcFakeHostReflow()
            }
        private var ccReflowObserver: ViewTreeObserver? = null
        private var ccReflowListener: ViewTreeObserver.OnPreDrawListener? = null

        private fun releaseCcReflowListener() {
            val observer = ccReflowObserver
            val listener = ccReflowListener
            if (observer != null && listener != null && observer.isAlive) {
                observer.removeOnPreDrawListener(listener)
            }
            ccReflowObserver = null
            ccReflowListener = null
        }

        private fun awaitCcFakeHostReflow() {
            if (surfaceName != CONTROL_CENTER_FAKE_SURFACE ||
                !active || !started || !compactLayoutReady
            ) return
            val fakeHost = host.get()?.takeIf { it.isAttachedToWindow } ?: return
            val observer = fakeHost.viewTreeObserver.takeIf { it.isAlive } ?: return
            if (ccReflowListener != null) {
                if (ccReflowObserver === observer) return
                // A rotated/replaced native tree may leave an old observer alive.
                releaseCcReflowListener()
            }
            val listener = ViewTreeObserver.OnPreDrawListener {
                afterNativeCallback(this, "cc-fake-host-reflow-pre-draw") {
                    val nativeParent = fakeHost.parent as? View
                    val peerRow = statusIcons.get()
                    if (!active || !started || !compactLayoutReady ||
                        !fakeHost.isAttachedToWindow
                    ) {
                        releaseCcReflowListener()
                    } else if (
                        nativeParent?.isLayoutRequested != true &&
                        peerRow?.isLayoutRequested == false &&
                        nativeFakeCarrierLayoutSettled()
                    ) {
                        val applied = ccAppliedWidthPx
                        val replaced =
                            applied != null &&
                                FakeCarrierNativeGeometryPolicy.nativeReplacedLease(
                                    applied,
                                    fakeHost.layoutParams?.width ?: -1,
                                )
                        if (!syncEndReservation()) {
                            releaseCcReflowListener()
                        } else if (replaced && ccAppliedWidthPx == null) {
                            // Do not reborrow in the callback that yielded
                            // SystemUI's new width. Recheck its next drawn frame.
                            fakeHost.postInvalidateOnAnimation()
                        } else {
                            releaseCcReflowListener()
                        }
                    }
                }
                true
            }
            ccReflowObserver = observer
            ccReflowListener = listener
            observer.addOnPreDrawListener(listener)
        }

        // One native traversal is needed after applying persistent ignored slots.
        // A child's onLayout may finish before its parent's isLayoutRequested clears;
        // commit CC cutover only at pre-draw, after the complete native layout.
        private var ccCutoverObserver: ViewTreeObserver? = null
        private var ccCutoverListener: ViewTreeObserver.OnPreDrawListener? = null

        private fun releaseCcCutoverListener() {
            val observer = ccCutoverObserver
            val listener = ccCutoverListener
            ccCutoverObserver = null
            ccCutoverListener = null
            if (observer?.isAlive == true && listener != null) {
                observer.removeOnPreDrawListener(listener)
            }
        }

        private fun awaitCcNativeLayout(group: ViewGroup) {
            if (
                surfaceName != CONTROL_CENTER_FAKE_SURFACE ||
                !active || !started || !deferVisualMaskUntilLayout ||
                compactLayoutReady || nativeLayoutOwnershipDeferred ||
                ccCutoverListener != null
            ) return
            val observer = group.viewTreeObserver
            if (!observer.isAlive) {
                onEvent(eventPrefix + " nativeCutover=deferred reason=view-tree-unavailable")
                return
            }

            val listener = ViewTreeObserver.OnPreDrawListener {
                var draw = true
                afterNativeCallback(this, "cc-native-cutover-pre-draw") {
                    if (!active || !started || compactLayoutReady || nativeLayoutOwnershipDeferred) {
                        releaseCcCutoverListener()
                    } else if (shouldAdoptNativeLayout(group)) {
                        if (!syncEndReservation()) {
                            releaseCcCutoverListener()
                        } else if (shouldAdoptNativeLayout(group)) {
                            releaseCcCutoverListener()
                            val masked = refreshClipMasks()
                            onNativeLayoutCompleted(masked, "native-pre-draw-after-complete-layout")
                        } else if (group.isLayoutRequested) {
                            // An end-padding write requested a second native measure pass.
                            draw = false
                        }
                    }
                    // A completed native frame with no pending layout and an
                    // invalid host contract cannot become ready by waiting longer.
                    // Release the affected CC owner instead of leaving ignored
                    // slots active with no replacement visual.
                    val nativeHost = host.get()
                    if (
                        ccCutoverListener != null &&
                        nativeHost?.isAttachedToWindow == true &&
                        !nativeHost.isLayoutRequested &&
                        !group.isLayoutRequested &&
                        group.isLaidOut &&
                        !nativeFakeCarrierLayoutSettled()
                    ) {
                        releaseCcCutoverListener()
                        onFailNative("fake-native-carrier-layout-contract-invalid")
                    }
                }
                draw
            }
            ccCutoverObserver = observer
            ccCutoverListener = listener
            observer.addOnPreDrawListener(listener)
            if (!group.isLayoutRequested) group.requestLayout()
            onEvent(
                eventPrefix + " nativeCutover=await-native-layout" +
                    " iconsLayoutRequested=" + group.isLayoutRequested +
                    " hostSettled=" + nativeFakeCarrierLayoutSettled(),
            )
        }

        fun matches(
            host: ViewGroup,
            statusIcons: ViewGroup,
            batteryContainer: ViewGroup,
            battery: View,
            batteryCarrier: View,
        ): Boolean =
            active &&
                this.host.get() === host &&
                this.statusIcons.get() === statusIcons &&
                this.batteryContainer.get() === batteryContainer &&
                this.battery.get() === battery &&
                this.batteryCarrier.get() === batteryCarrier

        fun owns(candidate: ViewGroup): Boolean =
            active && statusIcons.get() === candidate

        fun ownsBatteryContainer(candidate: ViewGroup): Boolean =
            active && batteryContainer.get() === candidate

        fun reportCallbackFailure(source: String, error: Throwable, cleanup: Throwable? = null) {
            emitDiagnostic {
                onEvent(
                    eventPrefix + " callback source=" + source +
                        " state=" +
                        (if (cleanup == null) "callback-failed" else "cleanup-incomplete") +
                        " errorType=" + error.javaClass.name +
                        (cleanup?.let { " cleanupErrorType=" + it.javaClass.name } ?: ""),
                )
            }
        }

        fun retargetPresentation(
            surfaceName: String,
            eventPrefix: String,
        ) {
            if ((aodPeersReleased || aodBatteryReleased) && this.surfaceName != surfaceName) {
                onAodIconTransition(toLockScreen = false)
            }
            this.surfaceName = surfaceName
            this.eventPrefix = eventPrefix
        }

        fun hasPresentationClaim(): Boolean =
            active &&
                (
                    ownedPersistentIgnoredSlots != null ||
                        aodBatteryReleased ||
                        clipStates.isNotEmpty() ||
                        appliedPadding != null ||
                        homeReservationClip.owned ||
                        ccAppliedWidthPx != null
                )

        fun nativeHomeBatteryHidden(): Boolean? {
            if (!active || surfaceName != HOME_SURFACE) return null
            val container = batteryContainer.get() ?: return null
            return optionalNativeRead { batteryHideField.getBoolean(container) }
        }

        fun nativeHomePrivacyOccupiesEnd(): Boolean? {
            if (!active || surfaceName != HOME_SURFACE) return null
            val container = batteryContainer.get() ?: return null
            val field = privacyStateField ?: return null
            val state = optionalNativeRead { (field.get(container) as? Enum<*>)?.name }
                ?: return null
            return HomePrivacyLayoutPolicy.occupiesEnd(state)
        }

        fun isNativeCarrierPresentationVisible(): Boolean {
            val carrier = batteryContainer.get() ?: return false
            return active &&
                carrier.isAttachedToWindow &&
                carrier.visibility == View.VISIBLE &&
                carrier.alpha > 0f &&
                carrier.isShown
        }

        fun ownedRepresentedSlots(): Set<String> {
            if (!active || !compactLayoutReady) return emptySet()
            return clipStates
                .mapNotNull { state ->
                    state.view.get()
                        ?.let(NativeStatusSlots::slotOf)
                        ?.takeIf(representedSlots::contains)
                }
                .toSet()
        }

        fun start(
            deferVisualMaskUntilLayout: Boolean = false,
            preMaskBeforeLayout: Boolean = false,
            deferNativeLayoutOwnershipUntilCommit: Boolean = false,
            onLayoutReady: ((Int) -> Unit)? = null,
        ): Int {
            this.deferVisualMaskUntilLayout = deferVisualMaskUntilLayout
            this.layoutReadyCallback = onLayoutReady
            return if (started) {
                restartPresentation(preMaskBeforeLayout, deferNativeLayoutOwnershipUntilCommit)
            } else {
                startPresentation(preMaskBeforeLayout, deferNativeLayoutOwnershipUntilCommit)
            }
        }

        private fun restartPresentation(
            preMaskBeforeLayout: Boolean,
            deferNativeLayoutOwnershipUntilCommit: Boolean,
        ): Int {
            if (
                nativeLayoutOwnershipDeferred &&
                !deferNativeLayoutOwnershipUntilCommit
            ) {
                val group =
                    statusIcons.get()
                        ?: run {
                            onFailNative(REASON_STATUS_ICON_GROUP_RELEASED)
                            return 0
                        }
                nativeLayoutOwnershipDeferred = false
                compactLayoutReady = false
                if (!applyPersistentIgnoredSlots(group)) return 0
                if (!syncEndReservation()) return 0
                onEvent(
                    eventPrefix +
                        " deferredLayoutRetarget state=resumed" +
                        " nativeLayoutOwnership=active" +
                        LOG_NEXT_NATIVE_STATUS_ICON_LAYOUT,
                )
            }
            if (
                deferNativeLayoutOwnershipUntilCommit &&
                ownedPersistentIgnoredSlots == null &&
                appliedPadding == null
            ) {
                nativeLayoutOwnershipDeferred = true
                compactLayoutReady = false
                return refreshClipMasks()
            }
            if (!syncEndReservation()) return 0
            if (isLayoutCutoverReady()) {
                layoutReadyCallback = null
                return refreshClipMasks()
            }
            statusIcons.get()?.let(::awaitCcNativeLayout)
            return if (
                deferVisualMaskUntilLayout && preMaskBeforeLayout
            ) {
                refreshClipMasks()
            } else {
                0
            }
        }

        /** Listener registration is scoped to this live presentation session. */
        private fun registerPresentationLayoutListeners(group: ViewGroup) {
            nativePadding = PaddingState.from(group)
            battery.get()?.addOnLayoutChangeListener(reservationWidthListener)
            batteryCarrier.get()?.addOnLayoutChangeListener(reservationWidthListener)
            if (surfaceName == CONTROL_CENTER_FAKE_SURFACE) {
                host.get()?.addOnLayoutChangeListener(ccFakeHostLayoutListener)
            }
        }

        /** A previously adopted native width is the sole authority for immediate layout readiness. */
        private fun adoptExistingNativeLayout(group: ViewGroup): Int? {
            if (!shouldAdoptNativeLayout(group)) return null
            val masked = refreshClipMasks()
            compactLayoutReady = true
            layoutReadyCallback = null
            onEvent(
                eventPrefix + " layoutReady source=existing-native-status-icons-layout" +
                    LOG_MASKED_VIEWS + masked,
            )
            return masked
        }

        /** Await the existing native layout owner without introducing a visual or timer writer. */
        private fun awaitNativeLayoutVisualHandoff(
            group: ViewGroup,
            preMaskBeforeLayout: Boolean,
        ): Int {
            compactLayoutReady = false
            val preMasked = deferVisualMaskUntilLayout && preMaskBeforeLayout
            val masked =
                if (preMasked) {
                    refreshClipMasks()
                } else {
                    0
                }
            onEvent(
                eventPrefix + " preLayoutVisualMask active=" + preMasked +
                    LOG_MASKED_VIEWS + masked +
                    " fallbackVisual=" +
                    if (preMasked) {
                        "outgoing-guiyuan-or-masked-native-until-layout"
                    } else {
                        "native-until-native-layout"
                    },
            )
            awaitCcNativeLayout(group)
            return masked
        }

        private fun startPresentation(
            preMaskBeforeLayout: Boolean,
            deferNativeLayoutOwnershipUntilCommit: Boolean,
        ): Int {
            lifecycle = Lifecycle.RUNNING
            host.get()?.addOnAttachStateChangeListener(this)
            val group =
                statusIcons.get()
                    ?: run {
                        onFailNative(REASON_STATUS_ICON_GROUP_RELEASED)
                        return 0
                    }
            registerPresentationLayoutListeners(group)
            if (deferNativeLayoutOwnershipUntilCommit) {
                nativeLayoutOwnershipDeferred = true
                compactLayoutReady = false
                val masked = refreshClipMasks()
                onEvent(
                    eventPrefix +
                        " visualHandoff maskedViews=" + masked +
                        " nativeLayoutOwnership=deferred",
                )
                return masked
            }
            if (!applyPersistentIgnoredSlots(group)) return 0
            if (!syncEndReservation()) return 0

            val adopted = adoptExistingNativeLayout(group)
            if (adopted != null) return adopted

            if (deferVisualMaskUntilLayout) {
                return awaitNativeLayoutVisualHandoff(group, preMaskBeforeLayout)
            }

            compactLayoutReady = true
            return refreshClipMasks()
        }

        fun commitDeferredNativeLayoutOwnership(): Int? {
            if (
                !active ||
                !started ||
                !nativeLayoutOwnershipDeferred
            ) {
                return null
            }
            val group =
                statusIcons.get()
                    ?: run {
                        onFailNative(REASON_STATUS_ICON_GROUP_RELEASED)
                        return null
                    }
            nativeLayoutOwnershipDeferred = false
            if (!applyPersistentIgnoredSlots(group)) return null
            if (!syncEndReservation()) return null

            val masked = refreshClipMasks()
            if (
                shouldAdoptNativeLayout(group)
            ) {
                compactLayoutReady = true
                layoutReadyCallback = null
                onEvent(
                    eventPrefix +
                        " deferredLayoutCommit state=ready" +
                        " source=existing-native-status-icons-layout" +
                        LOG_MASKED_VIEWS + masked,
                )
                return masked
            }

            compactLayoutReady = false
            onEvent(
                eventPrefix +
                    " deferredLayoutCommit state=pending" +
                    LOG_MASKED_VIEWS + masked +
                    LOG_NEXT_NATIVE_STATUS_ICON_LAYOUT,
            )
            return masked
        }

        fun releaseAodBatteryMask() {
            if (!active || !started || aodBatteryReleased) return
            val nativeBattery = battery.get()
                ?: run {
                    onFailNative("aod-battery-view-released")
                    return
                }
            val clip = clipStates.firstOrNull { it.view.get() === nativeBattery }
                ?: run {
                    onFailNative("aod-battery-mask-missing")
                    return
                }
            if (!restoreClipState(clip)) {
                onFailNative("aod-battery-mask-restore-failed")
                return
            }
            clipStates.remove(clip)
            aodBatteryReleased = true
            onEvent(eventPrefix + " battery=native owner=original-aod-mode-exit")
        }

        fun onAodIconTransition(toLockScreen: Boolean) {
            if (!active || !started) return
            if (toLockScreen) {
                if (aodPeersReleased) return
                aodPeersReleased = true
                if (!restoreAodPeerClips()) {
                    onFailNative("aod-peer-clip-restore-incomplete")
                    return
                }
                // Restore native peer layout with its visibility, not at session cleanup.
                if (!restoreEndReservation()) {
                    onFailNative("aod-peer-reservation-restore-failed")
                    return
                }
                if (!restorePersistentIgnoredSlots(requestLayout = true)) {
                    onFailNative("aod-peer-restore-failed")
                    return
                }
                onEvent(eventPrefix + " peers=original-icons owner=native-keyguard-animation")
            } else {
                if (!aodPeersReleased && !aodBatteryReleased) return
                val reclaimPeers = aodPeersReleased
                val group = statusIcons.get()
                    ?: run {
                        onFailNative("aod-peer-status-group-released")
                        return
                    }
                aodPeersReleased = false
                aodBatteryReleased = false
                if (reclaimPeers && !syncEndReservation()) return
                refreshClipMasks()
                if (reclaimPeers && !applyPersistentIgnoredSlots(group)) return
                onEvent(eventPrefix + " peers=guiyuan-aod owner=representation")
            }
        }

        private fun restoreAodPeerClips(): Boolean {
            val batteryView = battery.get() ?: return false
            val iterator = clipStates.iterator()
            while (iterator.hasNext()) {
                val state = iterator.next()
                val view = state.view.get()
                if (view !== batteryView) {
                    // A changed native clip is no longer ours; keep a failed restore receipt.
                    if (
                        view != null &&
                        view.clipBounds == state.appliedClip &&
                        !restoreClipState(state)
                    ) {
                        return false
                    }
                    iterator.remove()
                }
            }
            return true
        }

        /** Always attempt independent unregisters; keep each failure receipt. */
        private fun releasePresentationListeners(failures: MutableList<Throwable>) {
            releaseAttempt(failures) { releaseCcCutoverListener() }
            releaseAttempt(failures) { releaseCcReflowListener() }
            releaseAttempt(failures) { host.get()?.removeOnLayoutChangeListener(ccFakeHostLayoutListener) }
            releaseAttempt(failures) { host.get()?.removeOnAttachStateChangeListener(this) }
            releaseAttempt(failures) {
                battery.get()?.removeOnLayoutChangeListener(reservationWidthListener)
            }
            releaseAttempt(failures) {
                batteryCarrier.get()?.removeOnLayoutChangeListener(reservationWidthListener)
            }
        }

        fun stop(
            source: String,
            requestLayout: Boolean = true,
        ): Int {
            // A previous stop may have failed to unregister a listener after receipts cleared.
            lifecycle = Lifecycle.STOPPED
            aodPeersReleased = false
            aodBatteryReleased = false
            layoutReadyCallback = null
            compactLayoutReady = false
            nativeLayoutOwnershipDeferred = false
            deferVisualMaskUntilLayout = false

            val failures = ArrayList<Throwable>(1)
            releasePresentationListeners(failures)

            var reservationRestored = false
            var ignoredSlotsRestored = false
            var restored = 0
            releaseAttempt(failures) { reservationRestored = restoreEndReservation() }
            if (appliedPadding != null) {
                failures += IllegalStateException("native-padding-restore-incomplete")
            }
            releaseAttempt(failures) {
                check(homeReservationClip.release(statusIcons.get())) { "home-reservation-clip-restore-incomplete" }
            }
            releaseAttempt(failures) {
                ignoredSlotsRestored = restorePersistentIgnoredSlots(requestLayout)
            }
            if (ownedPersistentIgnoredSlots != null) {
                failures += IllegalStateException("native-ignored-slots-restore-incomplete")
            }
            releaseAttempt(failures) {
                if (!restoreCcFakeCapacityLease()) {
                    failures += IllegalStateException("cc-fake-width-restore-incomplete")
                }
            }
            releaseAttempt(failures) { restored += restoreClipMasks(clipStates, failures) }
            releaseAttempt(failures) {
                restored += restoreClipMasks(mirroredPeerClipStates, failures)
            }

            val explicitLayoutRequest =
                requestLayout && ignoreScope == IgnoreScope.CALL
            if (explicitLayoutRequest) {
                // Recompute native slot positions after releasing Home clip masks.
                releaseAttempt(failures) { statusIcons.get()?.requestLayout() }
            }
            releaseAttempt(failures) {
                onEvent(
                    eventPrefix + " cleanup source=" + source +
                        " restoredClipBounds=" + restored +
                        " restoredEndReservation=" + reservationRestored +
                        " restoredIgnoredSlots=" + ignoredSlotsRestored +
                        " requestLayout=" + explicitLayoutRequest,
                )
            }
            failures.firstOrNull()?.let { error ->
                failures.drop(1).filter { it !== error }.forEach(error::addSuppressed)
                throw error
            }
            return restored
        }

        private fun shouldAdoptNativeLayout(group: ViewGroup): Boolean =
            VisualMaskPolicy.shouldAdoptExistingNativeLayout(
                deferVisualMaskUntilLayout = deferVisualMaskUntilLayout,
                laidOut = group.isLaidOut,
                layoutRequested = group.isLayoutRequested,
                width = group.width,
                height = group.height,
            ) && (surfaceName != CONTROL_CENTER_FAKE_SURFACE || nativeFakeCarrierLayoutSettled())

        // Notify native fallback without allowing callback errors to replace the cause.
        @Suppress("TooGenericExceptionCaught")
        private fun reportIgnoredSlotsFailure(operation: String, error: Throwable) {
            rethrowFatal(error)
            try {
                onFailNative(
                    "ignored-slots-" + operation + "-" +
                        (error.message ?: error.javaClass.simpleName),
                )
            } catch (failure: Throwable) {
                rethrowFatal(failure)
                if (failure !== error) error.addSuppressed(failure)
            }
        }

        @Suppress("TooGenericExceptionCaught")
        fun <T> withRepresentedSlotsIgnored(block: () -> T): T {
            if (!active || ignoreScope == IgnoreScope.SESSION) {
                return block()
            }
            fun failAndProceed(reason: String): T {
                try {
                    onFailNative(reason)
                } catch (error: Throwable) {
                    rethrowFatal(error)
                    emitDiagnostic {
                        onEvent(eventPrefix + " failNative callbackFailure=" + error.javaClass.name)
                    }
                }
                // Failed cleanup must not replace the original SystemUI call.
                return block()
            }

            val container = statusIcons.get()
            if (container == null) {
                return failAndProceed(REASON_STATUS_ICON_GROUP_RELEASED)
            }
            val list =
                optionalNativeRead {
                    nativeIgnoredSlotsList(container)
                }
            if (list == null) {
                return failAndProceed(REASON_IGNORED_SLOTS_LIST_UNAVAILABLE)
            }

            val owned =
                try {
                    OwnedEntries.add(list, representedSlots)
                } catch (error: Throwable) {
                    reportIgnoredSlotsFailure("add", error)
                    return block()
                }

            var nativeFailure: Throwable? = null
            return try {
                block()
            } catch (error: Throwable) {
                nativeFailure = error
                throw error
            } finally {
                try {
                    OwnedEntries.restore(list, owned)
                } catch (error: Throwable) {
                    reportIgnoredSlotsFailure("restore", error)
                    // A failed cleanup must not replace the native method's exception.
                    if (nativeFailure !== error) nativeFailure?.addSuppressed(error)
                }
            }
        }

        // Read without swallowing failures; each caller retains its error boundary.
        @Suppress("UNCHECKED_CAST")
        private fun nativeIgnoredSlotsList(group: ViewGroup): MutableList<String>? =
            ignoredSlotsField.get(group) as? MutableList<String>

        /** SystemUI remains the ignored-slot writer; verify its own post-add state. */
        private fun addAndVerifyPersistentIgnoredSlots(
            group: ViewGroup,
            method: java.lang.reflect.Method,
            owned: List<String>,
        ) {
            if (owned.isNotEmpty()) {
                method.invoke(group, ArrayList(owned))
            }
            val after =
                nativeIgnoredSlotsList(group)
                    ?: error("ignored-slots-list-unavailable-after-add")
            check(representedSlots.all(after::contains)) {
                "ignored-slots-native-api-did-not-retain-represented-slots"
            }
        }

        private fun applyPersistentIgnoredSlots(group: ViewGroup): Boolean {
            if (
                ignoreScope != IgnoreScope.SESSION ||
                ownedPersistentIgnoredSlots != null
            ) {
                return true
            }
            val addMethod =
                addIgnoredSlotsMethod
                    ?: run {
                        onFailNative(REASON_ADD_IGNORED_SLOTS_METHOD_UNAVAILABLE)
                        return false
                    }
            val live =
                optionalNativeRead {
                    nativeIgnoredSlotsList(group)
                }
                    ?: run {
                        onFailNative(REASON_IGNORED_SLOTS_LIST_UNAVAILABLE)
                        return false
                    }
            val before = live.toList()
            val owned =
                OwnedEntries.delta(
                    existing = before,
                    requested = representedSlots,
                )
            val applied =
                runCatching {
                    addAndVerifyPersistentIgnoredSlots(group, addMethod, owned)
                }
            if (applied.isFailure) {
                val failure = applied.exceptionOrNull()
                failure?.let(::rethrowFatal)
                val rollback = rollbackFailedPersistentIgnoredSlots(group, owned)
                onFailNative(
                    "ignored-slots-session-add-" +
                        (failure?.message ?: failure?.javaClass?.simpleName ?: "unknown") +
                        "-rollback=" + rollback,
                )
                return false
            }
            ownedPersistentIgnoredSlots = owned
            if (surfaceName == CONTROL_CENTER_FAKE_SURFACE && owned.isNotEmpty()) {
                // Native icon-row measurement must reflect the newly ignored slots,
                // even when SystemUI's addIgnoredSlots leaves prior bounds intact.
                group.requestLayout()
            }
            onEvent(
                eventPrefix + " ignoredSlots active lifetime=presentation-session" +
                    " owned=" + owned.joinToString(",") +
                    " represented=" + representedSlots.joinToString(",") +
                    " nativeApi=addIgnoredSlots",
            )
            return true
        }

        // Restore only Guiyuan-owned slots after a failed native add. Keep
        // unrelated native additions, and retain failure if verification fails.
        private fun rollbackFailedPersistentIgnoredSlots(
            group: ViewGroup,
            owned: List<String>,
        ): Boolean =
            setIgnoredSlotsMethod?.let { setMethod ->
                runCatching {
                    val current =
                        nativeIgnoredSlotsList(group)
                            ?: error("ignored-slots-list-unavailable-during-rollback")
                    // Native callbacks may add unrelated slots before the failed add returns.
                    val target = OwnedEntries.restoreTarget(current, owned)
                    if (target != current) {
                        setMethod.invoke(group, ArrayList(target))
                    }
                    val restored =
                        nativeIgnoredSlotsList(group)
                            ?: error("ignored-slots-list-unavailable-after-rollback")
                    restored == target
                }.onFailure(::rethrowFatal).getOrDefault(false)
            } ?: false

        private fun restorePersistentIgnoredSlots(
            requestLayout: Boolean,
        ): Boolean {
            if (ignoreScope != IgnoreScope.SESSION) return true
            val owned = ownedPersistentIgnoredSlots ?: return true
            if (owned.isEmpty()) {
                ownedPersistentIgnoredSlots = null
                return true
            }
            val group = statusIcons.get() ?: return false
            val live =
                optionalNativeRead {
                    nativeIgnoredSlotsList(group)
                } ?: return false
            val target =
                OwnedEntries.restoreTarget(
                    live = live,
                    ownedEntries = owned,
                )
            val setMethod =
                if (requestLayout) setIgnoredSlotsMethod ?: return false
                else null
            val restored =
                runCatching {
                    if (target != live) {
                        if (setMethod != null) {
                            setMethod.invoke(group, ArrayList(target))
                        } else {
                            live.clear()
                            live.addAll(target)
                        }
                    }
                    val after = nativeIgnoredSlotsList(group)
                    after == target
                }.onFailure(::rethrowFatal).getOrDefault(false)
            if (restored) {
                ownedPersistentIgnoredSlots = null
                if (!requestLayout) {
                    onEvent(
                        eventPrefix +
                            " ignoredSlots restore=handoff-no-layout owned=" +
                            owned.joinToString(",") +
                            " nativeApi=owned-list-delta",
                    )
                }
            } else {
                onEvent(
                    eventPrefix +
                        " ignoredSlots restore=failed owned=" + owned.joinToString(",") +
                        " requestLayout=" + requestLayout,
                )
            }
            return restored
        }

        fun syncEndReservation(): Boolean {
            if (!active || aodPeersReleased) return true
            if (nativeLayoutOwnershipDeferred) return true
            if (!ensureCcFakeCapacityLease()) return false
            val group = statusIcons.get() ?: run { onFailNative(REASON_STATUS_ICON_GROUP_RELEASED); return false }
            val container = batteryContainer.get() ?: run { onFailNative("battery-container-released"); return false }
            val batteryView = battery.get() ?: run { onFailNative("battery-view-released"); return false }
            val hostView = host.get() ?: run { onFailNative(surfaceName + "-host-released"); return false }
            // The native fake host can be settled while its peer row still has
            // a pending measure after an orientation or battery-mode change.
            // measureViews and its prior width are then not a capacity witness.
            // The existing native onLayout/pre-draw reconciliation retries.
            if (surfaceName == CONTROL_CENTER_FAKE_SURFACE &&
                !EndReservationPolicy.fakeNativePeerMeasureReady(
                    carrierSettled = nativeFakeCarrierLayoutSettled(),
                    peerRowLayoutRequested = group.isLayoutRequested,
                )
            ) return true
            val baseline = nativePadding ?: PaddingState.from(group).also { nativePadding = it }
            val live = PaddingState.from(group)
            val previousApplied = appliedPadding
            if (live != baseline && live != previousApplied) {
                onFailNative("status-icon-padding-writer-conflict")
                return false
            }
            val nativeHide =
                optionalNativeRead { batteryHideField.getBoolean(container) }
                    ?: run { onFailNative("battery-hide-state-unavailable"); return false }
            val homePrivacyOccupiesEnd =
                if (surfaceName == HOME_SURFACE) {
                    nativeHomePrivacyOccupiesEnd()
                        ?: run { onFailNative("home-privacy-state-unavailable"); return false }
                } else {
                    false
                }
            val actualBatteryWidthPx =
                (if (batteryView.measuredWidth > 0) batteryView.measuredWidth else batteryView.width)
                    .takeIf { width -> width > 0 }
                    ?: run {
                        if (
                            retainReservationOnWidthLoss &&
                            compactLayoutReady
                        ) {
                            if (!batteryWidthUnavailable) {
                                batteryWidthUnavailable = true
                                onEvent(
                                    eventPrefix +
                                        " endReservation deferred reason=battery-live-width-unavailable",
                                )
                            }
                            return true
                        }
                        onFailNative("battery-live-width-unavailable")
                        return false
                    }
            if (batteryWidthUnavailable) {
                batteryWidthUnavailable = false
                onEvent(
                    eventPrefix +
                        " endReservation resumed reason=battery-live-width-restored",
                )
            }
            val carrier =
                batteryCarrier.get()
                    ?: run { onFailNative("battery-core-carrier-released"); return false }
            val stableCarrierWidthPx =
                SysUiCarrierMetrics.resolveWidthPx(carrier)
                    ?: run { onFailNative(REASON_BATTERY_CORE_WIDTH_UNAVAILABLE); return false }
            if (actualBatteryWidthPx < stableCarrierWidthPx) {
                onFailNative("battery-presentation-narrower-than-core")
                return false
            }
            val resolved =
                SteadyLayoutResolver.resolve(
                    hostWidthPx = hostView.width,
                    hostHeightPx = hostView.height,
                    baseCarrierWidthPx = stableCarrierWidthPx,
                    isRtl = hostView.layoutDirection == View.LAYOUT_DIRECTION_RTL,
                ) ?: run { onFailNative(surfaceName + "-layout-unavailable"); return false }
            val visualScale = VisualPrefsOwner.current().combinedScale
            val compactSlotWidthPx =
                CompactReservationPolicy.resolveCenteredVisualWidth(
                    baseSlotWidthPx = resolved.visualWidth,
                    userScale = visualScale,
                )
            val reservationDelta =
                EndReservationPolicy.resolvePaddingEndDelta(
                    nativeHide = nativeHide || homePrivacyOccupiesEnd,
                    actualBatteryWidthPx = actualBatteryWidthPx,
                    requestedSlotWidthPx = compactSlotWidthPx,
                )
            // Native status-icon onMeasure/onLayout owns peer underflow.
            // Lease only the current projected occupancy via paddingEnd.
            val target =
                PaddingState(
                    baseline.start,
                    baseline.top,
                    baseline.end + reservationDelta,
                    baseline.bottom,
                )
            // ROM403 Home has clipChildren=false but default clipToPadding=true.
            // Our extra end padding is a measurement reservation, not a drawing
            // boundary. Only neutralize clipping introduced from a zero-padding
            // native baseline; never relax existing native padding/clipping.
            val allowReservationTravel =
                surfaceName == HOME_SURFACE && reservationDelta > 0 &&
                    baseline.isZero && !group.clipChildren
            if (allowReservationTravel && !homeReservationClip.acquire(group)) {
                onFailNative("home-reservation-clip-writer-conflict")
                return false
            }
            if (live != target) {
                group.setPaddingRelative(target.start, target.top, target.end, target.bottom)
            }
            if (PaddingState.from(group) != target) {
                onFailNative("status-icon-end-reservation-apply-failed")
                return false
            }
            appliedPadding = if (target == baseline) null else target
            if (!allowReservationTravel && !homeReservationClip.release(group)) {
                onFailNative("home-reservation-clip-restore-incomplete")
                return false
            }
            if (lastReservationDelta != reservationDelta) {
                lastReservationDelta = reservationDelta
                val shouldReport =
                    surfaceName != CONTROL_CENTER_FAKE_SURFACE || isDetailedDiagnosticsEnabled()
                if (shouldReport) {
                    onEvent(
                        eventPrefix + " endReservation nativeHide=" + nativeHide +
                            " privacyEndOccupied=" + homePrivacyOccupiesEnd +
                            " stableCarrierWidth=" + stableCarrierWidthPx +
                            " actualBatteryWidth=" + actualBatteryWidthPx +
                            " compactSlotWidth=" + compactSlotWidthPx +
                            " visualScale=" + visualScale +
                            " requestedSlotWidth=" + compactSlotWidthPx +
                            " requestedPaddingEndDelta=" + reservationDelta +
                            " paddingEndDelta=" + reservationDelta +
                            " basePaddingEnd=" + baseline.end +
                            LOG_APPLIED_PADDING_END + target.end +
                            (if (surfaceName == HOME_SURFACE) {
                                " clipToPadding=" + group.clipToPadding +
                                    " reservationClipOwned=" + homeReservationClip.owned
                            } else "") +
                            (if (surfaceName == CONTROL_CENTER_FAKE_SURFACE) {
                                " nativeFakeCarrierWidth=" + (hostView.layoutParams?.width ?: -1) +
                                    " carrierAuthority=battery_icon_container " +
                                    "owner=systemui-fake-width+statusIcons-paddingEnd"
                            } else {
                                " carrierAuthority=battery_icon_container " +
                                    "owner=statusIcons-paddingEnd"
                            }),
                    )
                }
            }
            return true
        }

        private fun restoreEndReservation(): Boolean {
            var paddingRestored = appliedPadding == null
            val applied = appliedPadding
            var keepPadding = applied != null
            val paddingFailure = runCatching {
                if (applied != null) {
                    val group = statusIcons.get()
                    val baseline = nativePadding
                    if (group == null || baseline == null) {
                        paddingRestored = false
                    } else {
                        val live = PaddingState.from(group)
                        if (live != applied) {
                            paddingRestored = false
                            keepPadding = false
                            onEvent(
                                eventPrefix + " endReservation restore=skipped reason=writer-changed " +
                                    "livePaddingEnd=" + live.end +
                                    LOG_APPLIED_PADDING_END + applied.end,
                            )
                        } else {
                            group.setPaddingRelative(
                                baseline.start,
                                baseline.top,
                                baseline.end,
                                baseline.bottom,
                            )
                            paddingRestored = PaddingState.from(group) == baseline
                            if (paddingRestored) keepPadding = false
                        }
                    }
                }
            }.exceptionOrNull()
            paddingFailure?.let(::rethrowFatal)
            // A native callback can reenter and acquire a newer padding receipt.
            if (!keepPadding && appliedPadding === applied) appliedPadding = null
            paddingFailure?.let { throw it }
            return paddingRestored
        }

        // Lease only unused native parent capacity after the FAKE host settles.
        private fun ensureCcFakeCapacityLease(): Boolean {
            if (surfaceName != CONTROL_CENTER_FAKE_SURFACE) return true
            val fake = host.get() ?: return true
            val params = fake.layoutParams ?: return true
            val applied = ccAppliedWidthPx
            if (applied != null) {
                if (!FakeCarrierNativeGeometryPolicy.nativeReplacedLease(applied, params.width)) {
                    return true
                }
                // SystemUI reassigns this width on rotation / scene reflow.
                // Yield only the width receipt; retaining CC presentation keeps
                // its native peer masks and the Home handoff intact.
                if (!restoreCcFakeCapacityLease()) {
                    onFailNative("fake-carrier-width-receipt-release-incomplete")
                    return false
                }
                // Never reborrow within the same native layout callback.
                // The next settled native layout can admit a new lease.
                return true
            }
            if (!nativeFakeCarrierLayoutSettled()) return true
            val parent = fake.parent as? ViewGroup ?: return true
            val margins = params as? ViewGroup.MarginLayoutParams
            val clearMargins = margins == null ||
                (margins.leftMargin == 0 && margins.rightMargin == 0 &&
                    margins.marginStart == 0 && margins.marginEnd == 0)
            val targetWidth = FakeCarrierNativeGeometryPolicy.leaseWidth(
                nativeWidthPx = params.width,
                parentContentWidthPx = parent.width - parent.paddingLeft - parent.paddingRight,
                clearMargins = clearMargins,
            ) ?: return true
            ccNativeWidthPx = params.width
            // The setter may reenter or throw after mutating LayoutParams in place.
            ccAppliedWidthPx = targetWidth
            params.width = targetWidth
            fake.layoutParams = params
            if (fake.layoutParams?.width != targetWidth) {
                onFailNative("fake-carrier-width-lease-apply-failed")
                return false
            }
            onEvent(eventPrefix + " fakeCarrierCapacity lease=active" +
                " nativeWidth=" + ccNativeWidthPx + " leasedWidth=" + targetWidth +
                " source=parent-native-capacity")
            return true
        }

        private fun restoreCcFakeCapacityLease(): Boolean {
            val applied = ccAppliedWidthPx ?: return true
            val original = ccNativeWidthPx ?: return false
            val fake = host.get() ?: return false
            val params = fake.layoutParams ?: return false
            if (!FakeCarrierNativeGeometryPolicy.nativeReplacedLease(applied, params.width)) {
                params.width = original
                fake.layoutParams = params
                if (fake.layoutParams?.width != original) return false
            } else {
                // Never overwrite SystemUI's newer width at a scene boundary.
                onEvent(eventPrefix + " fakeCarrierCapacity lease=yield-native" +
                    " liveWidth=" + params.width + " appliedWidth=" + applied)
            }
            ccAppliedWidthPx = null
            ccNativeWidthPx = null
            return true
        }

        // The native controller updates QS_FAKE width from realSystemIcons.
        private fun nativeFakeCarrierLayoutSettled(): Boolean {
            if (surfaceName != CONTROL_CENTER_FAKE_SURFACE) return true
            val nativeHost = host.get() ?: return false
            val parent = nativeHost.parent as? ViewGroup ?: return false
            val width = nativeHost.layoutParams?.width ?: return false
            return FakeCarrierNativeGeometryPolicy.isSettled(
                nativeMeasurementReady = FakeCarrierNativeGeometryPolicy.nativeMeasurementSettled(
                    nativeWidthPx = width,
                    laidOutWidthPx = nativeHost.width,
                    attached = nativeHost.isAttachedToWindow,
                    layoutRequested = nativeHost.isLayoutRequested,
                ),
                exclusiveParent = parent.childCount == 1 && parent.getChildAt(0) === nativeHost,
                endAnchored = isFakeCarrierEndAnchored(nativeHost, parent),
            )
        }

        private fun isFakeCarrierEndAnchored(nativeHost: View, parent: ViewGroup): Boolean {
            val contentLeft = parent.paddingLeft
            val contentRight = parent.width - parent.paddingRight
            if (contentRight <= contentLeft) return false
            return if (nativeHost.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                nativeHost.left == contentLeft
            } else {
                nativeHost.right == contentRight
            }
        }

        fun observeNativeFakeCarrierGeometry() {
            if (surfaceName != CONTROL_CENTER_FAKE_SURFACE || !isDetailedDiagnosticsEnabled()) return
            val nativeHost = host.get() ?: return
            val width = nativeHost.layoutParams?.width ?: return
            if (lastObservedNativeFakeWidthPx == width) return
            val previous = lastObservedNativeFakeWidthPx
            lastObservedNativeFakeWidthPx = width
            val parent = nativeHost.parent as? ViewGroup
            onEvent(eventPrefix + " fakeCarrierNativeGeometry writer=systemui" +
                " width=" + width + " previousWidth=" + (previous ?: -1) +
                " laidOutWidth=" + nativeHost.width + " parentContentWidth=" +
                (parent?.let { it.width - it.paddingLeft - it.paddingRight } ?: -1) +
                " settled=" + nativeFakeCarrierLayoutSettled())
        }

        fun reconcileCcNativeLayout(): Boolean =
            surfaceName != CONTROL_CENTER_FAKE_SURFACE || syncEndReservation()

        fun isLayoutCutoverReady(): Boolean =
            active &&
                started &&
                (!deferVisualMaskUntilLayout || compactLayoutReady)

        fun adoptTransferredCompactLayout(): Int? {
            if (
                !active ||
                !started ||
                !deferVisualMaskUntilLayout
            ) {
                return null
            }
            if (!syncEndReservation()) {
                return null
            }
            val masked = refreshClipMasks()
            if (compactLayoutReady) {
                return masked
            }
            compactLayoutReady = true
            val callback = layoutReadyCallback
            layoutReadyCallback = null
            onEvent(
                eventPrefix + " layoutReady source=hot-reload-transfer" +
                    LOG_MASKED_VIEWS + masked,
            )
            callback?.invoke(masked)
            return masked
        }

        fun validateNativeLayoutBeforeVisualMask(): Boolean =
            active && started &&
                (surfaceName != CONTROL_CENTER_FAKE_SURFACE ||
                    (nativeFakeCarrierLayoutSettled() &&
                        statusIcons.get()?.isLayoutRequested != true))

        fun onNativeLayoutCompleted(
            maskedViews: Int,
            source: String = "native-status-icons-onLayout",
        ) {
            if (
                !active ||
                !started ||
                !deferVisualMaskUntilLayout ||
                nativeLayoutOwnershipDeferred
            ) {
                return
            }
            if (compactLayoutReady) return
            releaseCcCutoverListener()
            compactLayoutReady = true
            val callback = layoutReadyCallback
            layoutReadyCallback = null
            onEvent(
                eventPrefix + " layoutReady source=" + source +
                    LOG_MASKED_VIEWS + maskedViews,
            )
            callback?.invoke(maskedViews)
        }

        fun captureSteadyPeerMirror(): SteadyPeerMirrorSnapshot {
            if (!active || surfaceName != HOME_SURFACE) {
                return SteadyPeerMirrorSnapshot(false, emptySet())
            }
            val islandShowing = SysUiIslandSource.currentShowing() == true
            if (!islandShowing) {
                return SteadyPeerMirrorSnapshot(false, emptySet())
            }
            val group = statusIcons.get()
                ?: return SteadyPeerMirrorSnapshot(false, emptySet())
            val hidden =
                buildSet {
                    for (index in 0 until group.childCount) {
                        val child = group.getChildAt(index)
                        val slot = NativeStatusSlots.slotOf(child) ?: continue
                        if (slot in representedSlots) continue
                        val state =
                            NativeIslandEvidence.read(group, child)
                                ?: continue
                        if (
                            SteadyPeerMirrorPolicy.isIslandHidden(
                                visibleState = state.visibleState,
                                inIslandState = state.inIslandState,
                            )
                        ) {
                            add(slot)
                        }
                    }
                }
            return SteadyPeerMirrorSnapshot(true, hidden)
        }

        fun updateSteadyPeerMirror(
            active: Boolean,
            hiddenSlots: Set<String>,
        ) {
            if (surfaceName != CONTROL_CENTER_FAKE_SURFACE) return
            val normalized = if (active) hiddenSlots.toSet() else emptySet()
            steadyPeerMirrorActive = active
            steadyPeerMirrorHiddenSlots = normalized
            if (!active) {
                mirrorIslandSuppressionLogged = false
            }
            if (compactLayoutReady) {
                refreshMirroredPeerClipMasks()
            }
        }

        fun isSteadyPeerMirrorActive(): Boolean =
            active &&
                surfaceName == CONTROL_CENTER_FAKE_SURFACE &&
                steadyPeerMirrorActive

        fun reportSteadyPeerMirrorIslandSuppression() {
            if (mirrorIslandSuppressionLogged) return
            mirrorIslandSuppressionLogged = true
            onEvent(
                eventPrefix +
                    " steadyPeerMirror islandSuppressed" +
                    " authority=home-native-island-state",
            )
        }

        private fun refreshMirroredPeerClipMasks(): Int {
            if (!active || surfaceName != CONTROL_CENTER_FAKE_SURFACE || !compactLayoutReady) {
                return 0
            }
            val group = statusIcons.get() ?: return 0
            val targets = linkedSetOf<View>()
            if (steadyPeerMirrorActive) {
                for (index in 0 until group.childCount) {
                    val child = group.getChildAt(index)
                    val slot = NativeStatusSlots.slotOf(child) ?: continue
                    if (slot !in representedSlots && slot in steadyPeerMirrorHiddenSlots) {
                        targets += child
                    }
                }
            }

            syncClipMasks(mirroredPeerClipStates, targets)
            return mirroredPeerClipStates.count { state -> state.view.get() != null }
        }
        fun refreshClipMasks(): Int {
            if (!active) {
                return 0
            }
            val group = statusIcons.get()
                ?: run {
                    onFailNative(REASON_STATUS_ICON_GROUP_RELEASED)
                    return 0
                }
            val batteryView = battery.get()
                ?: run {
                    onFailNative("battery-view-released")
                    return 0
                }

            val targets = linkedSetOf<View>()
            if (!aodBatteryReleased) targets += batteryView
            if (!aodPeersReleased) {
                for (index in 0 until group.childCount) {
                    val child = group.getChildAt(index)
                    if (NativeStatusSlots.slotOf(child) in representedSlots) {
                        targets += child
                    }
                }
            }

            syncClipMasks(clipStates, targets)
            refreshMirroredPeerClipMasks()
            return clipStates.count { state -> state.view.get() != null }
        }

        private fun syncClipMasks(
            states: MutableList<ClipState>,
            targets: Set<View>,
        ) {
            val iterator = states.iterator()
            while (iterator.hasNext()) {
                val state = iterator.next()
                val view = state.view.get()
                if (view != null && view in targets) continue
                if (view != null && view.clipBounds == state.appliedClip) {
                    val restored = runCatching { restoreClipState(state) }
                        .onFailure(::rethrowFatal)
                        .getOrDefault(false)
                    if (!restored) {
                        onFailNative("native-clip-release-unverified")
                        return
                    }
                }
                iterator.remove()
            }

            for (view in targets) {
                if (states.any { state -> state.view.get() === view }) continue
                val nativeClip = view.clipBounds?.let(::Rect)
                val applied = Rect(0, 0, 0, 0)
                // Own the rollback receipt before a setter can partially write.
                states += ClipState(WeakReference(view), nativeClip, applied)
                val appliedOk = runCatching {
                    view.clipBounds = applied
                    view.clipBounds == applied
                }.onFailure(::rethrowFatal).getOrDefault(false)
                if (!appliedOk) {
                    onFailNative("native-clip-apply-unverified")
                    return
                }
            }
        }

        override fun onViewAttachedToWindow(view: View) = Unit

        override fun onViewDetachedFromWindow(view: View) {
            if (active) {
                onFailNative(surfaceName + "-host-detached")
            }
        }

        @Suppress("TooGenericExceptionCaught")
        private fun restoreClipMasks(
            states: MutableList<ClipState>,
            failures: MutableList<Throwable>,
        ): Int {
            val snapshot = states.toList()
            states.clear()
            var restored = 0
            for (state in snapshot) {
                try {
                    val view = state.view.get()
                    if (view == null || view.clipBounds != state.appliedClip) continue
                    if (restoreClipState(state)) {
                        restored += 1
                    } else if (view.clipBounds == state.appliedClip) {
                        states += state
                        failures += IllegalStateException("native-clip-restore-incomplete")
                    }
                } catch (error: Throwable) {
                    rethrowFatal(error)
                    states += state
                    failures.add(error)
                }
            }
            return restored
        }
        private fun restoreClipState(state: ClipState): Boolean {
            val view = state.view.get() ?: return false
            if (view.clipBounds != state.appliedClip) {
                return false
            }
            view.clipBounds = state.nativeClip?.let(::Rect)
            return view.clipBounds == state.nativeClip
        }
    }

    private data class SteadyPeerMirrorSnapshot(
        val active: Boolean,
        val hiddenSlots: Set<String>,
    )

    private data class ClipState(
        val view: WeakReference<View>,
        val nativeClip: Rect?,
        val appliedClip: Rect,
    )

    private data class PaddingState(
        val start: Int,
        val top: Int,
        val end: Int,
        val bottom: Int,
    ) {
        val isZero: Boolean get() = start == 0 && top == 0 && end == 0 && bottom == 0

        companion object {
            fun from(view: View): PaddingState =
                PaddingState(view.paddingStart, view.paddingTop, view.paddingEnd, view.paddingBottom)
        }
    }

    private enum class IgnoreScope {
        CALL,
        SESSION,
    }


    internal sealed interface Result {
        data class Active(
            val representedSlots: Int,
            val maskedViews: Int,
            val reused: Boolean,
        ) : Result
        data class Prepared(
            val representedSlots: Int,
            val reused: Boolean,
        ) : Result
        data class Inactive(val restoredViews: Int) : Result
        data class Failure(
            val reason: String,
            val retryAfterLayout: Boolean = false,
        ) : Result
    }


    internal sealed interface LegacyCleanupResult {
        data object NotPresent : LegacyCleanupResult
        data object Removed : LegacyCleanupResult
        data class Failure(val reason: String) : LegacyCleanupResult
    }
}
