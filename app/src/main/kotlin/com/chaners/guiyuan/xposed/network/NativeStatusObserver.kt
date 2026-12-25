package com.chaners.guiyuan.xposed.network

import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.graphics.drawable.Icon
import com.chaners.guiyuan.xposed.SysUiFatal.rethrow as rethrowFatal
import com.chaners.guiyuan.xposed.NativeParticipantAccess
import com.chaners.guiyuan.xposed.NativeStatusSlots
import com.chaners.guiyuan.xposed.NativeStatusIdentity
import com.chaners.guiyuan.xposed.PresentationStore
import com.chaners.guiyuan.xposed.HookDiagnostics
import com.chaners.guiyuan.xposed.unhookFailed
import com.chaners.guiyuan.xposed.SysUiPresentationRuntime
import com.chaners.guiyuan.xposed.SysUiPresentationRuntime.optionalNativeRead
import com.chaners.guiyuan.xposed.tintHexDigits
import com.chaners.guiyuan.xposed.readField
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedInterface.Hooker
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.lang.reflect.Method

// Native slot identities are shared by the observer and its tint resolver.
internal const val AIRPLANE_SLOT = "airplane"
internal const val NO_SIM_SLOT = "no_sim"

internal object NativeStatusObserver {

    private inline fun reportEvent(message: () -> String) {
        SysUiPresentationRuntime.emitPassiveDiagnostic {
            diagnostics?.takeIf { it.isDetailedDiagnosticsEnabled() }?.onEvent?.invoke(message())
        }
    }

    private fun tintText(color: Int?): String =
        color?.let(::tintHexDigits) ?: "none"

    private const val HOME_MANAGER_CLASS =
        "com.android.systemui.statusbar.phone.ui.DarkIconManager"
    private const val STATUS_BAR_ICON_CONTROLLER_IMPL_CLASS =
        "com.android.systemui.statusbar.phone.ui.StatusBarIconControllerImpl"
    private const val STATUS_BAR_ICON_VIEW_CLASS =
        "com.android.systemui.statusbar.StatusBarIconView"
    private const val HOME_MANAGER_REGISTERED_SOURCE = "homeManagerRegistered"

    private const val HOME_ICON_ADDED_HOOK_ID =
        "combinedstatus.nativeNetworkSuppression.homeIconAdded"
    private const val HOME_MANAGER_REGISTERED_HOOK_ID =
        "combinedstatus.nativeNetworkSuppression.homeManagerRegistered"
    // Retain the existing Hook ID even though this is now observation-only.
    private const val STATUS_ICON_VISIBILITY_HOOK_ID =
        "combinedstatus.nativeNetworkSuppression.airplaneVisibility"

    private val observableTargetSlots = setOf("wifi", "mobile", NO_SIM_SLOT)
    private val installedHandles = mutableListOf<HookHandle>()
    private var installIncomplete = false
    private val failedObservations = mutableSetOf<String>()
    private var activeManager: Any? = null
    private var activeGroup: WeakReference<ViewGroup>? = null
    private var pendingObservationHost: WeakReference<View>? = null
    private var pendingObservationSource: String? = null
    private var observationAttachedSink: ((String) -> Unit)? = null
    private var diagnostics: HookDiagnostics? = null
    private var statusPresentationSink:
        ((PresentationStore.StatusIconPresentation) -> Unit)? = null
    private var airplaneSlotAccessor: Method? = null
    private var statusIconVisibleAccessor: Method? = null
    private var statusIconSourceAccessor: Method? = null
    private var statusIconStaticColorAccessor: Method? = null
    private var vpnContract: VpnIconNativeContract? = null
    private var vpnController: WeakReference<Any>? = null
    // Receipt identity prevents older failures from erasing newer equal-valued delivery.
    private class Delivery(val presentation: PresentationStore.StatusIconPresentation)
    private var lastDelivery = Delivery(PresentationStore.StatusIconPresentation())

    val installedHookCount: Int
        @Synchronized get() = installedHandles.size

    private fun bindSinks(
        diagnostics: HookDiagnostics,
        onObservationAttached: ((String) -> Unit)?,
        onStatusPresentationChanged: ((PresentationStore.StatusIconPresentation) -> Unit)?,
    ) {
        this.diagnostics = diagnostics
        observationAttachedSink = onObservationAttached
        statusPresentationSink = onStatusPresentationChanged
    }

    private fun resolveStatusIconVisibility(classLoader: ClassLoader): Method {
        val statusBarIconView =
            Class.forName(
                STATUS_BAR_ICON_VIEW_CLASS,
                false,
                classLoader,
            )
        val airplaneVisibility =
            statusBarIconView
                .getDeclaredMethod("isIconVisible")
                .apply {
                    check(returnType == java.lang.Boolean.TYPE) {
                        "airplane-visibility-return-type-mismatch"
                    }
                    isAccessible = true
                }
        statusIconVisibleAccessor = airplaneVisibility
        statusIconSourceAccessor =
            statusBarIconView.methods
                .firstOrNull { method ->
                    method.name == "getSourceIcon" &&
                        method.parameterCount == 0 &&
                        method.returnType == Icon::class.java
                }
                ?.apply { isAccessible = true }
        statusIconStaticColorAccessor =
            statusBarIconView.methods
                .firstOrNull { method ->
                    method.name == "getStaticDrawableColor" &&
                        method.parameterCount == 0 &&
                        (
                            method.returnType == Int::class.javaPrimitiveType ||
                                method.returnType == Int::class.java
                        )
                }
                ?.apply { isAccessible = true }
        airplaneSlotAccessor =
            generateSequence(statusBarIconView) { clazz -> clazz.superclass }
                .flatMap { clazz -> clazz.declaredMethods.asSequence() }
                .firstOrNull { method ->
                    method.name == "getSlot" &&
                        method.parameterCount == 0 &&
                        method.returnType == String::class.java
                }
                ?.apply { isAccessible = true }
                ?: error("airplane-slot-accessor-missing")
        return airplaneVisibility
    }

    private fun resolveHomeHookMethods(classLoader: ClassLoader): Pair<Method, Method> {
        val darkIconManager =
            Class.forName(
                HOME_MANAGER_CLASS,
                false,
                classLoader,
            )
        val statusBarIconController =
            Class.forName(
                STATUS_BAR_ICON_CONTROLLER_IMPL_CLASS,
                false,
                classLoader,
            )
        val addIconGroup =
            statusBarIconController.declaredMethods
                .filter { method ->
                    method.name == "addIconGroup" &&
                        method.parameterCount == 1 &&
                        method.parameterTypes[0].name.contains("IconManager")
                }
                .sortedBy { method -> method.parameterTypes[0].name }
                .firstOrNull()
                ?: error("home-icon-manager-registration-method-missing")
        addIconGroup.isAccessible = true

        val onIconAdded =
            darkIconManager.declaredMethods
                .firstOrNull { method ->
                    method.name == "onIconAdded" &&
                        method.parameterCount == 4 &&
                        method.parameterTypes[0] == Integer.TYPE &&
                        method.parameterTypes[1] == String::class.java &&
                        method.parameterTypes[2] == java.lang.Boolean.TYPE
                }
                ?: error("home-icon-manager-onIconAdded-missing")
        onIconAdded.isAccessible = true
        return onIconAdded to addIconGroup
    }

    @Synchronized
    fun install(
        module: XposedModule,
        classLoader: ClassLoader,
        diagnostics: HookDiagnostics,
        onObservationAttached: ((String) -> Unit)? = null,
        onStatusPresentationChanged:
            ((PresentationStore.StatusIconPresentation) -> Unit)? = null,
    ): String? {
        if (installIncomplete) return "partial-hook-state"
        if (installedHandles.isNotEmpty()) {
            bindSinks(diagnostics, onObservationAttached, onStatusPresentationChanged)
            return null
        }

        val created = mutableListOf<HookHandle>()
        return runCatching {
            val airplaneVisibility = resolveStatusIconVisibility(classLoader)
            val (onIconAdded, addIconGroup) = resolveHomeHookMethods(classLoader)

            created +=
                module
                    .hook(onIconAdded)
                    .setId(HOME_ICON_ADDED_HOOK_ID)
                    .intercept(homeIconAddedHooker())
            created +=
                module
                    .hook(addIconGroup)
                    .setId(HOME_MANAGER_REGISTERED_HOOK_ID)
                    .intercept(homeManagerRegisteredHooker())
            created +=
                module
                    .hook(airplaneVisibility)
                    .setId(STATUS_ICON_VISIBILITY_HOOK_ID)
                    .intercept(statusIconVisibilityHooker())

            // VPN observation is optional and must not disable existing Home observation.
            optionalNativeRead {
                val contract = VpnIconNativeContract.resolve(classLoader)
                val handle = module.hook(contract.visibilityMethod)
                    .setId("combinedstatus.nativeNetworkSuppression.vpnVisibility")
                    .intercept(vpnVisibilityHooker(contract))
                created += handle
                vpnContract = contract
            }
            installedHandles.clear()
            installedHandles.addAll(created)
            installIncomplete = false
            bindSinks(diagnostics, onObservationAttached, onStatusPresentationChanged)
            null
        }.getOrElse { error ->
            rollbackInstall(created)
            bindSinks(diagnostics, onObservationAttached, onStatusPresentationChanged)
            rethrowFatal(error)
            val reason = error.message ?: error.javaClass.simpleName
            if (installIncomplete) "$reason-hook-cleanup-failed" else reason
        }
    }

    // Preserve any hook whose unhook failed; a partial install must not be retried.
    @Suppress("TooGenericExceptionCaught")
    private fun rollbackInstall(created: List<HookHandle>) {
        val remaining = created.filter { it.unhookFailed() }
        installedHandles.clear()
        installedHandles.addAll(remaining)
        installIncomplete = remaining.isNotEmpty()
        airplaneSlotAccessor = null
        statusIconVisibleAccessor = null
        statusIconSourceAccessor = null
        statusIconStaticColorAccessor = null
        vpnContract = null
        vpnController = null
        activeManager = null
        activeGroup = null
        pendingObservationHost = null
        pendingObservationSource = null
    }

    @Synchronized
    fun attachObserver(
        host: Any,
        source: String = "observerAttach",
    ): Result {
        val hostView =
            host as? View
                ?: return Result.Failure("host-not-view")
        val manager =
            NativeParticipantAccess.managerFor(hostView)
                ?: run {
                    // MiuiNotificationStatusContainer finishes inflation before the parent
                    // MiuiPhoneStatusBarView necessarily owns its Home DarkIconManager.
                    // Keep a single weak pending host and complete observation from the
                    // authoritative StatusBarIconControllerImpl.addIconGroup registration.
                    pendingObservationHost = WeakReference(hostView)
                    pendingObservationSource = source
                    return Result.Pending("home-dark-icon-manager-registration")
                }
        pendingObservationHost = null
        pendingObservationSource = null
        val group =
            NativeParticipantAccess.groupFor(hostView)
                ?: return Result.Failure("status-icon-group-missing")
        if (manager.javaClass.name != HOME_MANAGER_CLASS) {
            return Result.Failure("home-manager-mismatch")
        }

        if (activeManager !== manager || activeGroup?.get() !== group) {
            clearSessionLocked()
        }

        activeManager = manager
        activeGroup = WeakReference(group)
        vpnController = vpnContract?.let { manager.readField("mController")?.let { controller -> WeakReference(controller) } }
        refreshStatusPresentationLocked("observerAttach")

        reportEvent {
            "nativeNetworkSuppression observerOnly source=" + source + " " +
                "manager=" + manager.javaClass.name +
                " group=" + group.javaClass.name
        }
        return Result.Active
    }

    @Synchronized
    fun refreshObservation(source: String) {
        if (activeGroup?.get() != null) {
            refreshStatusPresentationLocked(source)
        }
    }

    @Synchronized
    fun deactivate(): Result {
        pendingObservationHost = null
        pendingObservationSource = null
        clearSessionLocked()
        return Result.Inactive
    }

    @Synchronized
    fun resetRuntimeState() {
        deactivate()
        installedHandles.clear()
        installIncomplete = false
        diagnostics = null
        observationAttachedSink = null
        statusPresentationSink = null
        airplaneSlotAccessor = null
        statusIconVisibleAccessor = null
        statusIconSourceAccessor = null
        statusIconStaticColorAccessor = null
        vpnContract = null
        NativeIslandEvidence.resetCaches()
        NativeStatusTintResolver.resetCaches()
        lastDelivery = Delivery(PresentationStore.StatusIconPresentation())
    }

    // The native method has already run. Observation cannot replace its return
    // or make a diagnostic/renderer callback fail the SystemUI caller.
    @Suppress("TooGenericExceptionCaught")
    internal inline fun <T> observeAfterNative(
        result: T,
        onFailure: (Throwable) -> Unit,
        observe: () -> Unit,
    ): T {
        try {
            observe()
        } catch (error: Throwable) {
            rethrowFatal(error)
            try {
                onFailure(error)
            } catch (failure: Throwable) {
                rethrowFatal(failure)
            }
        }
        return result
    }

    private fun reportObservationFailure(source: String, error: Throwable) {
        if (!synchronized(this) { failedObservations.add(source) }) return
        Log.w("Guiyuan[NativeObserver]", "Home observation failed: $source", error)
    }

    private fun statusIconVisibilityHooker(): Hooker =
        Hooker { chain ->
            val result = chain.proceed()
            observeAfterNative(result, { reportObservationFailure("noSimVisibility", it) }) {
                val view = chain.thisObject as? View
                val slot =
                    optionalNativeRead {
                        airplaneSlotAccessor?.invoke(chain.thisObject) as? String
                    }
                val homeGroup = activeGroup?.get()
                if (
                    slot == NO_SIM_SLOT &&
                    result is Boolean &&
                    view != null &&
                    homeGroup != null &&
                    NativeStatusIdentity.isInSubtree(view, homeGroup)
                ) {
                    synchronized(this) {
                        if (homeGroup === activeGroup?.get()) {
                            refreshStatusPresentationLocked(
                                source = "visibility:no_sim",
                                observedNoSimView = view,
                                observedNoSimVisible = result,
                            )
                        }
                    }
                }
            }
        }

    private fun vpnVisibilityHooker(contract: VpnIconNativeContract): Hooker =
        Hooker { chain ->
            val result = chain.proceed()
            observeAfterNative(result, { reportObservationFailure("vpnVisibility", it) }) {
                if (chain.getArg(0) == VPN_SLOT) {
                    synchronized(this) {
                        if (vpnContract === contract && vpnController?.get() === chain.thisObject) {
                            refreshStatusPresentationLocked("visibility:vpn")
                        }
                    }
                }
            }
        }

    private fun homeManagerRegisteredHooker(): Hooker =
        Hooker { chain ->
            val result = chain.proceed()
            observeAfterNative(result, { reportObservationFailure("managerRegistered", it) }) {
                val manager = chain.getArg(0)
                if (manager?.javaClass?.name == HOME_MANAGER_CLASS) {
                    synchronized(this) {
                        val pendingHost = pendingObservationHost?.get()
                        val pendingSource = pendingObservationSource ?: HOME_MANAGER_REGISTERED_SOURCE
                        if (
                            pendingHost != null &&
                            NativeParticipantAccess.managerFor(pendingHost) === manager
                        ) {
                            when (
                                val state =
                                    attachObserver(
                                        host = pendingHost,
                                        source = pendingSource,
                                    )
                            ) {
                                is Result.Active -> {
                                    observationAttachedSink?.invoke(
                                        pendingSource,
                                    )
                                    reportEvent {
                                        "statusIconObservation ready source=" +
                                            pendingSource +
                                            " trigger=homeManagerRegistered"
                                    }
                                }
                                is Result.Failure ->
                                    reportEvent {
                                        "statusIconObservation unavailable " +
                                            "source=" + pendingSource +
                                            " reason=" + state.reason
                                    }
                                is Result.Pending,
                                is Result.Inactive,
                                -> Unit
                            }
                        }
                    }
                }
            }
        }

    private fun homeIconAddedHooker(): Hooker =
        Hooker { chain ->
            val result = chain.proceed()
            observeAfterNative(result, { reportObservationFailure("iconAdded", it) }) {
                val manager = chain.thisObject
                val slot = chain.getArg(1) as? String
                if (
                    manager === activeManager &&
                    slot != null &&
                    slot in observableTargetSlots
                ) {
                    synchronized(this) {
                        if (manager === activeManager) {
                            refreshStatusPresentationLocked("iconAdded:" + slot)
                        }
                    }
                }
            }
        }

    @Synchronized
    fun currentAppliedStatusIconTint(): Int? {
        val group = activeGroup?.get()
        val peerTint = group?.let { NativeStatusIconEvidence.resolveAppliedStatusIconTint(it, statusIconStaticColorAccessor) }
        val resolvedAnchor = group?.let(NativeStatusTintResolver::resolveTintAnchorView)
        val locationAwareTint =
            NativeStatusTintResolver.resolveLocationAwareManagerTint(
                manager = activeManager,
                anchorView = resolvedAnchor,
            )
        val managerFallbackTint =
            NativeStatusTintResolver.resolveManagerFallbackTint(activeManager)
        return StatusIconTintPolicy.statusIconTint(
            locationAwareTint = locationAwareTint,
            peerAppliedTint = peerTint,
            managerFallbackTint = managerFallbackTint,
            fallbackTint = lastDelivery.presentation.appliedTint,
        )
    }

    private fun refreshStatusPresentationLocked(
        source: String,
        observedNoSimView: View? = null,
        observedNoSimVisible: Boolean? = null,
    ) {
        val group = activeGroup?.get() ?: return
        val noSimView =
            observedNoSimView
                ?: (0 until group.childCount).firstNotNullOfOrNull { index ->
                    group.getChildAt(index).takeIf { child ->
                        NativeStatusSlots.slotOf(child) == NO_SIM_SLOT
                    }
                }
        val noSimVisible =
            observedNoSimVisible
                ?: (noSimView?.let { NativeStatusIconEvidence.isNativeStatusIconVisible(it, statusIconVisibleAccessor) } == true)
        val noSimIcon =
            noSimView?.takeIf { noSimVisible }?.let {
                NativeStatusIconEvidence.resolveNativeIconResource(it, statusIconSourceAccessor)
            }
        val peerTint = NativeStatusIconEvidence.resolveAppliedStatusIconTint(group, statusIconStaticColorAccessor)
        val tintAnchor = NativeStatusTintResolver.resolveTintAnchorView(group)
        val locationAwareTint =
            NativeStatusTintResolver.resolveLocationAwareManagerTint(
                manager = activeManager,
                anchorView = tintAnchor,
            )
        val managerFallbackTint =
            NativeStatusTintResolver.resolveManagerFallbackTint(activeManager)
        val appliedTint =
            StatusIconTintPolicy.statusIconTint(
                locationAwareTint = locationAwareTint,
                peerAppliedTint = peerTint,
                managerFallbackTint = managerFallbackTint,
                fallbackTint = lastDelivery.presentation.appliedTint,
            )
        val presentation =
            PresentationStore.StatusIconPresentation(
                appliedTint = appliedTint,
                noSimVisible = noSimVisible,
                noSimIcon = noSimIcon,
                vpnVisible = vpnContract?.visible(vpnController?.get()) == true,
            )
        val sink = statusPresentationSink
        if (sink != null && deliverPresentation(presentation, sink)) {
            reportPresentation(source, presentation, locationAwareTint, peerTint, managerFallbackTint, tintAnchor)
        }

    }

    private fun reportPresentation(
        source: String,
        presentation: PresentationStore.StatusIconPresentation,
        locationAwareTint: Int?,
        peerTint: Int?,
        managerFallbackTint: Int?,
        tintAnchor: View?,
    ) {
        SysUiPresentationRuntime.emitPassiveDiagnostic {
            val emit = diagnostics?.takeIf { it.isDetailedDiagnosticsEnabled() }?.onStatusPresentation
            if (emit != null) {
                val authority = when {
                    locationAwareTint != null -> "dispatcher-location-aware"
                    peerTint != null -> "peer-static-applied"
                    managerFallbackTint != null -> "manager-global-fallback"
                    else -> "cached-fallback"
                }
                emit(arrayOf(
                    "source" to source,
                    "tint" to tintText(presentation.appliedTint),
                    "tintAuthority" to authority,
                    "locationAwareTint" to tintText(locationAwareTint),
                    "peerTint" to tintText(peerTint),
                    "managerFallbackTint" to tintText(managerFallbackTint),
                    "tintAnchorSlot" to (tintAnchor?.let(NativeStatusSlots::slotOf) ?: "none"),
                    "tintAnchorClass" to (tintAnchor?.javaClass?.simpleName ?: "none"),
                    "noSimVisible" to presentation.noSimVisible,
                    "noSimPackage" to presentation.noSimIcon?.packageName,
                    "noSimResId" to presentation.noSimIcon?.resourceId,
                    "vpnVisible" to presentation.vpnVisible,
                ))
            }
        }
    }

    @Synchronized
    @Suppress("TooGenericExceptionCaught")
    internal fun deliverPresentation(
        presentation: PresentationStore.StatusIconPresentation,
        deliver: (PresentationStore.StatusIconPresentation) -> Unit,
    ): Boolean {
        if (presentation == lastDelivery.presentation) return false

        val previous = lastDelivery
        val pending = Delivery(presentation)
        lastDelivery = pending
        try {
            deliver(presentation)
        } catch (error: Throwable) {
            if (lastDelivery === pending) lastDelivery = previous
            throw error
        }
        return true
    }

    @Synchronized
    internal fun currentStatusIconTint(group: ViewGroup): Int? =
        NativeStatusIconEvidence.resolveAppliedStatusIconTint(group, statusIconStaticColorAccessor)

    private fun clearSessionLocked() {
        failedObservations.clear()
        activeManager = null
        activeGroup = null
        vpnController = null
        lastDelivery = Delivery(PresentationStore.StatusIconPresentation())
    }

    internal sealed interface Result {
        val summary: String

        data object Active : Result {
            override val summary = "active"
        }

        data class Pending(
            val reason: String,
        ) : Result {
            override val summary: String
                get() = "pending:" + reason
        }

        data object Inactive : Result {
            override val summary = "inactive"
        }

        data class Failure(
            val reason: String,
        ) : Result {
            override val summary: String
                get() = "failed:" + reason
        }
    }

}
