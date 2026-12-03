package com.chaners.guiyuan.xposed.network

import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.chaners.guiyuan.xposed.network.NetworkNativeHookContract.COLLECTOR_CLASS_ID_FIELD_NAME
import com.chaners.guiyuan.xposed.network.NetworkNativeHookContract.EmitterHooks
import com.chaners.guiyuan.xposed.network.NetworkNativeHookContract.InstallStageException
import com.chaners.guiyuan.xposed.network.NetworkNativeHookContract.WifiSeedContract
import com.chaners.guiyuan.xposed.network.NetworkNativeHookContract.atStage
import com.chaners.guiyuan.xposed.network.NetworkNativeHookContract.resolveEmitterMethod
import com.chaners.guiyuan.xposed.network.NetworkNativeHookContract.resolveMobileHooks
import com.chaners.guiyuan.xposed.network.NetworkNativeHookContract.resolveWifiHooks
import com.chaners.guiyuan.xposed.network.WifiNativeSemantic.WifiSemanticValue
import com.chaners.guiyuan.xposed.network.WifiNativeSemantic.decodeWifiSemantic
import com.chaners.guiyuan.xposed.network.WifiNativeSemantic.effectiveAppliedWifiSemantic
import com.chaners.guiyuan.xposed.SysUiFatal.rethrow as rethrowFatal
import com.chaners.guiyuan.xposed.NativeParticipantAccess
import com.chaners.guiyuan.xposed.NativeStatusSlots
import com.chaners.guiyuan.xposed.NativeStatusIdentity
import com.chaners.guiyuan.xposed.SysUiHostRegistry
import com.chaners.guiyuan.xposed.StatusStateStore
import com.chaners.guiyuan.xposed.prefs.VisualPrefsOwner
import com.chaners.guiyuan.xposed.unhookFailed
import com.chaners.guiyuan.xposed.SysUiPresentationRuntime
import com.chaners.guiyuan.xposed.SysUiPresentationRuntime.optionalNativeRead
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedInterface.Hooker
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

internal object SysUiNetworkSource {
    // Callbacks are bound to one installing runtime generation, not native Views.
    internal data class Sinks(
        val onWifiState: (StatusStateStore.WifiState) -> Unit,
        val onWifiActivity: (Int?) -> Unit,
        val onMobileSignal: (subscriptionId: Int, signal: SignalStrength) -> Unit,
        val onMobileActivityResource: (subscriptionId: Int, resourceId: Int?, visible: Boolean) -> Unit,
        val onMobileActivityVisibility: (subscriptionId: Int, visible: Boolean) -> Unit,
        val onPresentationChanged: (() -> Unit)?,
        val onWifiStandard: (WifiStandardState) -> Unit = {},
    )

    internal data class Diagnostics(
        val onRuntimeFailure: (String, Throwable) -> Unit,
        val onEvent: ((String) -> Unit)?,
        val isDetailedDiagnosticsEnabled: () -> Boolean,
    )

    const val WIFI_BINDER_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.wifi.ui.binder.MiuiWifiViewBinder"
    const val WIFI_BIND_METHOD_NAME = "bind"
    const val WIFI_ICON_EMITTER_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.wifi.ui.binder.MiuiWifiViewBinder\$bind\$1\$1\$2\$1"
    const val WIFI_ICON_EMIT_METHOD_NAME = "emit"
    private const val WIFI_ACTIVITY_COLLECTOR_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.wifi.ui.binder.MiuiWifiViewBinder\$bind\$1\$1\$4\$1"
    const val WIFI_LOCATION_VIEW_MODEL_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.wifi.ui.viewmodel.LocationBasedWifiViewModel"
    const val HOME_WIFI_VIEW_MODEL_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.wifi.ui.viewmodel.HomeWifiViewModel"
    private const val HOME_WIFI_VIEW_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.wifi.ui.view.ModernStatusBarWifiView"
    private const val WIFI_VIEW_BINDING_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.wifi.ui.binder.MiuiWifiViewBinder\$bind\$2"
    private const val MODERN_STATUS_BAR_VIEW_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.shared.ui.view.ModernStatusBarView"
    private const val MODERN_STATUS_BAR_VIEW_BINDING_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.shared.ui.binder.ModernStatusBarViewBinding"

    const val MOBILE_BINDER_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.mobile.ui.binder.MiuiMobileIconBinder"
    private const val NATIVE_MOBILE_VIEW_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.mobile.ui.view.ModernStatusBarMobileView"
    private const val NATIVE_HOME_ICON_GROUP_CLASS_NAME =
        "com.android.systemui.statusbar.views.MiuiStatusIconContainer"
    const val MOBILE_BIND_METHOD_NAME = "bind"
    const val MOBILE_LOCATION_VIEW_MODEL_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.mobile.ui.viewmodel.LocationBasedMobileViewModel"
    const val HOME_MOBILE_VIEW_MODEL_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.mobile.ui.viewmodel.HomeMobileIconViewModel"
    const val MOBILE_ICON_VIEW_MODEL_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.mobile.ui.viewmodel.MiuiMobileIconViewModel"
    const val MOBILE_VIEW_LOGGER_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.mobile.ui.MobileViewLogger"
    const val MOBILE_SIGNAL_EMITTER_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.mobile.ui.binder.MiuiMobileIconBinder\$bind\$1\$1\$4\$2"
    const val MOBILE_SIGNAL_EMIT_METHOD_NAME = "emit"
    private const val MOBILE_ACTIVITY_COLLECTOR_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.mobile.ui.binder.MiuiMobileIconBinder\$bind\$1\$1\$8\$1"
    private const val MOBILE_ACTIVITY_VISIBILITY_COLLECTOR_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.mobile.ui.binder.MiuiMobileIconBinder\$bind\$1\$1\$13\$1"
    private const val MOBILE_ACTIVITY_VISIBILITY_CLASS_ID = 4

    const val HOOK_COUNT = 9

    private const val WIFI_BIND_HOOK_ID = "combinedstatus.network.wifi.bind"
    private const val WIFI_ICON_HOOK_ID = "combinedstatus.network.wifi.icon"
    private const val WIFI_ACTIVITY_HOOK_ID = "combinedstatus.network.wifi.activity"
    private const val WIFI_STANDARD_PRODUCER_HOOK_ID = "combinedstatus.network.wifi.standardProducer"
    private const val WIFI_STANDARD_COLLECTOR_HOOK_ID = "combinedstatus.network.wifi.standardCollector"
    private const val COROUTINE_RESUME_METHOD = "invokeSuspend"
    private const val WIFI_STANDARD_COLLECTOR_CLASS_NAME =
        WIFI_BINDER_CLASS_NAME + "\$bind\$1\$1\$5\$1"
    private const val WIFI_ICON_COLLECTOR_CLASS_ID = 1
    private const val WIFI_SEED_LOG_PREFIX = "networkPipeline wifi seed source="
    private const val SUB_ID_LOG_FIELD = "subId="
    private const val UNKNOWN_LOG_VALUE = "unknown"
    private const val MOBILE_BIND_HOOK_ID = "combinedstatus.network.mobile.bind"
    private const val MOBILE_SIGNAL_HOOK_ID = "combinedstatus.network.mobile.signal"
    private const val MOBILE_ACTIVITY_HOOK_ID = "combinedstatus.network.mobile.activity"
    private const val MOBILE_ACTIVITY_VISIBILITY_HOOK_ID = "combinedstatus.network.mobile.activityVisibility"

    private val hookIds = setOf(
        WIFI_BIND_HOOK_ID,
        WIFI_ICON_HOOK_ID,
        WIFI_ACTIVITY_HOOK_ID,
        WIFI_STANDARD_PRODUCER_HOOK_ID,
        WIFI_STANDARD_COLLECTOR_HOOK_ID,
        MOBILE_BIND_HOOK_ID,
        MOBILE_SIGNAL_HOOK_ID,
        MOBILE_ACTIVITY_HOOK_ID,
        MOBILE_ACTIVITY_VISIBILITY_HOOK_ID,
    )

    private fun callbackFailed(
        source: String,
        error: Throwable,
        onRuntimeFailure: (String, Throwable) -> Unit,
    ) {
        rethrowFatal(error)
        SysUiPresentationRuntime.emitPassiveDiagnostic {
            onRuntimeFailure(source, error)
        }
    }

    // Each bind owns its rollback even when the native ViewModel is reused.
    private class WifiBinding(val viewModel: Any?)
    private val wifiRoots = WeakHashMap<ViewGroup, WifiBinding>()
    // A native rebinding can reuse the same SIM ID.
    private class MobileBinding(val subscriptionId: Int?)

    private val mobileRoots = WeakHashMap<ViewGroup, MobileBinding>()
    // Native getSubId() is stable for the SystemUI root class; look up its
    // reflective method once. Never cache a native root or subscription value.
    private var nativeMobileSubIdMethod: Method? = null
    private val lastWifiEvents = WeakHashMap<ImageView, String>()
    private val lastWifiTaggedResources = WeakHashMap<ImageView, Int?>()
    private val lastMobileEvents = WeakHashMap<ImageView, String>()

    @Volatile
    private var wifiSeedContract: WifiSeedContract? = null

    @Volatile
    private var wifiStandardContract: WifiStandardNativeContract? = null
    @Volatile
    private var wifiStandardObservation = WifiStandardObservation()

    internal data class InstallFailure(
        val component: String,
        val stage: String,
        val errorType: String,
        val reason: String,
    )

    internal data class MobilePresentationBinding(
        val root: ViewGroup,
        val subscriptionId: Int,
    )

    internal data class BindingRestoreResult(
        val wifiRoots: Int,
        val mobileRoots: Int,
    )

    internal data class InstallResult(
        val handles: List<HookHandle>,
        val wifiReady: Boolean,
        val mobileReady: Boolean,
        val failures: List<InstallFailure>,
    )

    private data class BranchInstallResult(
        val handles: List<HookHandle>,
        val ready: Boolean,
        val failure: InstallFailure?,
    )

    @Suppress("TooGenericExceptionCaught")
    fun install(
        module: XposedModule,
        classLoader: ClassLoader,
        sinks: Sinks,
        diagnostics: Diagnostics,
    ): InstallResult {
        val (_, onEvent, isDetailedDiagnosticsEnabled) = diagnostics
        val warned = AtomicBoolean(false)
        fun warn(error: Throwable) {
            rethrowFatal(error)
            if (warned.compareAndSet(false, true)) {
                SysUiPresentationRuntime.emitPassiveDiagnostic {
                    Log.w("Guiyuan[Network]", "Diagnostic failed", error)
                }
            }
        }
        val diagnosticEvent: ((String) -> Unit)? =
            onEvent?.let { sink ->
                { event: String ->
                    try {
                        sink(event)
                    } catch (error: Throwable) {
                        warn(error)
                    }
                }
            }
        val diagnosticEnabled: () -> Boolean = {
            try {
                isDetailedDiagnosticsEnabled()
            } catch (error: Throwable) {
                warn(error)
                false
            }
        }
        val guardedDiagnostics =
            diagnostics.copy(
                onEvent = diagnosticEvent,
                isDetailedDiagnosticsEnabled = diagnosticEnabled,
            )
        val optionalFailures = mutableListOf<InstallFailure>()
        val wifi = installWifi(module, classLoader, sinks, guardedDiagnostics, optionalFailures)
        val mobile = installMobile(module, classLoader, sinks, guardedDiagnostics)

        return InstallResult(
            handles = wifi.handles + mobile.handles,
            wifiReady = wifi.ready,
            mobileReady = mobile.ready,
            failures = listOfNotNull(wifi.failure, mobile.failure) + optionalFailures,
        )
    }

    @Suppress("TooGenericExceptionCaught")
    private fun installWifi(
        module: XposedModule,
        classLoader: ClassLoader,
        sinks: Sinks,
        diagnostics: Diagnostics,
        optionalFailures: MutableList<InstallFailure>,
    ): BranchInstallResult {
        val created = mutableListOf<HookHandle>()
        val active = AtomicBoolean(false)

        return try {
            val hooks = resolveWifiHooks(classLoader)
            wifiSeedContract = hooks.seedContract

            created +=
                atStage("wifi.hook.bind") {
                    module
                        .hook(hooks.wifiBindMethod)
                        .setId(WIFI_BIND_HOOK_ID)
                        .intercept(
                            wifiBindHooker(
                                active = active,
                                seedContract = hooks.seedContract,
                                sinks = sinks,
                                diagnostics = diagnostics,
                            ),
                        )
                }
            created +=
                atStage("wifi.hook.iconEmit") {
                    module
                        .hook(hooks.emitter.emitMethod)
                        .setId(WIFI_ICON_HOOK_ID)
                        .intercept(
                            wifiIconHooker(
                                active = active,
                                emitterHooks = hooks.emitter,
                                seedContract = hooks.seedContract,
                                sinks = sinks,
                                diagnostics = diagnostics,
                            ),
                        )
                }

            installOptionalWifiActivity(module, classLoader, active, sinks, diagnostics)
                ?.let { created += it }

            created += installOptionalWifiStandard(module, classLoader, active, sinks, diagnostics, optionalFailures)
            active.set(true)
            BranchInstallResult(
                handles = created.toList(),
                ready = true,
                failure = null,
            )
        } catch (error: InstallStageException) {
            active.set(false)
            wifiSeedContract = null
            wifiStandardContract = null
            failedBranch("wifi", error, created)
        }
    }


    // This third Wi-Fi activity signal is optional: a missing OEM collector
    // must not roll back the mandatory bind and icon delivery Hooks.
    private fun installOptionalWifiActivity(
        module: XposedModule,
        classLoader: ClassLoader,
        active: AtomicBoolean,
        sinks: Sinks,
        diagnostics: Diagnostics,
    ): HookHandle? {
        // The exact HyperOS collector writes its original activity drawable ID to the View tag.
        return runCatching {
            val collector = Class.forName(WIFI_ACTIVITY_COLLECTOR_CLASS_NAME, false, classLoader)
            val activityField = collector.getDeclaredField("\$wifiActivity").apply { isAccessible = true }
            val method = collector.getDeclaredMethod(COROUTINE_RESUME_METHOD, Any::class.java)
            module.hook(method)
                .setId(WIFI_ACTIVITY_HOOK_ID)
                .intercept(
                    wifiActivityHooker(
                        active = active,
                        activityField = activityField,
                        sinks = sinks,
                        diagnostics = diagnostics,
                    ),
                )
        }.onFailure(::rethrowFatal).getOrNull()
    }

    // Optional native standard observers; no result/argument/Flow replacement.
    private fun installOptionalWifiStandard(
        module: XposedModule,
        loader: ClassLoader,
        active: AtomicBoolean,
        sinks: Sinks,
        diagnostics: Diagnostics,
        failures: MutableList<InstallFailure>,
    ): List<HookHandle> {
        val contract = optionalStandardStage("wifi.standard.resolve", failures) {
            WifiStandardNativeContract.resolve(loader)
        } ?: return emptyList()
        wifiStandardContract = contract
        val observation = wifiStandardObservation
        val publish = sinks.onWifiStandard
        val producer = optionalStandardStage("wifi.standard.hook.producer", failures) {
            module.hook(contract.producerMethod)
                .setId(WIFI_STANDARD_PRODUCER_HOOK_ID)
                .intercept(wifiStandardProducerHooker(active, contract, observation, sinks))
        }
        val collector = optionalStandardStage("wifi.standard.hook.collector", failures) {
            val type = Class.forName(WIFI_STANDARD_COLLECTOR_CLASS_NAME, false, loader)
            val field = type.getDeclaredField("\$wifiStandard").apply {
                check(TextView::class.java.isAssignableFrom(this.type))
                isAccessible = true
            }
            val method = type.getDeclaredMethod(COROUTINE_RESUME_METHOD, Any::class.java)
            module.hook(method)
                .setId(WIFI_STANDARD_COLLECTOR_HOOK_ID)
                .intercept(wifiStandardCollectorHooker(active, contract, field, diagnostics) { flow, filtered, style ->
                    publish(observation.seed(flow, filtered, style, VisualPrefsOwner.current().typography))
                })
        }
        return listOfNotNull(producer, collector)
    }

    private inline fun <T> optionalStandardStage(
        stage: String,
        failures: MutableList<InstallFailure>,
        block: () -> T,
    ): T? = try {
        atStage(stage, block)
    } catch (error: InstallStageException) {
        failures += installFailure("wifi-standard", error)
        null
    }

    private fun wifiStandardProducerHooker(
        active: AtomicBoolean,
        contract: WifiStandardNativeContract,
        observation: WifiStandardObservation,
        sinks: Sinks,
    ): Hooker = Hooker { chain ->
        val result = chain.proceed()
        if (active.get()) {
            optionalNativeRead {
                WifiStandardState.nativeValue(result)?.let { value ->
                    observation.raw(contract.producerFlow(chain.thisObject), value)
                        ?.let(sinks.onWifiStandard)
                }
            }
        }
        result
    }

    @Suppress("TooGenericExceptionCaught")
    private fun wifiStandardCollectorHooker(
        active: AtomicBoolean,
        contract: WifiStandardNativeContract,
        field: Field,
        diagnostics: Diagnostics,
        onObserved: (Any?, Int?, WifiStandardTextStyle?) -> Unit,
    ): Hooker = Hooker { chain ->
        val result = chain.proceed()
        if (active.get()) {
            try {
                val text = optionalNativeRead { field.get(chain.thisObject) as? TextView }
                val binding = currentHomeWifiBinding()
                if (text != null && binding != null && isDescendantOf(text, binding.first)) {
                    val flow = contract.homeFlow(binding.second) ?: return@Hooker result
                    val filtered = contract.filteredValue(flow)
                    onObserved(flow, filtered, WifiStandardNativeStyle.read(binding.first, VisualPrefsOwner.current().typography))
                }
            } catch (error: Throwable) {
                callbackFailed("wifi-standard", error, diagnostics.onRuntimeFailure)
            }
        }
        result
    }

    private fun isDescendantOf(view: View, root: ViewGroup): Boolean {
        var parent: View? = view
        while (parent != null) {
            if (parent === root) return true
            parent = parent.parent as? View
        }
        return false
    }

    fun seedRestoredWifiStandard(): WifiStandardState? {
        if (wifiStandardContract == null || StatusStateStore.snapshot().wifi == StatusStateStore.WifiState.Hidden) return null
        val binding = currentHomeWifiBinding() ?: return null
        return seedWifiStandard(binding.first, binding.second)
    }

    private fun seedWifiStandard(root: ViewGroup, viewModel: Any): WifiStandardState? {
        val contract = wifiStandardContract ?: return null
        val flow = contract.homeFlow(viewModel) ?: return null
        val selection = VisualPrefsOwner.current().typography
        return wifiStandardObservation.seed(
            flow, contract.filteredValue(flow), WifiStandardNativeStyle.read(root, selection), selection,
        )
    }

    @Suppress("TooGenericExceptionCaught")
    private fun installMobile(
        module: XposedModule,
        classLoader: ClassLoader,
        sinks: Sinks,
        diagnostics: Diagnostics,
    ): BranchInstallResult {
        val created = mutableListOf<HookHandle>()
        val active = AtomicBoolean(false)

        return try {
            val hooks = resolveMobileHooks(classLoader)
            created +=
                atStage("mobile.hook.bind") {
                    module
                        .hook(hooks.mobileBindMethod)
                        .setId(MOBILE_BIND_HOOK_ID)
                        .intercept(
                            mobileBindHooker(
                                active = active,
                                subscriptionIdMethod = hooks.subscriptionIdMethod,
                                classLoader = classLoader,
                                sinks = sinks,
                                diagnostics = diagnostics,
                            ),
                        )
                }
            created +=
                atStage("mobile.hook.signalEmit") {
                    module
                        .hook(hooks.emitter.emitMethod)
                        .setId(MOBILE_SIGNAL_HOOK_ID)
                        .intercept(
                            mobileSignalHooker(
                                active = active,
                                emitterHooks = hooks.emitter,
                                sinks = sinks,
                                diagnostics = diagnostics,
                            ),
                        )
                }

            installMobileActivity(module, classLoader, active, sinks, diagnostics, created)

            active.set(true)
            BranchInstallResult(
                handles = created.toList(),
                ready = true,
                failure = null,
            )
        } catch (error: InstallStageException) {
            active.set(false)
            failedBranch("mobile", error, created)
        }
    }

    private fun installMobileActivity(
        module: XposedModule,
        classLoader: ClassLoader,
        active: AtomicBoolean,
        sinks: Sinks,
        diagnostics: Diagnostics,
        created: MutableList<HookHandle>,
    ) {
        // The exact OEM binder reads isVisible().value.first via this
        // binding. The child visibility is written by getInOutVisible()
        // independently of getInOutResId(); neither uses View.isShown.
        val nativeBindingField = atStage("mobile.resolve.visibilityBinding") {
            Class.forName(MODERN_STATUS_BAR_VIEW_CLASS_NAME, false, classLoader)
                .getField("binding").apply { isAccessible = true }
        }
        val nativeShouldVisibleMethod = atStage("mobile.resolve.shouldIconBeVisible") {
            Class.forName(MODERN_STATUS_BAR_VIEW_BINDING_CLASS_NAME, false, classLoader)
                .getMethod("getShouldIconBeVisible").apply {
                    check(returnType == Boolean::class.javaPrimitiveType) {
                        "mobile-native-visibility-return-type-mismatch"
                    }
                    isAccessible = true
                }
        }
        val visibility = MobileVisibilityContract(nativeBindingField, nativeShouldVisibleMethod)
        // Both native activity collectors are required for the verified OS4
        // replacement. If either cannot be hooked, roll back the mobile
        // branch rather than announcing an incomplete native state owner.
        created += atStage("mobile.hook.activityResource") {
            val collector = Class.forName(MOBILE_ACTIVITY_COLLECTOR_CLASS_NAME, false, classLoader)
            val activityField = collector.getDeclaredField("\$leftInOut").apply { isAccessible = true }
            val method = collector.getDeclaredMethod(COROUTINE_RESUME_METHOD, Any::class.java)
            module.hook(method)
                .setId(MOBILE_ACTIVITY_HOOK_ID)
                .intercept(
                    mobileActivityResourceHooker(
                        active = active,
                        activityField = activityField,
                        visibility = visibility,
                        sinks = sinks,
                        diagnostics = diagnostics,
                    ),
                )
        }

        // The native visibility collector is independent of getInOutResId().
        // Observe its already-applied View state; do not collect a second Flow.
        created += atStage("mobile.hook.activityVisibility") {
            val collector = Class.forName(
                MOBILE_ACTIVITY_VISIBILITY_COLLECTOR_CLASS_NAME, false, classLoader,
            )
            val imageField = collector.getDeclaredField("\$satellite").apply { isAccessible = true }
            val classIdField = collector.getDeclaredField(COLLECTOR_CLASS_ID_FIELD_NAME).apply { isAccessible = true }
            val emitter = EmitterHooks(
                resolveEmitterMethod(collector, MOBILE_SIGNAL_EMIT_METHOD_NAME), imageField, classIdField,
            )
            module.hook(emitter.emitMethod)
                .setId(MOBILE_ACTIVITY_VISIBILITY_HOOK_ID)
                .intercept(
                    mobileActivityVisibilityHooker(
                        active = active,
                        emitter = emitter,
                        visibility = visibility,
                        sinks = sinks,
                        diagnostics = diagnostics,
                    ),
                )
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun wifiActivityHooker(
        active: AtomicBoolean,
        activityField: Field,
        sinks: Sinks,
        diagnostics: Diagnostics,
    ): Hooker {
        val onWifiActivity = sinks.onWifiActivity
        val (onRuntimeFailure, onEvent, isDetailedDiagnosticsEnabled) = diagnostics
        return Hooker { chain ->
            val result = chain.proceed()
            if (active.get()) {
                val image = optionalNativeRead { activityField.get(chain.thisObject) as? ImageView }
                if (image != null && findWifiBinding(image)) {
                    try {
                        val visible = image.visibility == View.VISIBLE &&
                            image.drawable != null
                        val taggedResId = (image.tag as? Number)?.toInt()
                            ?.takeIf { it > 0 && visible }
                        // Capture the native witness before Guiyuan's
                        // update may change presentation or masking.
                        val nativeWitness =
                            if (onEvent != null && isDetailedDiagnosticsEnabled()) {
                                optionalNativeRead { NetworkNativeEvidence.nativeActivityObservation(image, result) }
                            } else null
                        onWifiActivity(taggedResId)
                        nativeWitness?.let { witness ->
                            optionalNativeRead {
                                onEvent?.invoke(
                                    "networkPipeline wifi activityEvent " +
                                        "phase=afterNativeProceed/beforeModuleCommit " +
                                        "appliedResId=" + (taggedResId ?: 0) +
                                        " " + witness,
                                )
                            }
                        }
                    } catch (error: Throwable) {
                        callbackFailed("wifi-activity", error, onRuntimeFailure)
                    }
                }
            }
            result
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun mobileActivityResourceHooker(
        active: AtomicBoolean,
        activityField: Field,
        visibility: MobileVisibilityContract,
        sinks: Sinks,
        diagnostics: Diagnostics,
    ): Hooker {
        val onMobileActivityResource = sinks.onMobileActivityResource
        val (onRuntimeFailure, onEvent, isDetailedDiagnosticsEnabled) = diagnostics
        return Hooker { chain ->
            val result = chain.proceed()
            if (active.get()) {
                val image = optionalNativeRead { activityField.get(chain.thisObject) as? ImageView }
                val binding = image?.let(::findNativeHomeMobileBinding)
                if (image != null && binding != null) {
                    try {
                        val taggedResId = nativeMobileActivityResourceId(image)
                        val nativeWitness =
                            if (onEvent != null && isDetailedDiagnosticsEnabled()) {
                                optionalNativeRead { NetworkNativeEvidence.nativeActivityObservation(image, result) }
                            } else null
                        val rootVisible = visibility.read(binding.root)
                        // A hidden Home scene or CombinedStatus's native
                        // visual mask can make isShown=false even when
                        // the OEM binding and child both allow the icon.
                        // Read the same native root semantic and child
                        // visibility that the binder itself consumes.
                        val effectiveVisible = nativeMobileActivityShown(
                            rootVisible = rootVisible,
                            childVisible = image.visibility == View.VISIBLE,
                        )
                        if (effectiveVisible != null) {
                            onMobileActivityResource(
                                binding.subscriptionId, taggedResId, effectiveVisible,
                            )
                        } else {
                            callbackFailed(
                                "mobile-activity-native-binding",
                                IllegalStateException("native-home-mobile-binding-unavailable"),
                                onRuntimeFailure,
                            )
                        }
                        nativeWitness?.let { witness ->
                            optionalNativeRead {
                                onEvent?.invoke(
                                    "networkPipeline mobile activityEvent " +
                                        "phase=afterNativeProceed/beforeModuleCommit " +
                                        SUB_ID_LOG_FIELD + binding.subscriptionId +
                                        " appliedResId=" + (taggedResId ?: 0) +
                                        " nativeRootVisible=" + (rootVisible ?: UNKNOWN_LOG_VALUE) +
                                        " " + witness,
                                )
                            }
                        }
                    } catch (error: Throwable) {
                        callbackFailed("mobile-activity", error, onRuntimeFailure)
                    }
                }
            }
            result
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun mobileActivityVisibilityHooker(
        active: AtomicBoolean,
        emitter: EmitterHooks,
        visibility: MobileVisibilityContract,
        sinks: Sinks,
        diagnostics: Diagnostics,
    ): Hooker {
        val onMobileActivityVisibility = sinks.onMobileActivityVisibility
        val (onRuntimeFailure, onEvent, isDetailedDiagnosticsEnabled) = diagnostics
        return Hooker { chain ->
            val result = chain.proceed()
            if (
                active.get() &&
                optionalNativeRead { emitter.classIdField.getInt(chain.thisObject) } ==
                MOBILE_ACTIVITY_VISIBILITY_CLASS_ID
            ) {
                // The OEM has already applied the Flow's Pair to its
                // View. Read its authoritative Home binding and child
                // visibility instead of casting a host Kotlin Pair
                // through the module's ClassLoader.
                val image = optionalNativeRead { emitter.imageField.get(chain.thisObject) as? ImageView }
                val binding = image?.let(::findNativeHomeMobileBinding)
                val rootVisible = binding?.let { owner ->
                    visibility.read(owner.root)
                }
                val childVisible = image?.visibility == View.VISIBLE
                val effectiveVisible = nativeMobileActivityShown(
                    rootVisible = rootVisible,
                    childVisible = childVisible,
                )
                if (binding != null && effectiveVisible != null) {
                    try {
                        // The native visibility collector can fire without
                        // another resource emission. A drawable is required
                        // to draw, but not to remember native visibility.
                        onMobileActivityVisibility(
                            binding.subscriptionId, effectiveVisible,
                        )
                    } catch (error: Throwable) {
                        callbackFailed("mobile-activity-visibility", error, onRuntimeFailure)
                    }
                }
                if (onEvent != null && isDetailedDiagnosticsEnabled()) {
                    val taggedResId = image?.let(::nativeMobileActivityResourceId)
                    optionalNativeRead {
                        onEvent.invoke(
                            "networkPipeline mobile activityVisibility " +
                                SUB_ID_LOG_FIELD + (binding?.subscriptionId ?: UNKNOWN_LOG_VALUE) +
                                " rootVisible=" + (rootVisible ?: UNKNOWN_LOG_VALUE) +
                                " childVisible=" + childVisible +
                                " effectiveVisible=" + (effectiveVisible ?: UNKNOWN_LOG_VALUE) +
                                " appliedResId=" + (taggedResId ?: 0) +
                                " accepted=" + (binding != null && effectiveVisible != null),
                        )
                    }
                }
            }
            result
        }
    }

    // Both activity collectors read the same verified native root contract after proceed.
    private class MobileVisibilityContract(
        private val bindingField: Field,
        private val visibilityMethod: Method,
    ) {
        fun read(root: ViewGroup): Boolean? =
            optionalNativeRead {
                bindingField.get(root)?.let { binding ->
                    visibilityMethod.invoke(binding) as? Boolean
                }
            }
    }

    private fun nativeMobileActivityResourceId(image: ImageView): Int? =
        (image.tag as? Number)?.toInt()?.takeIf { id ->
            id > 0 && image.drawable != null
        }

    @Synchronized
    fun resetEventState() {
        lastWifiEvents.clear()
        lastWifiTaggedResources.clear()
        lastMobileEvents.clear()
        nativeMobileSubIdMethod = null
        wifiSeedContract = null
        wifiStandardContract = null
        wifiStandardObservation = WifiStandardObservation()
    }

    // Keep verified bindings across transient detach; presentation still requires attachment.
    @Synchronized
    fun exportHotReloadBindings(): Array<Any?> {
        val wifi = ArrayList<Any>(wifiRoots.size)
        wifiRoots.forEach { (root, binding) ->
            val flow = wifiStandardContract?.homeFlow(binding.viewModel)
            wifi.add(arrayOf(root, binding.viewModel, flow, wifiStandardObservation.transferableRaw(flow)))
        }

        val mobile = ArrayList<Any>(mobileRoots.size)
        mobileRoots.forEach { (root, binding) ->
            if (binding.subscriptionId != null) {
                mobile.add(arrayOf(root, binding.subscriptionId))
            }
        }

        return arrayOf(wifi, mobile)
    }

    @Synchronized
    fun restoreHotReloadBindings(raw: Any?): BindingRestoreResult {
        // A new hook can bind a reused root before the old generation hands it over.
        val newWifi = wifiRoots.toMap()
        // A newer invalid binding must also override an older transferred SIM.
        val newMobile = mobileRoots.toMap()
        wifiRoots.clear()
        mobileRoots.clear()
        lastWifiEvents.clear()
        lastWifiTaggedResources.clear()
        lastMobileEvents.clear()
        nativeMobileSubIdMethod = null

        val payload = raw as? Array<*>
        val wifi = payload?.getOrNull(0) as? List<*>
        for (value in wifi.orEmpty()) {
            val pair = value as? Array<*>
            val root =
                (pair?.getOrNull(0) as? ViewGroup)
                    ?: (value as? ViewGroup)
                    ?: continue
            val viewModel =
                pair
                    ?.getOrNull(1)
                    ?.takeIf { candidate ->
                        candidate.javaClass.name == HOME_WIFI_VIEW_MODEL_CLASS_NAME
                    }
            wifiRoots[root] = WifiBinding(viewModel)
        }

        val mobile = payload?.getOrNull(1) as? List<*>
        for (value in mobile.orEmpty()) {
            val pair = value as? Array<*> ?: continue
            val root = pair.getOrNull(0) as? ViewGroup ?: continue
            val subscriptionId = (pair.getOrNull(1) as? Number)?.toInt() ?: continue
            if (subscriptionId >= 0) {
                mobileRoots[root] = MobileBinding(subscriptionId)
            }
        }

        wifiRoots.putAll(newWifi)
        mobileRoots.putAll(newMobile)
        // Revalidate against the selected current native Home flow; a replaced binding
        // or a new observation from this generation must not inherit an old receipt.
        val contract = wifiStandardContract
        val home = currentHomeWifiBinding()
        val flow = home?.let { contract?.homeFlow(it.second) }
        if (flow != null && home != null && StatusStateStore.snapshot().wifi != StatusStateStore.WifiState.Hidden) {
            val receipt = wifi.orEmpty().mapNotNull { it as? Array<*> }.singleOrNull {
                it.getOrNull(0) === home.first && it.getOrNull(1) === home.second && it.getOrNull(2) === flow
            }
            wifiStandardObservation.restoreRaw(
                flow, WifiStandardState.nativeValue(receipt?.getOrNull(3)), contract?.filteredValue(flow),
            )
        }
        val (wifiCount, mobileCount) = hotReloadBindingCounts()
        return BindingRestoreResult(
            wifiRoots = wifiCount,
            mobileRoots = mobileCount,
        )
    }

    @Synchronized
    fun hotReloadBindingCounts(): Pair<Int, Int> =
        wifiRoots.count { (root, binding) ->
            root.isAttachedToWindow &&
                binding.viewModel?.javaClass?.name == HOME_WIFI_VIEW_MODEL_CLASS_NAME
        } to
            mobileRoots.count { (root, binding) ->
                root.isAttachedToWindow && binding.subscriptionId != null }

    @Synchronized
    fun mobilePresentationBindings(): List<MobilePresentationBinding> {
        val homeGroup = currentNativeHomeMobileGroup() ?: return emptyList()
        return buildList {
            for (index in 0 until homeGroup.childCount) {
                val root = homeGroup.getChildAt(index) as? ViewGroup ?: continue
                val id = resolvedHomeMobileSubscription(root, homeGroup) ?: continue
                add(MobilePresentationBinding(root, id))
            }
        }
    }

    @Synchronized
    fun bindingTopologyLines(): List<String> =
        buildList {
            wifiRoots.keys.forEach { root ->
                add(
                    "nativeSlot binding=wifi " + NetworkNativeEvidence.rootIdentity(root) +
                        NetworkNativeEvidence.parentLayoutToken(root),
                )
            }
            mobileRoots.forEach { (root, binding) ->
                binding.subscriptionId?.let { subscriptionId ->
                    add(
                        "nativeSlot binding=mobile subId=" + subscriptionId +
                            " " + NetworkNativeEvidence.rootIdentity(root) +
                            NetworkNativeEvidence.parentLayoutToken(root),
                    )
                }
            }
        }

    private fun installFailure(
        component: String,
        error: InstallStageException,
    ): InstallFailure {
        val cause = error.cause ?: error
        return InstallFailure(
            component = component,
            stage = error.stage,
            errorType = cause.javaClass.name,
            reason = cause.message ?: cause.javaClass.simpleName,
        )
    }

    // Unhook may fail inside framework code; retain the handle for lifecycle cleanup.
    @Suppress("TooGenericExceptionCaught")
    private fun failedBranch(
        component: String,
        error: InstallStageException,
        handles: List<HookHandle>,
    ): BranchInstallResult {
        val remaining = handles.filter { it.unhookFailed() }
        val failure = installFailure(component, error)
        return BranchInstallResult(
            handles = remaining,
            ready = false,
            failure =
                if (remaining.isEmpty()) {
                    failure
                } else {
                    failure.copy(reason = failure.reason + "-hook-cleanup-failed")
                },
        )
    }

    fun matches(handle: HookHandle): Boolean = handle.id in hookIds

    // Hook failures can be arbitrary Throwables; fatal causes are rethrown.
    // Only the unfinished native bind may restore its previous receipt.
    private fun <T : Any> rollbackPendingBinding(
        bindings: WeakHashMap<ViewGroup, T>,
        root: ViewGroup?,
        pending: T?,
        previous: T?,
    ) {
        if (root == null || pending == null) return
        synchronized(this) {
            if (bindings[root] === pending) {
                if (previous == null) bindings.remove(root)
                else bindings[root] = previous
            }
        }
    }

    /** Seed from the existing native binding before its collector can emit. */
    private fun deliverWifiSeedBeforeNativeBind(
        root: ViewGroup,
        viewModel: Any?,
        seedContract: WifiSeedContract,
        sinks: Sinks,
        diagnostics: Diagnostics,
    ) {
        val diagnosticEvent = diagnostics.onEvent?.takeIf { diagnostics.isDetailedDiagnosticsEnabled() }
        optionalNativeRead {
            diagnosticEvent?.invoke(
                "networkPipeline wifi bound " +
                    "stage=beforeProceed " +
                    NetworkNativeEvidence.rootIdentity(root) +
                    " vm=" + viewModel?.javaClass?.simpleName +
                    NetworkNativeEvidence.parentLayoutToken(root),
            )
        }
        readWifiSeed(
            root = root,
            viewModel = requireNotNull(viewModel),
            contract = seedContract,
            source = "bind",
            onEvent = diagnosticEvent,
        )?.let(sinks.onWifiState)
    }

    @Suppress("TooGenericExceptionCaught")
    private fun wifiBindHooker(
        active: AtomicBoolean,
        seedContract: WifiSeedContract,
        sinks: Sinks,
        diagnostics: Diagnostics,
    ): Hooker = Hooker { chain ->
        if (!active.get()) return@Hooker chain.proceed()
        val onRuntimeFailure = diagnostics.onRuntimeFailure
        val root: ViewGroup?
        val viewModel: Any?
        try {
            root = chain.getArg(0) as? ViewGroup
            viewModel = chain.getArg(1)
        } catch (error: Throwable) {
            rethrowFatal(error)
            val result = chain.proceed()
            callbackFailed("wifi-bind-args", error, onRuntimeFailure)
            return@Hooker result
        }

        val boundRoot =
            root?.takeIf { viewModel?.javaClass?.name == HOME_WIFI_VIEW_MODEL_CLASS_NAME }
        // Native bind may emit the icon before returning.
        val pending = boundRoot?.let { WifiBinding(viewModel) }
        val previous =
            if (boundRoot != null && pending != null) {
                synchronized(this) { wifiRoots.put(boundRoot, pending) }
            } else null
        var seedFailure: Throwable? = null
        if (boundRoot != null && previous?.viewModel !== viewModel) {
            try {
                deliverWifiSeedBeforeNativeBind(boundRoot, viewModel, seedContract, sinks, diagnostics)
            } catch (error: Throwable) {
                rethrowFatal(error)
                seedFailure = error
            }
        }

        val result =
            try {
                chain.proceed()
            } catch (error: Throwable) {
                rollbackPendingBinding(wifiRoots, boundRoot, pending, previous)
                throw error
            }
        seedFailure?.let { error ->
            callbackFailed("wifi-bind", error, onRuntimeFailure)
        }
        if (boundRoot != null && previous?.viewModel !== viewModel) {
            // This is the successful native Home bind, before layout is guaranteed.
            // Do not wait for a second reflective recovery of its binding.
            optionalNativeRead {
                val current = currentHomeWifiBinding()
                if (current == null && SysUiHostRegistry.current() == null) {
                    seedWifiStandard(boundRoot, requireNotNull(viewModel))?.let(sinks.onWifiStandard)
                } else if (current?.first === boundRoot) {
                    seedWifiStandard(boundRoot, requireNotNull(viewModel))?.let(sinks.onWifiStandard)
                }
            }
        }
        result
    }

    // SystemUI keeps its binding on the native View even when bind() is not replayed.
    private fun nativeWifiViewModel(root: ViewGroup): Any? =
        optionalNativeRead {
            val parentClass = root.javaClass.superclass
            if (parentClass.name == MODERN_STATUS_BAR_VIEW_CLASS_NAME) {
                parentClass.getDeclaredField("binding")
                    .apply { isAccessible = true }
                    .get(root)
                    ?.takeIf { it.javaClass.name == WIFI_VIEW_BINDING_CLASS_NAME }
                    ?.let { binding ->
                        binding.javaClass.getDeclaredField("\$viewModel")
                            .apply { isAccessible = true }
                            .get(binding)
                            ?.takeIf { it.javaClass.name == HOME_WIFI_VIEW_MODEL_CLASS_NAME }
                    }
            } else {
                null
            }
        }

    @Synchronized
    private fun currentHomeWifiBinding(): Pair<ViewGroup, Any>? {
        nativeHomeWifiBinding()?.let { return it }
        val host = SysUiHostRegistry.current() as? ViewGroup ?: return null
        // The Home binder is also retained across native slot reparenting during reload.
        // Accept only a unique attached Home receipt in the live host window.
        val token = host.windowToken ?: return null
        val candidates = wifiRoots.entries.mapNotNull { (root, receipt) ->
            receipt.viewModel?.takeIf {
                root.isAttachedToWindow && root.windowToken === token &&
                    it.javaClass.name == HOME_WIFI_VIEW_MODEL_CLASS_NAME
            }?.let { root to it }
        }
        return candidates.filter { isDescendantOf(it.first, host) }.singleOrNull()
            ?: candidates.singleOrNull()
    }

    @Synchronized
    private fun nativeHomeWifiBinding(): Pair<ViewGroup, Any>? {
        val host = SysUiHostRegistry.current() ?: return null
        val icons = NativeParticipantAccess.groupFor(host) ?: return null
        val battery = icons.parent as? ViewGroup ?: return null
        if (
            icons.javaClass.name != NATIVE_HOME_ICON_GROUP_CLASS_NAME ||
            battery.javaClass.name != "com.android.systemui.statusbar.views.MiuiStatusBatteryContainer" ||
            battery.parent !== host ||
            icons.childCount > 64
        ) return null

        var wifi: ViewGroup? = null
        for (index in 0 until icons.childCount) {
            val root = icons.getChildAt(index) as? ViewGroup ?: continue
            if (
                root.javaClass.name != HOME_WIFI_VIEW_CLASS_NAME ||
                NativeStatusSlots.resourceEntryName(root) != "wifi_combo" ||
                !root.isAttachedToWindow
            ) continue
            if (wifi != null) return null
            wifi = root
        }
        val root = wifi ?: return null
        val viewModel = wifiRoots[root]?.viewModel?.takeIf { it.javaClass.name == HOME_WIFI_VIEW_MODEL_CLASS_NAME }
            ?: nativeWifiViewModel(root) ?: return null
        return root to viewModel
    }

    @Synchronized
    fun seedRestoredWifiState(
        onEvent: ((String) -> Unit)?,
    ): StatusStateStore.WifiState? {
        val contract = wifiSeedContract ?: return null
        val binding = currentHomeWifiBinding() ?: run {
                reportSeed(onEvent,
                    WIFI_SEED_LOG_PREFIX + "hotReloadRestore " +
                        "state=unavailable reason=view-model-not-transferred",
                )
                return null
            }

        wifiRoots[binding.first] = WifiBinding(binding.second)
        return readWifiSeed(
            root = binding.first,
            viewModel = binding.second,
            contract = contract,
            source = "hotReloadRestore",
            onEvent = onEvent,
        )
    }

    private fun readWifiSeed(
        root: View,
        viewModel: Any,
        contract: WifiSeedContract,
        source: String,
        onEvent: ((String) -> Unit)?,
    ): StatusStateStore.WifiState? {
        val getter =
            contract.wifiIconGetter
                ?: run {
                    reportUnavailableWifiSeed(onEvent, source, "getWifiIcon-missing")
                    return null
                }

        val flow =
            runCatching {
                getter.invoke(viewModel)
            }.getOrElse { error ->
                rethrowFatal(error)
                reportUnavailableWifiSeed(onEvent, source, "wifiIcon-read-" + error.javaClass.simpleName)
                return null
            } ?: run {
                reportUnavailableWifiSeed(onEvent, source, "wifiIcon-null")
                return null
            }

        val valueGetter =
            optionalNativeRead {
                flow.javaClass.methods
                    .firstOrNull { method ->
                        method.name == "getValue" &&
                            method.parameterCount == 0
                    }
                    ?.apply { isAccessible = true }
            } ?: run {
                    reportUnavailableWifiSeed(onEvent, source, "stateFlow-value-missing flow=" + flow.javaClass.name)
                    return null
                }

        val value =
            runCatching {
                valueGetter.invoke(flow)
            }.getOrElse { error ->
                rethrowFatal(error)
                reportUnavailableWifiSeed(onEvent, source, "stateFlow-value-" + error.javaClass.simpleName)
                return null
            }

        val semantic =
            decodeWifiSemantic(
                value = value,
                sourceView = root,
                wifiVisibleIconField = contract.wifiVisibleIconField,
                iconResourceIdAccessor = contract.iconResourceIdAccessor,
            )

        reportSeed(onEvent,
            WIFI_SEED_LOG_PREFIX + source +
                " state=" + (if (semantic.state != null) "ready" else "unavailable") +
                " getter=" + getter.name +
                " flow=" + flow.javaClass.simpleName +
                " valueType=" + semantic.valueType +
                " modelResId=" + (semantic.resourceId ?: 0) +
                " modelResource=" + (semantic.resourceName ?: "n/a") +
                " resourceAccessor=" + contract.iconResourceIdAccessor.description,
        )
        return semantic.state
    }

    private fun reportUnavailableWifiSeed(
        onEvent: ((String) -> Unit)?,
        source: String,
        reason: String,
    ) {
        reportSeed(onEvent, WIFI_SEED_LOG_PREFIX + source + " state=unavailable reason=" + reason)
    }

    private fun reportSeed(onEvent: ((String) -> Unit)?, message: String) {
        SysUiPresentationRuntime.emitPassiveDiagnostic { onEvent?.invoke(message) }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun wifiIconHooker(
        active: AtomicBoolean,
        emitterHooks: EmitterHooks,
        seedContract: WifiSeedContract,
        sinks: Sinks,
        diagnostics: Diagnostics,
    ): Hooker = Hooker { chain ->
        if (!active.get()) return@Hooker chain.proceed()
        val wifiVisibleIconField = seedContract.wifiVisibleIconField
        val iconResourceIdAccessor = seedContract.iconResourceIdAccessor
        val onRuntimeFailure = diagnostics.onRuntimeFailure
        val value =
            try {
                chain.getArg(0)
            } catch (error: Throwable) {
                rethrowFatal(error)
                val result = chain.proceed()
                callbackFailed("wifi-icon-args", error, onRuntimeFailure)
                return@Hooker result
            }
        val emitter =
            try {
                chain.thisObject
            } catch (error: Throwable) {
                rethrowFatal(error)
                val result = chain.proceed()
                callbackFailed("wifi-icon-receiver", error, onRuntimeFailure)
                return@Hooker result
            }
        val classId =
            optionalNativeRead {
                emitterHooks.classIdField.getInt(emitter)
            } ?: -1

        if (classId != WIFI_ICON_COLLECTOR_CLASS_ID) {
            return@Hooker chain.proceed()
        }

        val image =
            optionalNativeRead {
                emitterHooks.imageField.get(emitter) as? ImageView
            }
        val semantic =
            image
                ?.takeIf(::findWifiBinding)
                ?.let { boundImage ->
                    decodeWifiSemantic(
                        value = value,
                        sourceView = boundImage,
                        wifiVisibleIconField = wifiVisibleIconField,
                        iconResourceIdAccessor = iconResourceIdAccessor,
                    )
                }

        val result = chain.proceed()

        publishAppliedWifiIcon(image, semantic, classId, sinks, diagnostics)
        result
    }

    /** Diagnostic-only values; never a second semantic event or native writer. */
    private class WifiAppliedDiagnostic(
        val classId: Int,
        val semantic: WifiSemanticValue,
        val effective: WifiSemanticValue,
        val native: WifiAppliedNativeTag,
    )

    private class WifiAppliedNativeTag(
        val taggedResId: Int?,
        val taggedResource: String?,
        val hotspotAppliedFallback: Boolean,
    )

    /** Formatting stays within the original optional-native-read diagnostic boundary. */
    private fun appliedWifiEventMessage(image: ImageView, receipt: WifiAppliedDiagnostic): String =
        "networkPipeline wifi iconEvent " +
        "phase=semanticBeforeProceed/viewAfterProceed " +
        "viewId=" + NativeStatusIdentity.resourceId(image) +
        " classId=" + receipt.classId +
        " valueType=" + receipt.semantic.valueType +
        " effectiveType=" + receipt.effective.valueType +
        " modelResId=" + (receipt.semantic.resourceId ?: 0) +
        " modelResource=" + (receipt.semantic.resourceName ?: "n/a") +
        " taggedResId=" + (receipt.native.taggedResId ?: 0) +
        " taggedResource=" + (receipt.native.taggedResource ?: "n/a") +
        " appliedFallback=" +
        if (receipt.native.hotspotAppliedFallback) {
            "hotspot-tag-change"
        } else {
            "none"
        } +
        " visibility=" + NativeStatusIdentity.visibilityName(image.visibility) +
        " presentation=" + NetworkNativeEvidence.wifiPresentationToken(image)

    @Suppress("TooGenericExceptionCaught")
    private fun publishAppliedWifiIcon(
        image: ImageView?,
        semantic: WifiSemanticValue?,
        classId: Int,
        sinks: Sinks,
        diagnostics: Diagnostics,
    ) {
        // Missing native evidence has no applied delivery/cache transaction.
        if (image == null || semantic == null) return
        val (onRuntimeFailure, onEvent, isDetailedDiagnosticsEnabled) = diagnostics
        var deliveredKey: String? = null
        try {
            val taggedResId =
                (image.tag as? Number)
                    ?.toInt()
                    ?.takeIf { it != 0 }
            val taggedResource =
                taggedResId?.let { id -> NetworkNativeEvidence.resourceName(image, id) }
            val previousTaggedResId =
                synchronized(this) {
                    lastWifiTaggedResources.put(image, taggedResId)
                }
            val hotspotAppliedFallback =
                shouldUseAppliedHotspotFallback(
                    semanticState = semantic.state,
                    taggedResId = taggedResId,
                    previousTaggedResId = previousTaggedResId,
                    taggedResource = taggedResource,
                )
            val effective =
                effectiveAppliedWifiSemantic(semantic, taggedResId, taggedResource, hotspotAppliedFallback)
            val eventKey =
                effective.valueType + ":" +
                    (effective.resourceId?.toString() ?: "none")
            val changed =
                synchronized(this) {
                    lastWifiEvents.put(image, eventKey) != eventKey
                }

            if (changed) {
                deliveredKey = eventKey
                deliverWifiSemantic(effective.state, sinks)
                if (onEvent != null && isDetailedDiagnosticsEnabled()) {
                    optionalNativeRead {
                        onEvent(
                            appliedWifiEventMessage(
                                image,
                                WifiAppliedDiagnostic(
                                    classId, semantic, effective,
                                    WifiAppliedNativeTag(taggedResId, taggedResource, hotspotAppliedFallback),
                                ),
                            ),
                        )
                    }
                }
            }
        } catch (error: Throwable) {
            callbackFailed("wifi-icon", error, onRuntimeFailure)
            synchronized(this) {
                if (lastWifiEvents[image] === deliveredKey) {
                    // Both caches describe this one applied icon delivery.
                    lastWifiEvents.remove(image)
                    lastWifiTaggedResources.remove(image)
                }
            }
        }
    }

    private fun deliverWifiSemantic(state: StatusStateStore.WifiState?, sinks: Sinks) {
        if (state == null) return
        if (state == StatusStateStore.WifiState.Hidden) wifiStandardObservation.clearRaw()
        sinks.onWifiState(state)
        if (state is StatusStateStore.WifiState.Visible) {
            optionalNativeRead { seedRestoredWifiStandard()?.let(sinks.onWifiStandard) }
        }
    }

    internal fun shouldUseAppliedHotspotFallback(
        semanticState: StatusStateStore.WifiState?,
        taggedResId: Int?,
        previousTaggedResId: Int?,
        taggedResource: String?,
    ): Boolean =
        semanticState == StatusStateStore.WifiState.Hidden &&
            taggedResId != null &&
            taggedResId != previousTaggedResId &&
            SysUiSignalParser.isHotspotWifiResource(taggedResource)

    /** A single native bind owns a reversible cached-subscription receipt. */
    private class MobileBindReceipt(
        val boundRoot: ViewGroup?,
        val locationViewModel: Any?,
        val iconViewModel: Any?,
    ) {
        var pending: MobileBinding? = null
        var previous: MobileBinding? = null
        var bindingChanged = false
        var bindingLog: String? = null
    }

    /** Record the selected SIM before native bind emits, without owning its ViewModel. */
    private fun prepareMobileBindingBeforeProceed(
        receipt: MobileBindReceipt,
        subscriptionIdMethod: Method,
        diagnostics: Diagnostics,
    ) {
        val nativeRoot = receipt.boundRoot ?: return
        val locationViewModel = receipt.locationViewModel
        val iconViewModel = receipt.iconViewModel
        val subscriptionId = optionalNativeRead {
            (subscriptionIdMethod.invoke(locationViewModel) as Number).toInt()
        } ?: -1
        val nextId = subscriptionId.takeIf { it >= 0 }
        // An invalid ID must mask older binds, including across Hot Reload.
        val candidate = MobileBinding(nextId)
        receipt.pending = candidate
        receipt.previous = synchronized(this) { mobileRoots.put(nativeRoot, candidate) }
        receipt.bindingChanged = receipt.previous?.subscriptionId != nextId
        if (receipt.bindingChanged && diagnostics.onEvent != null && diagnostics.isDetailedDiagnosticsEnabled()) {
            receipt.bindingLog = optionalNativeRead {
                "networkPipeline mobile bound " +
                    "stage=beforeProceed " +
                    NetworkNativeEvidence.rootIdentity(nativeRoot) +
                    " locationVm=" + locationViewModel?.javaClass?.simpleName +
                    " subId=" + subscriptionId +
                    " iconVm=" + (iconViewModel?.javaClass?.simpleName ?: "none") +
                    NetworkNativeEvidence.parentLayoutToken(nativeRoot)
            }
        }
    }

    /** A native bind may replace children without changing its subscription identity. */
    @Suppress("TooGenericExceptionCaught")
    private fun notifyMobilePresentationAfterBind(
        boundRoot: ViewGroup?,
        onPresentationChanged: (() -> Unit)?,
        priorFailure: Throwable?,
    ): Throwable? {
        if (boundRoot == null) return priorFailure
        return try {
            onPresentationChanged?.invoke()
            priorFailure
        } catch (error: Throwable) {
            rethrowFatal(error)
            priorFailure ?: error
        }
    }

    // Recoverable OEM argument-read failures proceed natively; VM fatals rethrow.
    @Suppress("TooGenericExceptionCaught")
    private fun mobileBindHooker(
        active: AtomicBoolean,
        subscriptionIdMethod: Method,
        classLoader: ClassLoader,
        sinks: Sinks,
        diagnostics: Diagnostics,
    ): Hooker = Hooker { chain ->
        if (!active.get()) return@Hooker chain.proceed()
        val onPresentationChanged = sinks.onPresentationChanged
        val onRuntimeFailure = diagnostics.onRuntimeFailure
        val onEvent = diagnostics.onEvent
        val root: ViewGroup?
        val locationViewModel: Any?
        val iconViewModel: Any?
        try {
            root = chain.getArg(0) as? ViewGroup
            locationViewModel = chain.getArg(1)
            iconViewModel = chain.getArg(2)
        } catch (error: Throwable) {
            rethrowFatal(error)
            val result = chain.proceed()
            callbackFailed("mobile-bind-args", error, onRuntimeFailure)
            return@Hooker result
        }
        val boundRoot =
            root?.takeIf {
                locationViewModel?.javaClass?.name == HOME_MOBILE_VIEW_MODEL_CLASS_NAME
            }
        val receipt = MobileBindReceipt(boundRoot, locationViewModel, iconViewModel)
        var callbackError: Throwable? = null
        try {
            prepareMobileBindingBeforeProceed(receipt, subscriptionIdMethod, diagnostics)
        } catch (error: Throwable) {
            rethrowFatal(error)
            callbackError = error
        }

        val result =
            try {
                chain.proceed()
            } catch (error: Throwable) {
                rollbackPendingBinding(mobileRoots, boundRoot, receipt.pending, receipt.previous)
                throw error
            }
        if (receipt.bindingChanged) {
            optionalNativeRead { receipt.bindingLog?.let { onEvent?.invoke(it) } }
        }
        // A native binder can replace a child even if the SIM ID stays the same.
        callbackError = notifyMobilePresentationAfterBind(boundRoot, onPresentationChanged, callbackError)
        callbackError?.let { error ->
            callbackFailed("mobile-bind", error, onRuntimeFailure)
        }
        result
    }

    // Only clear the failed delivery if a newer native emission has not replaced it.
    private fun rollbackPendingMobileEvent(image: ImageView?, pendingKey: String?) {
        if (image == null) return
        synchronized(this) {
            if (lastMobileEvents[image] === pendingKey) {
                lastMobileEvents.remove(image)
            }
        }
    }

    /** A per-emission rollback key and optional diagnostic; never retained across callbacks. */
    private class MobileSignalReceipt(
        val image: ImageView?,
        val classId: Int,
        val value: Any?,
    ) {
        var pendingKey: String? = null
        var eventLog: String? = null
    }

    /** Publish the collector semantic state before SystemUI applies its native image. */
    private fun deliverMobileSignalBeforeProceed(
        receipt: MobileSignalReceipt,
        sinks: Sinks,
        diagnostics: Diagnostics,
    ) {
        val source = receipt.image ?: return
        val classId = receipt.classId
        val value = receipt.value
        val subscriptionId = findMobileSubscription(source) ?: return
        val valueText = when (value) {
            is Number -> value.toLong().toString()
            null -> "null"
            else -> value.javaClass.simpleName
        }
        // A native icon view may be rebound to a different SIM.
        val eventKey = "$subscriptionId:$classId:$valueText"
        val changed = synchronized(this) {
            lastMobileEvents.put(source, eventKey) != eventKey
        }
        if (!changed) return
        receipt.pendingKey = eventKey
        val resourceId = (value as? Number)
            ?.toInt()
            ?.takeIf { it != 0 }
        val resourceName =
            if (classId == 0) resourceId?.let { id -> NetworkNativeEvidence.resourceName(source, id) }
            else null
        when (classId) {
            0 ->
                sinks.onMobileSignal(
                    subscriptionId,
                    SysUiSignalParser.mobile(resourceName),
                )
            1, 2 -> sinks.onPresentationChanged?.invoke()
        }

        if (diagnostics.onEvent != null && diagnostics.isDetailedDiagnosticsEnabled()) {
            receipt.eventLog = optionalNativeRead {
                "networkPipeline mobile iconEvent " +
                    "phase=beforeProceed " +
                    SUB_ID_LOG_FIELD + subscriptionId +
                    " viewId=" + NativeStatusIdentity.resourceId(source) +
                    " classId=" + classId +
                    " value=" + valueText +
                    " resource=" +
                    (resourceName
                        ?: resourceId?.let { id -> NetworkNativeEvidence.resourceName(source, id) }
                        ?: "n/a")
            }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun mobileSignalHooker(
        active: AtomicBoolean,
        emitterHooks: EmitterHooks,
        sinks: Sinks,
        diagnostics: Diagnostics,
    ): Hooker = Hooker { chain ->
        if (!active.get()) return@Hooker chain.proceed()
        val onRuntimeFailure = diagnostics.onRuntimeFailure
        val onEvent = diagnostics.onEvent
        val emitter =
            try {
                chain.thisObject
            } catch (error: Throwable) {
                rethrowFatal(error)
                val result = chain.proceed()
                callbackFailed("mobile-signal-receiver", error, onRuntimeFailure)
                return@Hooker result
            }
        val image = optionalNativeRead {
            emitterHooks.imageField.get(emitter) as? ImageView
        }
        val classId = optionalNativeRead {
            emitterHooks.classIdField.getInt(emitter)
        } ?: -1
        val value =
            try {
                chain.getArg(0)
            } catch (error: Throwable) {
                rethrowFatal(error)
                val result = chain.proceed()
                callbackFailed("mobile-signal-args", error, onRuntimeFailure)
                return@Hooker result
            }

        val receipt = MobileSignalReceipt(image, classId, value)
        var callbackError: Throwable? = null
        try {
            deliverMobileSignalBeforeProceed(receipt, sinks, diagnostics)
        } catch (error: Throwable) {
            rethrowFatal(error)
            callbackError = error
        }

        val result =
            try {
                chain.proceed()
            } catch (error: Throwable) {
                rollbackPendingMobileEvent(image, receipt.pendingKey)
                throw error
            }
        callbackError?.let { error ->
            callbackFailed("mobile-signal", error, onRuntimeFailure)
            rollbackPendingMobileEvent(image, receipt.pendingKey)
        }
        optionalNativeRead { receipt.eventLog?.let { onEvent?.invoke(it) } }
        result
    }

    @Synchronized
    private fun findWifiBinding(view: View): Boolean {
        var current: View? = view
        var nativeRoot: ViewGroup? = null
        while (current != null) {
            val group = current as? ViewGroup
            if (group != null && wifiRoots.containsKey(group)) {
                // A transferred root can carry no VM; the native binding remains its owner.
                val needsNativeRefresh =
                    wifiRoots[group]?.viewModel?.javaClass?.name != HOME_WIFI_VIEW_MODEL_CLASS_NAME
                val nativeViewModel = if (needsNativeRefresh) nativeWifiViewModel(group) else null
                if (nativeViewModel != null) wifiRoots[group] = WifiBinding(nativeViewModel)
                return true
            }
            if (
                group != null &&
                group.javaClass.simpleName == "ModernStatusBarWifiView" &&
                NativeStatusSlots.resourceEntryName(group) == "wifi_combo"
            ) {
                nativeRoot = group
            }
            current = current.parent as? View
        }

        // Existing native collectors may emit after Hot Reload without replaying bind().
        val wifi = nativeRoot ?: return false
        val icons = wifi.parent as? ViewGroup ?: return false
        val battery = icons.parent as? ViewGroup ?: return false
        val nativeHome =
            view.isAttachedToWindow &&
                wifi.isAttachedToWindow &&
                icons.javaClass.name == NATIVE_HOME_ICON_GROUP_CLASS_NAME &&
                battery.javaClass.name == "com.android.systemui.statusbar.views.MiuiStatusBatteryContainer" &&
                battery.parent === SysUiHostRegistry.current()
        if (nativeHome) {
            nativeWifiViewModel(wifi)?.let { wifiRoots[wifi] = WifiBinding(it) }
        }
        return nativeHome
    }

    internal fun nativeMobileActivityShown(
        rootVisible: Boolean?,
        childVisible: Boolean,
    ): Boolean? = rootVisible?.let { it && childVisible }

    @Synchronized
    private fun findMobileSubscription(view: View): Int? =
        findNativeHomeMobileBinding(view)?.subscriptionId

    // Resolve the current native Home owner once for both resource and SIM
    // attribution; never borrow a keyguard, CC or stale Hot Reload root.
    @Synchronized
    private fun findNativeHomeMobileBinding(view: View): MobilePresentationBinding? {
        var current: View? = view
        while (current != null) {
            val root = current as? ViewGroup
            if (root?.javaClass?.name == NATIVE_MOBILE_VIEW_CLASS_NAME) {
                val homeGroup = currentNativeHomeMobileGroup() ?: return null
                val id = resolvedHomeMobileSubscription(root, homeGroup) ?: return null
                return MobilePresentationBinding(root, id)
            }
            // Do not resurrect a stale or non-Home Binder receipt.
            if (root != null && mobileRoots.containsKey(root)) return null
            current = current.parent as? View
        }
        return null
    }

    // An explicit Binder receipt is a consistency witness. Neither a stale
    // receipt nor a failed native read may invent the owner of a Home signal.
    private fun resolvedHomeMobileSubscription(root: ViewGroup, group: ViewGroup): Int? {
        val nativeId = nativeHomeMobileSubscription(root, group)
        val binder = mobileRoots[root]
        return consistentHomeMobileSubscription(
            nativeId = nativeId,
            binderObserved = binder != null,
            binderId = binder?.subscriptionId,
        )
    }

    internal fun consistentHomeMobileSubscription(
        nativeId: Int?,
        binderObserved: Boolean,
        binderId: Int?,
    ): Int? =
        nativeId?.takeIf { id ->
            id >= 0 && (!binderObserved || binderId == id)
        }

    private fun currentNativeHomeMobileGroup(): ViewGroup? {
        val host = SysUiHostRegistry.current() ?: return null
        val group = NativeParticipantAccess.groupFor(host) ?: return null
        return group.takeIf {
            it.javaClass.name == NATIVE_HOME_ICON_GROUP_CLASS_NAME &&
                it.childCount <= 64
        }
    }

    // This is a true view-owner check, not an inference from a SIM index or
    // an image's resource. Keyguard, QS and QS_FAKE roots never qualify.
    internal fun isNativeHomeMobileRootIdentity(
        className: String,
        slot: String?,
        resourceEntry: String?,
        attached: Boolean,
        directHomeChild: Boolean,
    ): Boolean =
        className == NATIVE_MOBILE_VIEW_CLASS_NAME &&
            slot == "mobile" &&
            resourceEntry == "mobile_combo" &&
            attached &&
            directHomeChild

    private fun nativeHomeMobileSubscription(root: ViewGroup, homeGroup: ViewGroup): Int? {
        if (!isNativeHomeMobileRootIdentity(
                className = root.javaClass.name,
                slot = NativeStatusSlots.slotOf(root),
                resourceEntry = NativeStatusSlots.resourceEntryName(root),
                attached = root.isAttachedToWindow,
                directHomeChild = root.parent === homeGroup,
            )
        ) return null
        return optionalNativeRead {
            val getter =
                nativeMobileSubIdMethod
                    ?.takeIf { it.declaringClass.isInstance(root) }
                    ?: root.javaClass.getMethod("getSubId").also { nativeMobileSubIdMethod = it }
            (getter.invoke(root) as? Number)?.toInt()?.takeIf { it >= 0 }
        }
    }

}
