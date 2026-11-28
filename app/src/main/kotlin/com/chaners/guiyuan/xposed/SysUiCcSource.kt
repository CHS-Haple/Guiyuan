package com.chaners.guiyuan.xposed

import android.view.View
import android.view.ViewGroup
import com.chaners.guiyuan.xposed.SysUiFatal.rethrow as rethrowFatal
import com.chaners.guiyuan.xposed.SysUiPresentationRuntime.optionalNativeRead
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedInterface.Hooker
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method

internal object SysUiCcSource {
    const val HOOK_COUNT = 4

    private const val CONTROL_CENTER_CLASS =
        "com.miui.systemui.controlcenter.container.ControlCenterExpandControllerDelegate"
    private const val CONTROL_CENTER_EXPANSION_METHOD = "onExpansionChanged"
    private const val CONTROL_CENTER_APPEARANCE_METHOD = "onAppearanceChanged"
    private const val CONTROL_CENTER_VISIBLE_METHOD = "onVisibleChanged"
    private const val CONTROL_CENTER_HEADER_CALLBACK_CLASS =
        "com.android.systemui.controlcenter.shade.ControlCenterHeaderExpandController\$controlCenterCallback\$1"
    private const val CONTROL_CENTER_HEADER_CLASS =
        "com.android.systemui.controlcenter.shade.ControlCenterHeaderExpandController"
    private const val COMBINED_HEADER_CLASS =
        "com.android.systemui.controlcenter.shade.CombinedHeaderController"
    private const val CONTROL_CENTER_FAKE_STATUS_BAR_CLASS =
        "com.android.systemui.controlcenter.phone.widget.ControlCenterFakeStatusIcons"
    private const val DAGGER_LAZY_CLASS = "dagger.Lazy"

    private const val CONTROL_CENTER_EXPANSION_HOOK_ID =
        "combinedstatus.panel.control-center.expansion"
    private const val CONTROL_CENTER_APPEARANCE_HOOK_ID =
        "combinedstatus.panel.control-center.appearance"
    private const val CONTROL_CENTER_VISIBLE_HOOK_ID =
        "combinedstatus.panel.control-center.visible"
    private const val CONTROL_CENTER_FAKE_ATTACHED_HOOK_ID =
        "combinedstatus.panel.control-center.fake-attached"

    private var probe = ProbeState()
    @Volatile
    private var failedInstallHandles: List<HookHandle> = emptyList()
    @Volatile
    private var homeEligible: Boolean? = null
    private var anchorContract: AnchorContract? = null
    private var headerRef = WeakReference<Any>(null)
    private var fakeIslandContractRootRef = WeakReference<ViewGroup>(null)
    internal class Callbacks(
        val onUpdate: ((Update) -> Unit)? = null,
        val onAfterNativeExpansion: ((Float) -> Unit)? = null,
        val onFakePresentationAttached: ((ViewGroup) -> Unit)? = null,
        val onRuntimeFailure: ((Throwable) -> Unit)? = null,
    )

    /** Exact native method selection only; no listener, HookHandle or runtime state stored here. */
    private class CcHookMethods(
        val ccClass: Class<*>,
        val visibleMethod: Method,
        val fakeAttachedMethod: Method,
        val expansionMethod: Method,
        val appearanceMethod: Method,
    ) {
        companion object {
            fun resolve(classLoader: ClassLoader): CcHookMethods {
                val ccClass =
                    Class.forName(CONTROL_CENTER_CLASS, false, classLoader)
                val visibleMethod =
                    ccClass
                        .getDeclaredMethod(
                            CONTROL_CENTER_VISIBLE_METHOD,
                            Boolean::class.javaPrimitiveType,
                        )
                        .apply { isAccessible = true }
                val fakeStatusBarClass =
                    Class.forName(
                        CONTROL_CENTER_FAKE_STATUS_BAR_CLASS,
                        false,
                        classLoader,
                    )
                val fakeAttachedMethod =
                    fakeStatusBarClass.declaredMethods
                        .firstOrNull { method ->
                            method.name == "onAttachedToWindow" &&
                                method.parameterCount == 0
                        }
                        ?.apply { isAccessible = true }
                        ?: error("control-center-fake-attached-method-missing")
                val headerCallbackClass =
                    Class.forName(
                        CONTROL_CENTER_HEADER_CALLBACK_CLASS,
                        false,
                        classLoader,
                    )
                val expansionMethod =
                    headerCallbackClass
                        .getDeclaredMethod(
                            CONTROL_CENTER_EXPANSION_METHOD,
                            Float::class.javaPrimitiveType,
                        )
                        .apply { isAccessible = true }
                val appearanceMethod =
                    headerCallbackClass
                        .getDeclaredMethod(
                            CONTROL_CENTER_APPEARANCE_METHOD,
                            Boolean::class.javaPrimitiveType,
                            Boolean::class.javaPrimitiveType,
                        )
                        .apply { isAccessible = true }

                return CcHookMethods(
                    ccClass, visibleMethod, fakeAttachedMethod, expansionMethod, appearanceMethod,
                )
            }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    fun install(
        module: XposedModule,
        classLoader: ClassLoader,
        callbacks: Callbacks = Callbacks(),
        onEvent: ((String) -> Unit)? = null,
        isProbeEnabled: () -> Boolean = { false },
    ): List<HookHandle> {
        check(failedInstallHandles.isEmpty()) { "partial-hook-state" }

        val methods = CcHookMethods.resolve(classLoader)

        anchorContract =
            AnchorContract.resolve(
                classLoader = classLoader,
                delegateClass = methods.ccClass,
            )

        val handles =
            ArrayList<HookHandle>(HOOK_COUNT)
        try {
            handles +=
                module
                    .hook(methods.visibleMethod)
                    .setId(CONTROL_CENTER_VISIBLE_HOOK_ID)
                    .intercept(visibleHooker(callbacks, onEvent, isProbeEnabled))

            handles +=
                module
                    .hook(methods.fakeAttachedMethod)
                    .setId(CONTROL_CENTER_FAKE_ATTACHED_HOOK_ID)
                    .intercept(fakeAttachedHooker(callbacks, onEvent, isProbeEnabled))

            // Native visibility is the CC runtime authority.
            // Notification Shade keeps the native Home carrier lifecycle.
            if (homeEligible == null) {
                homeEligible = true
            }

            handles +=
                module
                    .hook(methods.expansionMethod)
                    .setId(CONTROL_CENTER_EXPANSION_HOOK_ID)
                    .intercept(expansionHooker(callbacks))

            handles +=
                module
                    .hook(methods.appearanceMethod)
                    .setId(CONTROL_CENTER_APPEARANCE_HOOK_ID)
                    .intercept(appearanceHooker(callbacks))

            return handles
        } catch (error: Throwable) {
            val remaining = handles.asReversed().filter { it.unhookFailed() }
            failedInstallHandles = remaining
            homeEligible = false
            rethrowFatal(error)
            if (remaining.isNotEmpty()) {
                throw IllegalStateException("control-center-hook-cleanup-failed", error)
            }
            throw error
        }
    }

    private fun visibleHooker(
        callbacks: Callbacks,
        onEvent: ((String) -> Unit)?,
        isProbeEnabled: () -> Boolean,
    ): Hooker = Hooker { chain ->
        val result = chain.proceed()
        val handled = dispatchRuntimeCallback(
            callback = {
                val visible = chain.getArg(0) as? Boolean
                homeEligible = allowsHome(visible)
                // One native header witness for this visibility event.
                val contract = if (visible == true) anchorContract else null
                val header =
                    if (visible == true) resolveHeader(chain.thisObject, contract)
                    else null
                val presentationHost =
                    header?.let { contract?.fakePresentationRoot(it) }
                val sourceScene =
                    if (visible == true) resolveSourceScene(contract, header)
                    else null
                val transitionEndpoints =
                    header?.let { contract?.transitionEndpoints(it) }
                val update =
                    Update(
                        visible = visible,
                        presentationHost = presentationHost,
                        sourceScene = sourceScene,
                        transitionEndpoints = transitionEndpoints,
                        batteryIslandActive =
                            header?.let { contract?.batteryIslandActive(it) },
                    )
                callbacks.onUpdate?.invoke(update)
                dispatchRuntimeCallback(
                    callback = {
                        emitDiagnostic(update, onEvent, isProbeEnabled)
                    },
                )
            },
            onFailure = callbacks.onRuntimeFailure,
        )
        if (!handled) homeEligible = false
        result
    }

    private fun fakeAttachedHooker(
        callbacks: Callbacks,
        onEvent: ((String) -> Unit)?,
        isProbeEnabled: () -> Boolean,
    ): Hooker = Hooker { chain ->
        val result = chain.proceed()
        var observed: ViewGroup? = null
        dispatchRuntimeCallback(
            callback = { observed = chain.thisObject as? ViewGroup },
            onFailure = callbacks.onRuntimeFailure,
        )
        val root = observed
        if (root != null) {
            dispatchRuntimeCallback(
                callback =
                    callbacks.onFakePresentationAttached?.let { callback ->
                        { callback(root) }
                    },
                onFailure = callbacks.onRuntimeFailure,
            )
            dispatchRuntimeCallback(
                callback = {
                    if (onEvent != null && isProbeEnabled()) {
                        onEvent(
                            "controlCenterFakeLifecycle attached " +
                                "root=" + root.javaClass.name +
                                " attachedToWindow=" +
                                root.isAttachedToWindow,
                        )
                        describeFakeIslandContractOnce(root)?.let(onEvent)
                    }
                },
            )
        }
        result
    }

    private fun expansionHooker(
        callbacks: Callbacks,
    ): Hooker = Hooker { chain ->
        var fraction: Float? = null
        // Commit the projection before native expansion without
        // letting a failed contract read suppress native execution.
        val handled = dispatchRuntimeCallback(
            callback = {
                fraction =
                    nativeFraction(
                        (chain.getArg(0) as? Number)?.toFloat(),
                    )
                val contract = anchorContract
                val header = contract?.headerFromCallback(chain.thisObject)
                val transitionEndpoints =
                    header?.let { contract?.transitionEndpoints(it) }
                val batteryIslandActive =
                    header?.let { contract?.batteryIslandActive(it) }
                val update =
                    Update(
                        fraction = fraction,
                        transitionEndpoints = transitionEndpoints,
                        batteryIslandActive = batteryIslandActive,
                    )
                callbacks.onUpdate?.invoke(update)
            },
            onFailure = callbacks.onRuntimeFailure,
        )
        val result = chain.proceed()
        val sample = fraction
        if (handled && sample != null) {
            // Commit the native fraction-zero Home handoff
            // only AFTER SystemUI finishes its own view
            // alpha/translation/visibility mutations.
            dispatchRuntimeCallback(
                callback = { callbacks.onAfterNativeExpansion?.invoke(sample) },
                onFailure = callbacks.onRuntimeFailure,
            )
        }
        result
    }

    private fun appearanceHooker(
        callbacks: Callbacks,
    ): Hooker = Hooker { chain ->
        val result = chain.proceed()
        dispatchRuntimeCallback(
            callback = {
                val first = chain.getArg(0) as? Boolean
                val second = chain.getArg(1) as? Boolean
                val contract = anchorContract
                val header = contract?.headerFromCallback(chain.thisObject)
                val update =
                    Update(
                        appearance = first,
                        appearanceAnimated = second,
                        transitionEndpoints =
                            header?.let { contract?.transitionEndpoints(it) },
                        batteryIslandActive =
                            header?.let { contract?.batteryIslandActive(it) },
                    )
                callbacks.onUpdate?.invoke(update)
            },
            onFailure = callbacks.onRuntimeFailure,
        )
        result
    }

    val failedInstallHookCount: Int
        get() = failedInstallHandles.size

    fun resetRuntimeState() {
        synchronized(this) {
            probe = ProbeState()
            failedInstallHandles = emptyList()
            homeEligible = null
            anchorContract = null
            headerRef = WeakReference(null)
            fakeIslandContractRootRef = WeakReference(null)
        }
    }

    @Synchronized
    private fun describeFakeIslandContractOnce(root: ViewGroup): String? {
        if (fakeIslandContractRootRef.get() === root) return null
        fakeIslandContractRootRef = WeakReference(root)
        return CcFakeIslandContractProbe.describe(root)
    }

    @Suppress("TooGenericExceptionCaught")
    internal fun dispatchRuntimeCallback(
        callback: (() -> Unit)?,
        onFailure: ((Throwable) -> Unit)? = null,
    ): Boolean {
        callback ?: return true
        return try {
            callback()
            true
        } catch (error: Throwable) {
            rethrowFatal(error)
            if (onFailure != null) {
                try {
                    onFailure(error)
                } catch (failure: Throwable) {
                    rethrowFatal(failure)
                }
            }
            false
        }
    }

    internal fun nativeFraction(value: Float?): Float? =
        value?.takeIf { it.isFinite() }

    fun currentHomeEligibility(): Boolean? =
        if (failedInstallHandles.isEmpty()) homeEligible else false

    // Read-only CC window snapshot at native AOD/visibility event boundaries.
    fun nativeVisualState(): String? {
        val header = headerRef.get() ?: return null
        val endpoints = anchorContract?.transitionEndpoints(header) ?: return null
        fun describe(view: View): String =
            "shown=" + view.isShown +
                ",alpha=" + view.alpha +
                ",visibility=" + view.visibility +
                ",windowVisibility=" + view.windowVisibility +
                ",attached=" + view.isAttachedToWindow
        return "fake={" + describe(endpoints.fakeRoot) + "}" +
            ":final={" + describe(endpoints.finalRoot) + "}" +
            ":root={" + describe(endpoints.finalRoot.rootView) + "}"
    }

    @Synchronized
    fun restoreHomeEligibility(eligible: Boolean?) {
        if (eligible != null) {
            homeEligible = eligible
        }
    }

    internal fun allowsHome(visible: Boolean?): Boolean =
        visible == false

    private fun resolveHeader(delegate: Any?, contract: AnchorContract?): Any? {
        delegate ?: return null
        contract ?: return null
        return headerRef.get()
            ?: contract.resolveHeader(delegate)?.also { resolved ->
                headerRef = WeakReference(resolved)
            }
    }

    private fun resolveSourceScene(
        contract: AnchorContract?,
        header: Any?,
    ): SourceScene {
        contract ?: return SourceScene.UNKNOWN
        header ?: return SourceScene.UNKNOWN
        val realSystemIcons =
            contract.realSystemIcons(header)
                ?: return SourceScene.UNKNOWN
        return classifySourceScene(
            homeIdentityMatches =
                SysUiPresentationOwner.ownsBatteryContainer(realSystemIcons),
            structuralScene =
                SysUiSceneSource.steadySourceScene(realSystemIcons),
        )
    }

    internal fun classifySourceScene(
        homeIdentityMatches: Boolean,
        structuralScene: SourceScene,
    ): SourceScene =
        if (homeIdentityMatches) {
            SourceScene.HOME
        } else {
            structuralScene
        }

    @Synchronized
    private fun emitDiagnostic(
        update: Update,
        onEvent: ((String) -> Unit)?,
        isProbeEnabled: () -> Boolean,
    ) {
        if (onEvent == null || !isProbeEnabled()) {
            return
        }
        val probe = probe
        val visibleChanged =
            update.visible != null && update.visible != probe.visible
        val sourceSceneChanged =
            update.sourceScene != null &&
                update.sourceScene != probe.sourceScene
        val batteryIslandChanged =
            update.batteryIslandActive != null &&
                update.batteryIslandActive != probe.batteryIsland

        if (update.visible != null) probe.visible = update.visible
        if (update.sourceScene != null) {
            probe.sourceScene = update.sourceScene
        }
        if (update.batteryIslandActive != null) {
            probe.batteryIsland = update.batteryIslandActive
        }

        if (
            !DiagnosticPolicy.shouldReport(
                visibleChanged = visibleChanged,
                sourceSceneChanged = sourceSceneChanged,
                batteryIslandChanged = batteryIslandChanged,
            )
        ) {
            return
        }

        val sourceSceneSummary =
            update.sourceScene?.let { " sourceScene=" + it.name }.orEmpty()
        val batteryIslandSummary =
            update.batteryIslandActive?.let { " batteryIsland=" + it }.orEmpty()
        dispatchRuntimeCallback(
            callback = {
                onEvent(
                    "panelTransition source=control-center" +
                        " fraction=" + (update.fraction ?: "none") +
                        " expanded=none tracking=none" +
                        " visible=" + (update.visible ?: probe.visible ?: "none") +
                        sourceSceneSummary +
                        batteryIslandSummary +
                        " authority=hyperos-native-callback",
                )
            },
        )
    }

    internal data class Update(
        val fraction: Float? = null,
        val visible: Boolean? = null,
        val presentationHost: ViewGroup? = null,
        val sourceScene: SourceScene? = null,
        val appearance: Boolean? = null,
        val appearanceAnimated: Boolean? = null,
        val transitionEndpoints: TransitionEndpoints? = null,
        val batteryIslandActive: Boolean? = null,
    )

    internal data class TransitionEndpoints(
        val fakeRoot: ViewGroup,
        val finalRoot: ViewGroup,
    )

    // Group reflection lookups by their native contract role, not callback lifetime.
    // Preserve the same declaring classes, lookup order, and fail-native boundary.
    private class CallbackFields(
        val type: Class<*>,
        val callbacks: Field,
        val outer: Field,
    )

    private class HeaderFields(
        val batteryIsland: Field,
        val systemIcons: Field,
        val controller: Field,
    )

    private class CombinedHeaderFields(
        val fakeStatusBar: Field,
        val statusBar: Field,
    )

    private class AnchorContract(
        private val callbackFields: CallbackFields,
        private val headerFields: HeaderFields,
        private val lazyGetMethod: Method,
        private val combinedHeaderFields: CombinedHeaderFields,
    ) {
        fun resolveHeader(delegate: Any): Any? {
            val callbacks =
                optionalNativeRead { callbackFields.callbacks.get(delegate) as? Iterable<*> }
                    ?: return null
            val callback =
                callbacks.firstOrNull { candidate ->
                    candidate != null && callbackFields.type.isInstance(candidate)
                } ?: return null
            return optionalNativeRead { callbackFields.outer.get(callback) }
        }

        fun realSystemIcons(header: Any): ViewGroup? =
            optionalNativeRead { headerFields.systemIcons.get(header) as? ViewGroup }

        fun fakePresentationRoot(header: Any): ViewGroup? =
            fakeStatusBar(header)

        fun transitionEndpoints(
            header: Any,
        ): TransitionEndpoints? {
            // Use the same native combined-header witness for both endpoints.
            val combined = combinedHeader(header) ?: return null
            val fakeRoot =
                optionalNativeRead { combinedHeaderFields.fakeStatusBar.get(combined) as? ViewGroup }
                    ?: return null
            val finalRoot =
                optionalNativeRead { combinedHeaderFields.statusBar.get(combined) as? ViewGroup }
                    ?: return null
            return TransitionEndpoints(
                fakeRoot = fakeRoot,
                finalRoot = finalRoot,
            )
        }

        fun batteryIslandActive(header: Any): Boolean? =
            readBoolean(headerFields.batteryIsland, header)

        fun headerFromCallback(callback: Any?): Any? =
            callback
                ?.let { candidate ->
                    optionalNativeRead { callbackFields.outer.get(candidate) }
                }

        private fun combinedHeader(header: Any): Any? {
            val lazy =
                optionalNativeRead { headerFields.controller.get(header) }
                    ?: return null
            return optionalNativeRead { lazyGetMethod.invoke(lazy) }
        }

        private fun fakeStatusBar(header: Any): ViewGroup? {
            val combinedHeader = combinedHeader(header) ?: return null
            return optionalNativeRead {
                combinedHeaderFields.fakeStatusBar.get(combinedHeader) as? ViewGroup
            }
        }

        private fun readBoolean(field: Field, target: Any): Boolean? =
            optionalNativeRead { field.getBoolean(target) }

        companion object {
            fun resolve(
                classLoader: ClassLoader,
                delegateClass: Class<*>,
            ): AnchorContract? =
                optionalNativeRead {
                    val callbackClass =
                        Class.forName(
                            CONTROL_CENTER_HEADER_CALLBACK_CLASS,
                            false,
                            classLoader,
                        )
                    val headerClass =
                        Class.forName(
                            CONTROL_CENTER_HEADER_CLASS,
                            false,
                            classLoader,
                        )
                    val combinedHeaderClass =
                        Class.forName(
                            COMBINED_HEADER_CLASS,
                            false,
                            classLoader,
                        )
                    val lazyClass =
                        Class.forName(
                            DAGGER_LAZY_CLASS,
                            false,
                            classLoader,
                        )
                    AnchorContract(
                        callbackFields = CallbackFields(
                            type = callbackClass,
                            callbacks = delegateClass.getDeclaredField("callbacks").accessible(),
                            outer = callbackClass.getDeclaredField("this\$0").accessible(),
                        ),
                        headerFields = HeaderFields(
                            batteryIsland = headerClass.getDeclaredField("isAddBatteryIsland").accessible(),
                            systemIcons = headerClass.getDeclaredField("realSystemIcons").accessible(),
                            controller = headerClass.getDeclaredField("headerController").accessible(),
                        ),
                        lazyGetMethod = lazyClass.getDeclaredMethod("get").apply {
                            isAccessible = true
                        },
                        combinedHeaderFields = CombinedHeaderFields(
                            fakeStatusBar = combinedHeaderClass
                                .getDeclaredField("controlCenterFakeStatusBar").accessible(),
                            statusBar = combinedHeaderClass
                                .getDeclaredField("controlCenterStatusBar").accessible(),
                        ),
                    )
                }
        }
    }

    private fun Field.accessible(): Field =
        apply { isAccessible = true }

    internal object DiagnosticPolicy {
        fun shouldReport(
            visibleChanged: Boolean,
            sourceSceneChanged: Boolean,
            batteryIslandChanged: Boolean,
        ): Boolean =
            visibleChanged ||
                sourceSceneChanged ||
                batteryIslandChanged
    }

    private data class ProbeState(
        var visible: Boolean? = null,
        var sourceScene: SourceScene? = null,
        var batteryIsland: Boolean? = null,
    )
}
