package com.chaners.guiyuan.xposed

import android.app.BroadcastOptions
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.View
import com.chaners.guiyuan.settings.FontSelection
import com.chaners.guiyuan.settings.NativeFontAxis
import com.chaners.guiyuan.xposed.network.WifiStandardNativeStyle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup
import com.chaners.guiyuan.BuildConfig
import com.chaners.guiyuan.settings.FeatureCfg
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.sandbox.SANDBOX_PREFS
import com.chaners.guiyuan.ui.screens.PreviewSimCards
import com.chaners.guiyuan.settings.RUNTIME_REMOTE_PREFS_NAME
import com.chaners.guiyuan.settings.SETTINGS_ENTRY_ICON_KEY
import com.chaners.guiyuan.settings.SETTINGS_ENTRY_KEY
import com.chaners.guiyuan.settings.SettingsEntryIcon
import com.chaners.guiyuan.settings.SettingsEntry
import com.chaners.guiyuan.system.DiagProtocol
import com.chaners.guiyuan.xposed.prefs.DiagPrefsOwner
import com.chaners.guiyuan.xposed.prefs.FeaturePrefsOwner
import com.chaners.guiyuan.xposed.prefs.VisualPrefsOwner
import com.chaners.guiyuan.xposed.network.ConnectivityPolicy
import com.chaners.guiyuan.xposed.network.SysUiConnectivitySource
import com.chaners.guiyuan.xposed.network.NativeStatusObserver
import com.chaners.guiyuan.xposed.network.SysUiDefaultDataSubSource
import com.chaners.guiyuan.xposed.network.SysUiNetworkRuntime
import com.chaners.guiyuan.xposed.network.SysUiNetworkSource
import com.chaners.guiyuan.xposed.network.SignalStrength
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.HotReloadedParam
import io.github.libxposed.api.XposedModuleInterface.HotReloadingParam
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import java.util.concurrent.atomic.AtomicLong

class GyModule : XposedModule() {
    private data class BoundaryHandoff(
        val precommit: Boolean,
        var layoutReady: Boolean = false,
        var visualReady: Boolean = false,
        val visibleAtArm: Boolean = false,
    )

    private sealed interface AodWindow {
        val boundaryPending: Boolean

        data class Running(
            override val boundaryPending: Boolean,
            val homeOwnedAtStart: Boolean,
        ) : AodWindow

        data class Waiting(
            val toLockScreen: Boolean,
            override val boundaryPending: Boolean,
        ) : AodWindow
    }

    // Home native-AOD fallback is one phase; candidate and active never overlap.
    private enum class HomeAodFallback {
        NONE,
        CANDIDATE,
        ACTIVE,
    }

    private var islandSourceInstalled = false
    @Volatile
    private var ccSourceInstalled = false
    private var controlCenterSceneVisible = false
    private var controlCenterSceneEligible = false
    private var controlCenterSourceScene = SourceScene.UNKNOWN
    private var steadyStatusSourceScene = SourceScene.UNKNOWN
    private var stableFamilyScene =
        ScenePolicy.StableKeyguardAodScene.UNKNOWN
    // Non-null only while HyperOS is inside, or still finishing, a full-AOD handoff.
    private var aodWindow: AodWindow? = null
    // Non-null only while Keyguard is taking over the native AOD boundary.
    private var boundaryHandoff: BoundaryHandoff? = null
    private var homeAodFallback = HomeAodFallback.NONE
    // Origin evidence and target prearm have different lifetimes; neither is the fallback phase.
    private var homeAodOriginPending = false
    private var homeAodTargetPrearmPending = false
    private var ccExpansion = 0f
    private var ccProjectionReadyForHandoff = false
    private var ccHomeYieldedToPanel = false
    // onExpansionChanged is intercepted BEFORE SystemUI's native body.
    // The zero handoff must commit AFTER native updates its scene visuals.
    private var ccNativeZeroAwaitingCommit = false
    // Guiyuan presentation readiness is separate from the latest native readiness callback.
    private var keyguardRuntimeReady = false
    private var aodRendererAttached = false
    private var keyguardReadyObserved = false
    // CC can keep this lease while a Keyguard readiness edge is being handed off.
    private var keyguardCcLeaseActive = false
    private var lastBatteryNumberProbeSummary: String? = null
    private var lastMobileTargetProbeSummary: String? = null
    private var ccPeerGeometryStage = -1
    private var ccPeerGeometrySamples = 0
    // Queued old-loader preference work must not regain native ownership after API 102 retirement.
    @Volatile private var retiredForHotReload = false
    private var runtimeSessionId = newRuntimeSessionId()
    private var runtimeSessionBeganElapsedMs = SystemClock.elapsedRealtime()
    private val diagnosticSequence = AtomicLong(0L)
    private val renderTraceSequence = AtomicLong(0L)
    private val failNativeGate = RuntimeFailNativeGate()

    @Volatile
    private var detailedDiagnosticsEnabled = BuildConfig.DEVELOPMENT_PROBES

    private val visualChangeLog = VisualChangeLog(::logVisualChange)

    private val deepDiagnosticsEnabled: Boolean
        get() = BuildConfig.DEEP_DIAGNOSTICS && detailedDiagnosticsEnabled

    private var inSettings = false
    private var settingsHookInstalled = false
    private var reportedFont: Typeface? = null
    private var reportedFontSource: NativePresentationResolver.NetworkTypeSource? = null
    private var reportedFontPath: String? = null
    private var reportedFontCoverage: String? = null
    private var reportedMobileFont: NativeMobileFont? = null
    private var reportedBatteryFont: Typeface? = null
    private var reportedBatteryFontPath: String? = null
    private var reportedFontHost: View? = null
    private var reportedFontConfiguration: Int? = null
    private var reportedFontSelection: FontSelection? = null
    private var fontAxisReported = false
    private var reportedWifiStandard: NativeFontAxis.Report? = null

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        inSettings = param.processName == SETTINGS_PACKAGE
        if (inSettings) return

        measureLifecycleStage("cold.bindDiagnostics") { bindRuntimeDiagnostics() }
        measureLifecycleStage("cold.bindFeatures") { bindFeatureCfg() }
        measureLifecycleStage("cold.bindVisuals") { bindVisualCfg() }
        measureLifecycleStage("cold.sandboxBindRequest") { bindSandbox() }
        logDiagnostic(
            level = Log.INFO,
            event = "module.loaded",
            component = "module",
            state = "ready",
            "process" to param.processName,
            "build" to BuildConfig.BUILD_ID,
            "channel" to BuildConfig.BUILD_CHANNEL,
            "api" to apiVersion,
            "framework" to runCatching { frameworkName }.getOrNull(),
            "frameworkVersion" to runCatching { frameworkVersion }.getOrNull(),
            "frameworkVersionCode" to runCatching { frameworkVersionCode }.getOrNull(),
        )
        logCurrentDiagnosticsHealth()
    }

    private fun settingsEntry(): Pair<SettingsEntry, SettingsEntryIcon> {
        val prefs = runCatching { getRemotePreferences(RUNTIME_REMOTE_PREFS_NAME) }
            .onFailure(SettingsEntryHook::rethrowFatal)
            .getOrNull() ?: return SettingsEntry.Disabled to SettingsEntryIcon.Rounded
        val entry = runCatching { SettingsEntry.from(prefs.getInt(SETTINGS_ENTRY_KEY, 0)) }
            .onFailure(SettingsEntryHook::rethrowFatal)
            .getOrDefault(SettingsEntry.Disabled)
        val icon = runCatching { SettingsEntryIcon.from(prefs.getInt(SETTINGS_ENTRY_ICON_KEY, 0)) }
            .onFailure(SettingsEntryHook::rethrowFatal)
            .getOrDefault(SettingsEntryIcon.Rounded)
        return entry to icon
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (!param.isFirstPackage) return
        if (param.packageName == SETTINGS_PACKAGE) {
            val (entry, icon) = settingsEntry()
            settingsHookInstalled =
                SettingsEntryHook.install(this, param.classLoader, entry, icon) &&
                    entry != SettingsEntry.Disabled
            return
        }
        if (param.packageName != SYSTEM_UI_PACKAGE) return

        val compatibility = measureLifecycleStage("cold.compatibility") {
            SysUiCompatibilityProbe.inspect(param.classLoader)
        }
        log(Log.INFO, TAG, compatibility.summary)
        val statusHostAvailable = compatibility.isAvailable("statusHost")
        logDiagnostic(
            level = if (statusHostAvailable) Log.INFO else Log.WARN,
            event = "compatibility.probe",
            component = "compatibility",
            state = if (statusHostAvailable) "ready" else "unavailable",
            "statusHost" to if (statusHostAvailable) "available" else "missing",
        )

        if (!statusHostAvailable) {
            return
        }

        measureLifecycleStage("cold.homePresentation") {
            installHomePresentationOwner(
                classLoader = param.classLoader,
                source = "coldStart",
            )
        }
        measureLifecycleStage("cold.statusIconObserver") {
            installStatusIconObserver(
                classLoader = param.classLoader,
                source = "coldStart",
            )
        }

        runCatching {
            measureLifecycleStage("cold.statusHostHook") {
                SysUiHostHook.install(
                    module = this,
                    classLoader = param.classLoader,
                    onCaptured = ::onStatusHostCaptured,
                )
            }
        }.onSuccess {
            logDiagnostic(
                level = Log.INFO,
                event = "hook.install",
                component = "statusHostHook",
                state = "ready",
            )
        }.onFailure { error ->
            SysUiHotReload.rethrowFatal(error)
            logDiagnostic(
                level = Log.ERROR,
                event = "hook.install",
                component = "statusHostHook",
                state = "error",
                "reason" to (error.message ?: error.javaClass.simpleName),
            )
            log(Log.ERROR, TAG, "Status host hook installation failed", error)
        }

        if (SysUiHostHook.isReady) {
            measureLifecycleStage("cold.batterySource") {
                installBatteryStateSource(
                    classLoader = param.classLoader,
                    source = "coldStart",
                )
            }
            measureLifecycleStage("cold.networkSource") {
                installNetworkStateSource(
                    classLoader = param.classLoader,
                    source = "coldStart",
                )
            }
            measureLifecycleStage("cold.presentationSources") {
                installPresentationSources(
                    classLoader = param.classLoader,
                    source = "coldStart",
                )
            }
            measureLifecycleStage("cold.controlCenterSource") {
                installCcSource(
                    classLoader = param.classLoader,
                    source = "coldStart",
                )
            }
            measureLifecycleStage("cold.islandSource") {
                installIslandSource(
                    classLoader = param.classLoader,
                    source = "coldStart",
                )
            }
        }
    }

    override fun onHotReloading(param: HotReloadingParam): Boolean {
        // Settings has only its native header hooks, not the SystemUI host state.
        if (inSettings) {
            // A newly enabled entry needs a live Settings hook to supply its classloader.
            if (settingsEntry().first != SettingsEntry.Disabled && !settingsHookInstalled) {
                Log.w(TAG, "Settings entry has no live hook; restart Settings before hot reload")
                return false
            }
            return runCatching {
                param.setSavedInstanceState(SETTINGS_RELOAD)
                true
            }.getOrElse { error ->
                SettingsEntryHook.reportFailure("Settings hot reload preparation failed", error)
                false
            }
        }
        val prepared = measureLifecycleStage("reload.old.prepareTransfer") { SysUiHotReload.prepare(param) }
        if (prepared is SysUiHotReload.PrepareResult.Unavailable) {
            logDiagnostic(
                level = Log.WARN,
                event = "hotReload.prepare",
                component = "hotReload",
                state = "unavailable",
                "reason" to prepared.reason,
                "wifiRoots" to prepared.wifiRoots,
                "mobileRoots" to prepared.mobileRoots,
                "restartScope" to true,
            )
            return false
        }

        prepared as SysUiHotReload.PrepareResult.Ready
        val hookCount =
            1 +
                SysUiBatteryRuntime.installedHookCount +
                SysUiNetworkRuntime.installedHookCount +
                SysUiPresentationRuntime.installedHookCount +
                SysUiPresentationOwner.installedHookCount +
                NativeStatusObserver.installedHookCount +
                if (islandSourceInstalled) {
                    SysUiIslandSource.HOOK_COUNT
                } else {
                    0
                } +
                if (ccSourceInstalled) {
                    SysUiCcSource.HOOK_COUNT
                } else {
                    SysUiCcSource.failedInstallHookCount
                }
        logDiagnostic(
            level = Log.INFO,
            event = "hotReload.prepare",
            component = "hotReload",
            state = "preparing",
            "hooks" to hookCount,
            "build" to BuildConfig.BUILD_ID,
            "hostIdentity" to System.identityHashCode(prepared.host),
            "wifiRoots" to prepared.wifiRoots,
            "mobileRoots" to prepared.mobileRoots,
            "tintTransfer" to if (prepared.tintTransferred) "ready" else "native-fallback",
            "controlCenterCompactReady" to prepared.controlCenterCompactReady,
        )

        val retired =
            runCatching {
                measureLifecycleStage("reload.old.retirement") {
                    SysUiHotReload.retireOnMain(::teardownOldGeneration)
                }
            }.onFailure { error ->
                SysUiHotReload.rethrowFatal(error)
                log(Log.ERROR, TAG, "Hot reload old-generation retirement failed", error)
            }.getOrDefault(false)
        if (!retired) {
            logDiagnostic(
                level = Log.WARN,
                event = "hotReload.cleanup",
                component = "hotReload",
                state = "unavailable",
                "reason" to "main-thread-retirement-unavailable",
                "restartScope" to true,
            )
        }
        return retired
    }

    override fun onHotReloaded(param: HotReloadedParam) {
        if (param.savedInstanceState == SETTINGS_RELOAD) {
            inSettings = true
            val (entry, icon) = settingsEntry()
            val restored = runCatching {
                SettingsEntryHook.reload(this, param.oldHookHandles, entry, icon)
            }.onFailure { error ->
                SettingsEntryHook.reportFailure("Settings hot reload failed; restart Settings", error)
            }.getOrDefault(false)
            settingsHookInstalled = restored && entry != SettingsEntry.Disabled
            if (!restored) Log.w(TAG, "Settings hook restoration unavailable; restart Settings")
            return
        }
        if (inSettings) return
        rotateDiagnosticSession()
        val restored =
            runCatching {
                measureLifecycleStage("reload.new.readTransfer") { SysUiHotReload.restoreTransfer(param) }
            }
                .onFailure { error ->
                    SysUiHotReload.rethrowFatal(error)
                    Log.w(TAG, "Hot reload transfer unavailable; restart SystemUI", error)
                }.getOrNull()
        if (restored == null) {
            val unhookFailed = SysUiHotReload.releaseOldHooks(param)
            logDiagnostic(
                level = Log.WARN,
                event = "hotReload.complete",
                component = "hotReload",
                state = "unavailable",
                "reason" to "saved-state-missing-or-unsupported-generation",
                "statusHostHook" to "released",
                "staleUnhookFailed" to unhookFailed,
                "restartScope" to true,
            )
            return
        }

        val takeoverResult =
            runCatching {
                measureLifecycleStage("reload.new.takeoverHooks") {
                    SysUiHotReload.takeOverHooks(
                        param = param,
                        onCaptured = ::onStatusHostCaptured,
                    )
                }
            }.onFailure(SysUiHotReload::rethrowFatal)
        val takeover = takeoverResult.getOrNull()

        if (takeover == null) {
            val unhookFailed = SysUiHotReload.releaseOldHooks(param)
            SysUiHotReload.requestNativeHomeRelayoutAfterFailedTransfer(restored.host)
            Log.w(TAG, "Hot Reload hook takeover unavailable; restart SystemUI")
            logDiagnostic(
                level = Log.ERROR,
                event = "hotReload.complete",
                component = "hotReload",
                state = "error",
                "reason" to (takeoverResult.exceptionOrNull()?.message ?: "status-host-hook-missing"),
                "staleUnhookFailed" to unhookFailed,
                "restartScope" to true,
            )
            return
        }

        // Reject an obsolete or detached transfer before acquiring any new sources.
        // The old generation has already restored native presentation.
        val capture = SysUiHostRegistry.restore(restored.host)
        val hostView = capture?.host as? android.view.View
        if (capture == null || hostView?.isAttachedToWindow != true) {
            SysUiHotReload.requestNativeHomeRelayoutAfterFailedTransfer(restored.host)
            logDiagnostic(
                level = Log.WARN,
                event = "hotReload.complete",
                component = "hotReload",
                state = "unavailable",
                "reason" to
                    if (capture == null) "status-host-replaced-before-restore"
                    else "status-host-detached-before-restore",
                "restartScope" to true,
            )
            return
        }

        runCatching {
            val removed = takeover.removedHooks

            SysUiBatteryRuntime.resetRuntimeState()
            SysUiNetworkRuntime.resetRuntimeState()
            islandSourceInstalled = false
            clearHotReloadSceneState()
            clearBoundaryHandoff()
            homeAodFallback = HomeAodFallback.NONE
            homeAodOriginPending = false
            homeAodTargetPrearmPending = false
            ccExpansion = 0f
            keyguardRuntimeReady = false
            aodRendererAttached = false
            keyguardReadyObserved = false
            keyguardCcLeaseActive = false
            SysUiPresentationRuntime.resetRuntimeState()
            SysUiKeyguardHostResolver.resetRuntimeState()
            SysUiPresentationOwner.resetRuntimeState("hotReload")
            NativeStatusObserver.resetRuntimeState()
            measureLifecycleStage("reload.new.bindDiagnostics") { bindRuntimeDiagnostics() }
            measureLifecycleStage("reload.new.bindFeatures") { bindFeatureCfg() }
            measureLifecycleStage("reload.new.bindVisuals") { bindVisualCfg() }
            measureLifecycleStage("reload.new.sandboxBindRequest") { bindSandbox() }
            logDiagnostic(
                level = Log.INFO,
                event = "module.reloaded",
                component = "module",
                state = "ready",
                "build" to BuildConfig.BUILD_ID,
                "channel" to BuildConfig.BUILD_CHANNEL,
                "framework" to runCatching { frameworkName }.getOrNull(),
                "frameworkVersion" to runCatching { frameworkVersion }.getOrNull(),
                "frameworkVersionCode" to runCatching { frameworkVersionCode }.getOrNull(),
            )
            logDiagnostic(
                level = Log.INFO,
                event = "compatibility.revalidated",
                component = "compatibility",
                state = "ready",
                "statusHost" to "available",
                "source" to "hotReloadHook",
            )
            logDiagnostic(
                level = Log.INFO,
                event = "hook.replace",
                component = "statusHostHook",
                state = "ready",
                "source" to "hotReload",
            )
            logCurrentDiagnosticsHealth()

            val classLoader = takeover.classLoader
            measureLifecycleStage("reload.new.batterySource") {
                installBatteryStateSource(
                    classLoader = classLoader,
                    source = "hotReload",
                )
            }
            measureLifecycleStage("reload.new.networkSource") {
                installNetworkStateSource(
                    classLoader = classLoader,
                    source = "hotReload",
                )
            }
            measureLifecycleStage("reload.new.presentationSources") {
                installPresentationSources(
                    classLoader = classLoader,
                    source = "hotReload",
                )
            }
            measureLifecycleStage("reload.new.homePresentation") {
                installHomePresentationOwner(
                    classLoader = classLoader,
                    source = "hotReload",
                )
            }
            measureLifecycleStage("reload.new.statusIconObserver") {
                installStatusIconObserver(
                    classLoader = classLoader,
                    source = "hotReload",
                )
            }
            measureLifecycleStage("reload.new.controlCenterSource") {
                installCcSource(
                    classLoader = classLoader,
                    source = "hotReload",
                )
            }
            measureLifecycleStage("reload.new.islandSource") {
                installIslandSource(
                    classLoader = classLoader,
                    source = "hotReload",
                )
            }

            logDiagnostic(
                level = Log.INFO,
                event = "host.restore",
                component = "statusHost",
                state = "ready",
                "identity" to capture.identity,
                "replacement" to capture.replacement,
                "source" to "hotReloadTransfer",
            )

            // The framework may report Hot Reload success as soon as this callback
            // returns. Finish the main-thread restore before another request starts.
            val restoreCompleted = SysUiHotReload.retireOnMain {
                val reason =
                    when {
                        !hostView.isAttachedToWindow -> "status-host-detached"
                        SysUiHostRegistry.current() !== hostView -> "status-host-replaced"
                        else -> null
                    }
                if (reason == null) {
                    measureLifecycleStage("reload.new.mainRestore") {
                        restoreHotReloadRuntimeOnMain(
                            capture = capture,
                            restored = restored,
                            removedHooks = removed,
                        )
                    }
                } else {
                    logDiagnostic(
                        level = Log.WARN,
                        event = "hotReload.complete",
                        component = "hotReload",
                        state = "unavailable",
                        "reason" to reason,
                        "restartScope" to true,
                    )
                }
            }
            if (!restoreCompleted) {
                SysUiHotReload.requestNativeHomeRelayoutAfterFailedTransfer(capture.host)
                logDiagnostic(
                    level = Log.ERROR,
                    event = "hotReload.complete",
                    component = "hotReload",
                    state = "error",
                    "reason" to "main-thread-restore-not-completed",
                    "restartScope" to true,
                )
                return@runCatching
            }
        }.onFailure { error ->
            SysUiHotReload.requestNativeHomeRelayoutAfterFailedTransfer(capture.host)
            reportHotReloadFailure(error)
            log(Log.ERROR, TAG, "Hot reload failed restartScope=true", error)
        }
    }

    /** Low-frequency lifecycle boundaries only; the timing excludes publishing its own record. */
    private inline fun <T> measureLifecycleStage(stage: String, block: () -> T): T {
        val started = SystemClock.elapsedRealtimeNanos()
        val result = block()
        val elapsed = SystemClock.elapsedRealtimeNanos() - started
        if (elapsed >= 0L) {
            runCatching {
                logDiagnostic(
                    level = Log.INFO,
                    event = "performance.lifecycleStage",
                    component = "performanceLifecycle",
                    state = "returned",
                    "stage" to stage,
                    "startedBootNs" to started,
                    "durationNs" to elapsed,
                    "linuxTid" to Process.myTid(),
                    "build" to BuildConfig.BUILD_ID,
                    "healthSnapshot" to false,
                )
            }.onFailure { SysUiFatal.rethrow(it) }
        }
        return result
    }

    private fun reportHotReloadFailure(error: Throwable) {
        SysUiHotReload.rethrowFatal(error)
        logDiagnostic(
            level = Log.ERROR,
            event = "hotReload.complete",
            component = "hotReload",
            state = "error",
            "reason" to (error.message ?: error.javaClass.simpleName),
            "restartScope" to true,
        )
    }

    // Keep native scene state identical across reload recovery and old-generation retirement.
    private fun clearHotReloadSceneState() {
        reportedFont = null
        reportedFontSource = null
        reportedFontPath = null
        reportedFontCoverage = null
        reportedMobileFont = null
        reportedBatteryFont = null
        reportedBatteryFontPath = null
        reportedWifiStandard = null
        reportedFontHost = null
        reportedFontConfiguration = null
        reportedFontSelection = null
        fontAxisReported = false
        ccSourceInstalled = false
        controlCenterSceneVisible = false
        controlCenterSceneEligible = false
        ccExpansion = 0f
        ccProjectionReadyForHandoff = false
        ccHomeYieldedToPanel = false
        ccNativeZeroAwaitingCommit = false
        controlCenterSourceScene = SourceScene.UNKNOWN
        steadyStatusSourceScene = SourceScene.UNKNOWN
        stableFamilyScene = ScenePolicy.StableKeyguardAodScene.UNKNOWN
        aodWindow = null
    }

    private fun restoreHotReloadRuntimeOnMain(
        capture: SysUiHostRegistry.Capture,
        restored: HotReloadTransfer.Restored,
        removedHooks: Int,
    ) {
        runCatching {
            var restoredSnapshot =
                StatusStateStore.restoreHotReloadState(restored.state)
            val transferredCharging = restoredSnapshot.battery?.charging
            val liveBattery =
                SysUiBatterySource.reconcileHostBatteryState(capture.host) { state ->
                    StatusStateStore.updateBattery(state)?.let { restoredSnapshot = it }
                }
            logDiagnostic(
                level = if (liveBattery != null) Log.INFO else Log.WARN,
                event = "battery.reconcile",
                component = "batteryState",
                state = if (liveBattery != null) "ready" else "unavailable",
                "source" to "hotReloadNativeIcon",
                "transferredCharging" to transferredCharging,
                "nativeCharging" to liveBattery?.charging,
                "nativePercent" to liveBattery?.percent,
            )
            val bindings =
                SysUiNetworkSource.restoreHotReloadBindings(restored.bindings)
            SysUiNetworkSource.seedRestoredWifiState(
                onEvent =
                    if (BuildConfig.RUNTIME_DIAGNOSTICS && detailedDiagnosticsEnabled) {
                        ::logRuntimeEvent
                    } else {
                        null
                    },
            )?.let { wifi ->
                StatusStateStore.updateWifi(wifi)?.let { snapshot ->
                    restoredSnapshot = snapshot
                }
            }

            val standard = SysUiNetworkSource.seedRestoredWifiStandard(recoverSuppressed = true)
            standard?.let {
                StatusStateStore.updateWifiStandard(it)?.let { snapshot -> restoredSnapshot = snapshot }
            }
            val standardMode = VisualPrefsOwner.current().wifiStandardMode
            logDiagnostic(
                level = Log.INFO,
                event = "source.observe",
                component = "wifiStandard",
                state = when {
                    standard == null -> "unavailable"
                    standard.hasNumberAndPlacementEvidence -> "ready"
                    else -> "partial"
                },
                "mode" to standardMode.name,
                "displayed" to standard?.displayed(standardMode),
                "raw" to standard?.raw,
                "system" to standard?.system,
                "font" to (standard?.style != null),
                "placement" to (standard?.style?.placement != null),
                "source" to "hotReloadRestore",
            )
            val nativeMobileSubscriptions =
                SysUiNetworkSource.mobilePresentationBindings().map { it.subscriptionId }
            if (!SysUiHotReload.mobileTransferReady(restoredSnapshot, nativeMobileSubscriptions)) {
                logDiagnostic(
                    level = Log.WARN,
                    event = "hotReload.complete",
                    component = "hotReload",
                    state = "unavailable",
                    "reason" to "native-mobile-signal-restore-missing",
                    "nativeMobileSubs" to nativeMobileSubscriptions.joinToString(","),
                    "restoredMobileSubs" to restoredSnapshot.mobile.keys.joinToString(","),
                    "restartScope" to true,
                )
                // The old generation released native masks; do not claim Home ownership.
                SysUiHotReload.requestNativeHomeRelayoutAfterFailedTransfer(capture.host)
                return@runCatching
            }

            when (
                val legacy =
                    SysUiPresentationOwner.cleanupLegacyParticipant(capture.host)
            ) {
                SysUiPresentationOwner.LegacyCleanupResult.NotPresent -> Unit
                SysUiPresentationOwner.LegacyCleanupResult.Removed -> {
                    logDiagnostic(
                        level = Log.WARN,
                        event = "hotReload.migration",
                        component = "homePresentation",
                        state = "restart-required",
                        "reason" to "legacy-participant-removed-native-mask-state-untrusted",
                        "restartScope" to true,
                    )
                    SysUiHotReload.requestNativeHomeRelayoutAfterFailedTransfer(capture.host)
                    return@runCatching
                }
                is SysUiPresentationOwner.LegacyCleanupResult.Failure -> {
                    logDiagnostic(
                        level = Log.ERROR,
                        event = "hotReload.migration",
                        component = "homePresentation",
                        state = "restart-required",
                        "reason" to legacy.reason,
                        "restartScope" to true,
                    )
                    SysUiHotReload.requestNativeHomeRelayoutAfterFailedTransfer(capture.host)
                    return@runCatching
                }
            }

            logDiagnostic(
                level = Log.INFO,
                event = "hotReload.generationHandoff",
                component = "hotReload",
                state = "ready",
                "mode" to "retired-before-reload",
            )

            SysUiCcSource.restoreHomeEligibility(
                restored.controlCenterHomeEligible,
            )
            // Rebuild the closed CC origin from the live native Home battery
            // before attaching the transferred FAKE. Otherwise sceneEligible
            // remains false until onVisibleChanged and its first frame is native.
            if (restored.controlCenterHomeEligible == true) {
                val nativeScene = SysUiBatteryEvidence.nativeBatteryMeter(capture.host)
                    ?.let(SysUiSceneSource::currentSteadySourceScene)
                if (nativeScene == SourceScene.HOME) {
                    steadyStatusSourceScene = nativeScene
                    updateCcSourceEligibility(
                        sourceScene = nativeScene,
                        authority = "hot-reload-native-steady-source",
                    )
                }
            }
            val controlCenterFakeRestore =
                restored.controlCenterFakeHost?.let { fakeHost ->
                    restoreCcFakeAfterReload(
                        host = fakeHost,
                        transferredCompactReady = restored.controlCenterCompactReady,
                    )
                } ?: "late-fallback"
            val transferredTint =
                restored.appliedTint?.let { appliedTint ->
                    TintState(
                        appliedTint = appliedTint,
                        statusIconTint = restored.statusIconTint,
                    )
                }
            attachHostRuntime(
                host = capture.host,
                source = "hotReloadRestore",
                initialTintState = transferredTint,
                allowLiveTintSeed = false,
                deferProbe = true,
                prearmHome = restored.controlCenterHomeEligible == true,
            )

            logDiagnostic(
                level = Log.INFO,
                event = "hotReload.restore",
                component = "hotReload",
                state = "ready",
                "hostIdentity" to capture.identity,
                "wifiRoots" to bindings.wifiRoots,
                "mobileRoots" to bindings.mobileRoots,
                "batteryPercent" to restoredSnapshot.battery?.percent,
                "batteryCharging" to restoredSnapshot.battery?.charging,
                "wifiState" to
                    when (restoredSnapshot.wifi) {
                        StatusStateStore.WifiState.Unknown -> "unknown"
                        StatusStateStore.WifiState.Hidden -> "hidden"
                        is StatusStateStore.WifiState.Visible -> "visible"
                    },
                "wifiSignal" to
                    (restoredSnapshot.wifi as? StatusStateStore.WifiState.Visible)
                        ?.signal
                        ?.logToken,
                "mobileSubs" to restoredSnapshot.mobile.keys.joinToString(","),
                "mobileSignals" to restoredSnapshot.mobile.entries.joinToString(",") {
                    (id, state) -> "$id:${state.signal.logToken}"
                },
                "nativeMobileSubs" to nativeMobileSubscriptions.joinToString(","),
                "airplane" to restoredSnapshot.airplaneMode,
                "mobileRecoveryPending" to restoredSnapshot.mobileRecoveryPending,
                "homePresentation" to "native-carrier-lifecycle",
                "controlCenterHomeEligible" to
                    (restored.controlCenterHomeEligible ?: "unknown"),
                "controlCenterFakePrearm" to controlCenterFakeRestore,
                "tintTransfer" to if (transferredTint != null) "restored" else "native-fallback",
            )
            logDiagnostic(
                level = Log.INFO,
                event = "hotReload.complete",
                component = "hotReload",
                state = "ready",
                "build" to BuildConfig.BUILD_ID,
                "statusHostHook" to "replaced",
                "staleHooks" to removedHooks,
                "controlCenterFakePrearm" to controlCenterFakeRestore,
                "restartScope" to false,
            )
        }.onFailure { error ->
            retireFailedHostAttach(capture.host, error)
            SysUiHotReload.requestNativeHomeRelayoutAfterFailedTransfer(capture.host)
            SysUiHostRegistry.discardIfCurrent(capture.host)
            reportHotReloadFailure(error)
            log(Log.ERROR, TAG, "Hot reload main-thread restore failed", error)
        }
    }

    private fun installHomePresentationOwner(
        classLoader: ClassLoader,
        source: String,
    ) {
        val failure =
            SysUiPresentationOwner.install(
                module = this,
                classLoader = classLoader,
                onEvent = ::logRuntimeEvent,
                onFailNative = ::onHomeRuntimeFailure,
            )
        if (failure == null) {
            logDiagnostic(
                level = Log.INFO,
                event = "hook.install",
                component = "homePresentation",
                state = "ready",
                "source" to source,
                "hooks" to SysUiPresentationOwner.installedHookCount,
                "carrier" to "MiuiNotificationStatusContainer.overlay",
            )
        } else {
            logDiagnostic(
                level = Log.WARN,
                event = "hook.install",
                component = "homePresentation",
                state = "unavailable",
                "source" to source,
                "reason" to failure,
                "fallback" to "native-systemui",
            )
        }
    }

    private fun installStatusIconObserver(
        classLoader: ClassLoader,
        source: String,
    ) {
        val failure =
            NativeStatusObserver.install(
                module = this,
                classLoader = classLoader,
                diagnostics = HookDiagnostics(::logRuntimeEvent) { detailedDiagnosticsEnabled },
                onObservationAttached = { observationSource ->
                    logDiagnostic(
                        level = Log.INFO,
                        event = "source.attach",
                        component = "statusIconObservation",
                        state = "ready",
                        "source" to observationSource,
                        "trigger" to "home-dark-icon-manager-registration",
                        "mode" to "observation-only",
                    )
                },
                onStatusPresentationChanged = ::onStatusPresentationChanged,
            )
        if (failure == null) {
            logDiagnostic(
                level = Log.INFO,
                event = "hook.install",
                component = "nativeNetworkSuppression",
                state = "ready",
                "source" to source,
                "hooks" to NativeStatusObserver.installedHookCount,
            )
        } else {
            logDiagnostic(
                level = Log.WARN,
                event = "hook.install",
                component = "nativeNetworkSuppression",
                state = "unavailable",
                "source" to source,
                "reason" to failure,
            )
        }
    }

    private fun installNetworkStateSource(
        classLoader: ClassLoader,
        source: String,
    ) {
        runCatching {
            SysUiNetworkRuntime.attach(
                module = this,
                classLoader = classLoader,
                sinks = SysUiNetworkSource.Sinks(
                    onWifiState = { state ->
                        val trace = beginRenderTrace("wifi")
                        val changed = PerformanceOwnedWorkCounters.observeStateReceipt(StateReceiptSource.WIFI) {
                            StatusStateStore.updateWifi(state)
                        }
                        if (changed != null) {
                            val stateTrace = markStateCommitted(trace)
                            refreshStatusIconObservation("wifi-semantic")
                            onCombinedStateChanged(
                                snapshot = changed,
                                trace = stateTrace,
                            )
                        }
                    },
                    onWifiStandard = { standard -> publishWifiStandard(standard, "wifiStandard") },
                    onWifiActivity = { resourceId ->
                        StatusStateStore.updateWifiActivity(resourceId)?.let { snapshot ->
                            onCombinedStateChanged(
                                snapshot = snapshot,
                                trace = markStateCommitted(beginRenderTrace("wifiActivity")),
                            )
                        }
                    },
                    onMobileSignal = { subscriptionId, signal ->
                        val trace = beginRenderTrace("mobile")
                        val changed = PerformanceOwnedWorkCounters.observeStateReceipt(StateReceiptSource.MOBILE_SIGNAL) {
                            StatusStateStore.updateMobileSignal(
                                subscriptionId = subscriptionId,
                                signal = signal,
                            )
                        }
                        val stateTrace =
                            if (changed != null) {
                                markStateCommitted(trace)
                            } else {
                                trace
                            }
                        refreshMobilePresentation(stateTrace)
                        if (changed != null) {
                            onCombinedStateChanged(
                                snapshot = StatusStateStore.snapshot(),
                                trace = stateTrace,
                            )
                        }
                    },
                    onMobileActivityResource = { subscriptionId, resourceId, visible ->
                        StatusStateStore.updateMobileActivityResource(
                            subscriptionId, resourceId, visible,
                        )?.let { snapshot ->
                            onCombinedStateChanged(
                                snapshot = snapshot,
                                trace = markStateCommitted(beginRenderTrace("mobileActivityResource")),
                            )
                        }
                    },
                    onMobileActivityVisibility = { subscriptionId, visible ->
                        StatusStateStore.updateMobileActivityVisibility(
                            subscriptionId, visible,
                        )?.let { snapshot ->
                            onCombinedStateChanged(
                                snapshot = snapshot,
                                trace = markStateCommitted(beginRenderTrace("mobileActivityVisibility")),
                            )
                        }
                    },
                    onPresentationChanged = {
                        CcTransitionOwner.onNativeMobileRefresh()
                        refreshMobilePresentation(beginRenderTrace("networkPresentation"))
                    },
                ),
                diagnostics = SysUiNetworkSource.Diagnostics(
                    onRuntimeFailure = { source, error ->
                        onPresentationCallbackFailure("network-" + source, error)
                    },
                    onEvent = if (BuildConfig.RUNTIME_DIAGNOSTICS) ::logRuntimeEvent else null,
                    isDetailedDiagnosticsEnabled = { detailedDiagnosticsEnabled },
                ),
            )
        }.onSuccess { result ->
            SysUiNetworkSource.seedRestoredWifiStandard()?.let(StatusStateStore::updateWifiStandard)
            refreshStatusIconObservation("network-source:" + source)
            val hookCount = SysUiNetworkRuntime.installedHookCount
            val fullyReady =
                result.wifiReady &&
                    result.mobileReady &&
                    hookCount == SysUiNetworkSource.HOOK_COUNT
            val (level, state) =
                when {
                    fullyReady -> Log.INFO to "ready"
                    hookCount > 0 -> Log.WARN to "partial"
                    else -> Log.ERROR to "error"
                }
            logDiagnostic(
                level = level,
                event = "source.install",
                component = "network",
                state = state,
                "hooks" to hookCount,
                "expectedHooks" to SysUiNetworkSource.HOOK_COUNT,
                "wifi" to if (result.wifiReady) "ready" else "error",
                "mobile" to if (result.mobileReady) "ready" else "error",
                "source" to source,
            )
            result.failures.forEach { failure ->
                logDiagnostic(
                    level = Log.ERROR,
                    event = "source.install.branch",
                    component = "network." + failure.component,
                    state = "error",
                    "stage" to failure.stage,
                    "errorType" to failure.errorType,
                    "reason" to failure.reason,
                    "source" to source,
                )
            }
        }.onFailure { error ->
            SysUiHotReload.rethrowFatal(error)
            SysUiNetworkRuntime.resetRuntimeState()
            logDiagnostic(
                level = Log.ERROR,
                event = "source.install",
                component = "network",
                state = "error",
                "errorType" to error.javaClass.name,
                "reason" to (error.message ?: error.javaClass.simpleName),
                "source" to source,
            )
            log(Log.ERROR, TAG, "Network state source installation failed", error)
        }
    }

    private fun installIslandSource(
        classLoader: ClassLoader,
        source: String,
    ) {
        runCatching {
            SysUiIslandSource.install(
                module = this,
                classLoader = classLoader,
                onEvent =
                    if (BuildConfig.RUNTIME_DIAGNOSTICS) {
                        ::logRuntimeEvent
                    } else {
                        null
                    },
                isProbeEnabled = {
                    deepDiagnosticsEnabled
                },
            )
        }.onSuccess { handles ->
            islandSourceInstalled =
                handles.size == SysUiIslandSource.HOOK_COUNT
            logDiagnostic(
                level = if (islandSourceInstalled) Log.INFO else Log.WARN,
                event = "source.install",
                component = "islandMotion",
                state = if (islandSourceInstalled) "ready" else "partial",
                "hooks" to handles.size,
                "expectedHooks" to SysUiIslandSource.HOOK_COUNT,
                "source" to source,
            )
        }.onFailure { error ->
            SysUiHotReload.rethrowFatal(error)
            islandSourceInstalled = false
            logDiagnostic(
                level = Log.ERROR,
                event = "source.install",
                component = "islandMotion",
                state = "error",
                "reason" to (error.message ?: error.javaClass.simpleName),
                "source" to source,
            )
            log(Log.ERROR, TAG, "Island motion source installation failed", error)
        }
    }

    private fun installCcSource(
        classLoader: ClassLoader,
        source: String,
    ) {
        runCatching {
            SysUiCcSource.install(
                module = this,
                classLoader = classLoader,
                callbacks = SysUiCcSource.Callbacks(
                    onUpdate = { update ->
                        if (ccSourceInstalled) onCcUpdate(update)
                    },
                    onAfterNativeExpansion = { progress ->
                        if (ccSourceInstalled) {
                            // The native body now owns the frame's final alpha,
                            // translation and visibility before Home is revealed.
                            if (progress <= 0f && ccNativeZeroAwaitingCommit) {
                                ccNativeZeroAwaitingCommit = false
                                reconcileCcHomeAuthority("native-fraction-after-proceed")
                            }
                            if (BuildConfig.RUNTIME_DIAGNOSTICS && detailedDiagnosticsEnabled) {
                                SysUiPresentationRuntime.emitPassiveDiagnostic {
                                    onCcNativeGeometry(progress)
                                }
                            }
                        }
                    },
                    onFakePresentationAttached = { host ->
                        if (ccSourceInstalled) onCcFakeAttached(host)
                    },
                    onRuntimeFailure = ::onCcRuntimeFailure,
                ),
                onEvent = { event ->
                    if (ccSourceInstalled) logRuntimeEvent(event)
                },
                isProbeEnabled = {
                    deepDiagnosticsEnabled
                },
            )
        }.onSuccess { handles ->
            val expectedHooks =
                SysUiCcSource.HOOK_COUNT
            ccSourceInstalled = handles.size == expectedHooks
            // Home yields Control Center only after the projected native
            // carrier is structurally ready.
            HomeRenderSession.onControlCenterAuthorityChanged(true)
            logDiagnostic(
                level = if (ccSourceInstalled) Log.INFO else Log.WARN,
                event = "source.install",
                component = "panelTransition",
                state = if (ccSourceInstalled) "ready" else "partial",
                "hooks" to handles.size,
                "expectedHooks" to expectedHooks,
                "notificationHomeLifecycle" to "system-icons-carrier",
                "source" to source,
            )
        }.onFailure { error ->
            SysUiHotReload.rethrowFatal(error)
            ccSourceInstalled = false
            HomeRenderSession.onControlCenterAuthorityChanged(true)
            logDiagnostic(
                level = Log.ERROR,
                event = "source.install",
                component = "panelTransition",
                state = "error",
                "reason" to (error.message ?: error.javaClass.simpleName),
                "hooks" to SysUiCcSource.failedInstallHookCount,
                "source" to source,
            )
            log(Log.ERROR, TAG, "Panel transition source installation failed", error)
        }
    }

    private fun onCcNativeGeometry(progress: Float) {
        val fraction = progress.coerceIn(0f, 1f)
        val stage = when {
            fraction >= 1f -> 5
            fraction >= 0.98f -> 4
            fraction >= 0.85f -> 3
            fraction >= 0.6f -> 2
            fraction >= 0.3f -> 1
            else -> 0
        }
        if (stage == ccPeerGeometryStage || ccPeerGeometrySamples >= 12) return
        val snapshot = CcTransitionOwner.capacityGeometryProbe()
        val direction = if (stage < ccPeerGeometryStage) "closing" else "opening"
        ccPeerGeometryStage = stage
        ccPeerGeometrySamples++
        logDiagnostic(
            level = Log.INFO,
            event = "transition.peerGeometry",
            component = "ccNativePeers",
            state = if (snapshot != null) "sampled" else "transition-unavailable",
            "sample" to stage,
            "direction" to direction,
            "phase" to "after-native-expansion",
            "homeIslandShowing" to SysUiIslandSource.currentShowing(),
            "nativeVisual" to SysUiCcSource.nativeVisualState(),
            "snapshot" to snapshot,
        )
    }

    private fun onCcUpdate(
        update: SysUiCcSource.Update,
    ) {
        val effectiveSourceScene = handleCcUpdate(update)
        val transitionUpdate =
            if (effectiveSourceScene != null) {
                update.copy(sourceScene = effectiveSourceScene)
            } else {
                update
            }
        CcTransitionOwner.onSourceUpdate(transitionUpdate)
        if (update.visible == false) {
            lastMobileTargetProbeSummary = null
            ccPeerGeometryStage = -1
            ccPeerGeometrySamples = 0
        }
        if (
            deepDiagnosticsEnabled &&
            update.fraction != null &&
            lastMobileTargetProbeSummary == null
        ) {
            CcTransitionOwner.latestMobileTargetProbeDiagnostic()?.let { summary ->
                lastMobileTargetProbeSummary = summary
                logDiagnostic(
                    level = Log.INFO,
                    event = "target.probe",
                    component = "mobileTarget",
                    state = "observed",
                    "surface" to "native-cc-final",
                    "summary" to summary,
                )
            }
        }
        if (deepDiagnosticsEnabled && update.appearance != null) {
            val keyguard =
                (SysUiKeyguardHostResolver.current()
                    as? SysUiKeyguardHostResolver.ResolveResult.Ready)?.host
            logDiagnostic(
                level = Log.INFO,
                event = "aod.ccAppearance",
                component = "controlCenterProjection",
                state = "sampled",
                "source" to "native-appearance",
                "appearance" to update.appearance,
                "animated" to update.appearanceAnimated,
                "ccVisible" to controlCenterSceneVisible,
                "ccFraction" to ccExpansion,
                "ccSource" to controlCenterSourceScene.name,
                "ccNativeVisual" to SysUiCcSource.nativeVisualState(),
                "ccTransitionVisual" to CcTransitionOwner.visualState(),
                "ccFakeVisual" to CcRenderSession.visualState(),
                "keyguardVisual" to KeyguardRenderSession.visualState(),
                "nativeKeyguardShown" to keyguard?.host?.isShown,
                "nativeStatusAlpha" to keyguard?.statusIcons?.alpha,
                "nativeSleepLinkage" to
                    keyguard?.let(SysUiSleepLinkageDiagnostic::read),
            )
        }
        if (
            deepDiagnosticsEnabled &&
            update.visible == false
        ) {
            logDiagnostic(
                level = Log.INFO,
                event = "projection.hiddenLayers",
                component = "controlCenterProjection",
                state = "after-panel-hidden",
                "ccFakeVisual" to CcRenderSession.visualState(),
                "ccTransitionVisual" to CcTransitionOwner.visualState(),
            )
        }

        if (
            deepDiagnosticsEnabled &&
            update.fraction != null &&
            lastBatteryNumberProbeSummary == null
        ) {
            val batteryNumberProbe =
                CcTransitionOwner.latestBatteryNumberProbeDiagnostic()
            if (batteryNumberProbe != null) {
                lastBatteryNumberProbeSummary = batteryNumberProbe
                logDiagnostic(
                    level = Log.INFO,
                    event = "target.probe",
                    component = "batteryNumberTarget",
                    state = "ready",
                    "summary" to batteryNumberProbe,
                )
            }
        }

    }

    private fun handleCcUpdate(
        update: SysUiCcSource.Update,
    ): SourceScene? {
        update.fraction?.let(::onCcExpansion)

        val visible = update.visible ?: return null
        if (!visible) {
            controlCenterSceneVisible = false
            // The hidden boundary also terminates any missing final native
            // fraction-zero callback. Home no longer waits for CC readiness.
            onCcExpansion(0f)
            ccProjectionReadyForHandoff = false
            reconcileCcHomeAuthority("native-panel-hidden")
            // The native FAKE ancestor fades independently; holding only its
            // child cannot extend the visible CC-to-Home handoff.
            CcRenderSession.setRequestedVisible(false)
            if (deepDiagnosticsEnabled) {
                val keyguard =
                    (SysUiKeyguardHostResolver.current()
                        as? SysUiKeyguardHostResolver.ResolveResult.Ready)?.host
                logDiagnostic(
                    level = Log.INFO,
                    event = "projection.yield",
                    component = "controlCenterProjection",
                    state = "panel-hidden",
                    "ccSource" to controlCenterSourceScene.name,
                    "steadySource" to steadyStatusSourceScene.name,
                    "aodEnabled" to FeaturePrefsOwner.current().aod,
                    "homeCarrierShown" to SysUiPresentationOwner.homeCarrierVisible(),
                    "homeOverlayShown" to HomeRenderSession.isOverlayShown(),
                    "keyguardCarrierShown" to keyguard?.systemIcons?.isShown,
                    "familyVisual" to KeyguardRenderSession.visualState(),
                    "ccFakeVisual" to CcRenderSession.visualState(),
                    "ccTransitionVisual" to CcTransitionOwner.visualState(),
                    "ccNativeVisual" to SysUiCcSource.nativeVisualState(),
                    "nativeKeyguardShown" to keyguard?.host?.isShown,
                    "nativeStatusShown" to keyguard?.statusIcons?.isShown,
                    "nativeStatusAlpha" to keyguard?.statusIcons?.alpha,
                    "nativeSystemAlpha" to keyguard?.systemIcons?.alpha,
                    "nativeToLockScreen" to
                        keyguard?.let(SysUiKeyguardNativeSignals::nativeToLockScreenTarget),
                    "homeSlots" to SysUiPresentationOwner.homeSlots().size,
                    "aodTarget" to
                        (aodWindow as? AodWindow.Waiting)?.toLockScreen?.let {
                            if (it) "keyguard" else "aod"
                        },
                )
            }
            return null
        }

        controlCenterSceneVisible = true
        ccProjectionReadyForHandoff = false
        val reportedSourceScene =
            update.sourceScene
                ?: SourceScene.UNKNOWN
        val incomingBoundaryReady =
            incomingKeyguardReadyForCc()
        val effectiveSourceScene =
            SceneCcPolicy.resolveControlCenterSourceScene(
                reportedSourceScene = reportedSourceScene,
                steadySourceScene = steadyStatusSourceScene,
                lastStableFamilyScene = stableFamilyScene,
                incomingKeyguardPresentationReady = incomingBoundaryReady,
            )
        updateCcSourceEligibility(
            sourceScene = effectiveSourceScene,
            authority =
                when {
                    effectiveSourceScene == reportedSourceScene ->
                        "hyperos-realSystemIcons"
                    incomingBoundaryReady &&
                        effectiveSourceScene == SourceScene.KEYGUARD ->
                        "incoming-keyguard-presentation"
                    else -> "steady-source-view-override"
                },
        )
        val carrier = update.presentationHost
        if (carrier == null) {
            ccProjectionReadyForHandoff = false
            reconcileCcHomeAuthority("fake-root-unavailable")
            logDiagnostic(
                level = Log.WARN,
                event = "projection.attach",
                component = "controlCenterProjection",
                state = "unavailable",
                "reason" to "fake-presentation-root-unresolved",
                "fallback" to "native-control-center",
            )
            return effectiveSourceScene
        }

        val prepareFailure = prepareCcFake(carrier, "visible-fallback")
        if (prepareFailure == null) {
            val ready = CcRenderSession.setRequestedVisible(true)
            ccProjectionReadyForHandoff = ready
            reconcileCcHomeAuthority("native-visible-projection")
        } else {
            ccProjectionReadyForHandoff = false
            reconcileCcHomeAuthority("native-visible-prepare-failed")
            logDiagnostic(
                level = Log.WARN,
                event = "projection.attach",
                component = "controlCenterProjection",
                state = "unavailable",
                "reason" to prepareFailure,
                "fallback" to "home-visible",
            )
        }
        return effectiveSourceScene
    }

    private fun updateCcSourceEligibility(
        sourceScene: SourceScene,
        authority: String,
    ) {
        if (
            keyguardCcLeaseActive &&
            sourceScene != SourceScene.KEYGUARD
        ) {
            releaseKeyguardCcLease(
                source = "source-scene:" + sourceScene.name + ":" + authority,
                reconcileReadiness = true,
            )
        }
        controlCenterSourceScene = sourceScene
        SysUiPresentationOwner.updateCcSourceScene(sourceScene)
        CcRenderSession.setSourceScene(sourceScene)
        acquireKeyguardCcLease(
            source = "source-scene:" + authority,
        )
        val settings = FeaturePrefsOwner.current()
        val incomingBoundaryReady =
            incomingKeyguardReadyForCc()
        val keyguardPresentationReady =
            keyguardRuntimeReady || incomingBoundaryReady
        val keyguardEligible =
            settings.enabled &&
                !failNativeGate.suspended &&
                settings.keyguard &&
                keyguardPresentationReady
        val nextEligible =
            SceneCcPolicy.controlCenterProjectionEligible(
                featureEnabled = settings.enabled && !failNativeGate.suspended,
                sourceScene = sourceScene,
                keyguardEnabled = keyguardEligible,
            )
        if (nextEligible == controlCenterSceneEligible) {
            return
        }

        controlCenterSceneEligible = nextEligible
        CcRenderSession.setSceneEligible(nextEligible)
        CcTransitionOwner.setSceneEligible(nextEligible)
        logDiagnostic(
            level = Log.INFO,
            event = "scene.eligibility",
            component = "controlCenterProjection",
            state = if (nextEligible) "eligible" else "native",
            "sourceScene" to sourceScene.name,
            "authority" to authority,
            "keyguardEnabled" to settings.keyguard,
            "keyguardRuntimeReady" to keyguardRuntimeReady,
            "incomingBoundaryReady" to incomingBoundaryReady,
            "keyguardPresentationReady" to keyguardPresentationReady,
            "controlCenterVisible" to controlCenterSceneVisible,
            "fallback" to if (nextEligible) "combined-qs-fake" else "native-qs-fake",
        )
    }

    private fun onCcExpansion(rawFraction: Float) {
        if (failNativeGate.suspended) return
        val fraction = rawFraction.coerceIn(0f, 1f)
        val previous = ccExpansion
        ccExpansion = fraction
        ccNativeZeroAwaitingCommit =
            CcHomeHandoffPolicy.awaitNativeZeroCommit(
                nativePanelVisible = controlCenterSceneVisible,
                previousFraction = previous,
                currentFraction = fraction,
                ccOwnedBeforeCallback = ccHomeYieldedToPanel,
            )
        // The fraction-zero boundary precedes onVisibleChanged(false) during
        // a slow upward gesture. Without this reconciliation, CC has already
        // ended its transition while Home remains invisible and only native
        // icons remain. It also works when native skips the zero callback.
        reconcileCcHomeAuthority("native-fraction")

        if (fraction > 0f) {
            if (
                controlCenterSourceScene != SourceScene.KEYGUARD &&
                incomingKeyguardReadyForCc()
            ) {
                updateCcSourceEligibility(
                    sourceScene = SourceScene.KEYGUARD,
                    authority = "incoming-keyguard-fraction",
                )
            }
            acquireKeyguardCcLease(
                source = "native-fraction",
            )
            return
        }

        if (
            keyguardCcLeaseActive &&
            previous > 0f
        ) {
            releaseKeyguardCcLease(
                source = "native-fraction-zero",
                reconcileReadiness = true,
            )
        }
    }

    private fun acquireKeyguardCcLease(source: String) {
        if (failNativeGate.suspended) return
        val keyguardPresentationReady =
            keyguardRuntimeReady ||
                incomingKeyguardReadyForCc()
        if (
            keyguardCcLeaseActive ||
            !SceneCcPolicy.shouldAcquireKeyguardCcLease(
                sourceScene = controlCenterSourceScene,
                keyguardPresentationReady = keyguardPresentationReady,
                nativeFraction = ccExpansion,
            )
        ) {
            return
        }

        keyguardCcLeaseActive = true
        logDiagnostic(
            level = Log.INFO,
            event = "presentation.lease",
            component = "keyguardControlCenter",
            state = "acquired",
            "source" to source,
            "sourceScene" to controlCenterSourceScene.name,
            "nativeFraction" to ccExpansion,
            "cleanupBoundary" to "native-fraction-zero-or-authoritative-source-change",
        )
    }

    private fun shouldRetainKeyguardCcLease(): Boolean {
        val resolved =
            SysUiKeyguardHostResolver.current()
                as? SysUiKeyguardHostResolver.ResolveResult.Ready
                ?: return false
        val settings = FeaturePrefsOwner.current()
        val aodBlocked =
            SysUiKeyguardAodSource
                .currentState(resolved.host.battery)
                ?.blocksProjection
                ?: true
        val incomingBoundaryReady =
            incomingKeyguardReadyForCc()
        val sourceEligible = SceneCcPolicy.keyguardCcLeaseSourceEligible(
            sourceScene = controlCenterSourceScene,
            featureEnabled = settings.enabled && !failNativeGate.suspended,
            keyguardEnabled = settings.keyguard,
            hostAttached = resolved.host.systemIcons.isAttachedToWindow,
        )
        return SceneCcPolicy.shouldRetainKeyguardCcLease(
            leaseActive = keyguardCcLeaseActive,
            sourceEligible = sourceEligible,
            aodBlocked = aodBlocked,
            incomingBoundaryPresentationReady = incomingBoundaryReady,
            nativeFraction = ccExpansion,
        )
    }

    private fun releaseKeyguardCcLease(
        source: String,
        reconcileReadiness: Boolean,
    ) {
        if (!keyguardCcLeaseActive) return
        keyguardCcLeaseActive = false
        logDiagnostic(
            level = Log.INFO,
            event = "presentation.lease",
            component = "keyguardControlCenter",
            state = "released",
            "source" to source,
            "sourceScene" to controlCenterSourceScene.name,
            "nativeFraction" to ccExpansion,
            "observedReady" to keyguardReadyObserved,
            "reconcileReadiness" to reconcileReadiness,
        )
        if (
            reconcileReadiness &&
            !keyguardReadyObserved &&
            !incomingKeyguardReadyForCc()
        ) {
            onKeyguardReadinessLost(
                source = "lease-release:" + source,
            )
        }
    }

    private fun incomingKeyguardReadyForCc(): Boolean {
        val settings = FeaturePrefsOwner.current()
        if (
            !settings.enabled ||
            !settings.keyguard ||
            settings.aod
        ) {
            return false
        }
        val resolved =
            SysUiKeyguardHostResolver.current()
                as? SysUiKeyguardHostResolver.ResolveResult.Ready
                ?: return false
        val handoff = boundaryHandoff
        return SceneCcPolicy.incomingKeyguardPresentationReady(
            visualHandoffActive = handoff != null,
            layoutPrecommitActive = handoff?.precommit == true,
            compactLayoutReady = handoff?.layoutReady == true,
            visualBoundaryReached = handoff?.visualReady == true,
            hostAttached = resolved.host.systemIcons.isAttachedToWindow,
        )
    }

    private fun refreshCcSourceEligibility(authority: String) {
        updateCcSourceEligibility(
            sourceScene = controlCenterSourceScene,
            authority = authority,
        )
    }

    private fun reconcileCcForKeyguard(authority: String) {
        if (
            !SceneCcPolicy.shouldReconcileCcForKeyguard(
                ccVisible = controlCenterSceneVisible,
                nativeFraction = ccExpansion,
                leaseActive = keyguardCcLeaseActive,
            )
        ) {
            return
        }
        refreshCcSourceEligibility(authority)
    }

    private fun restoreCcFakeAfterReload(
        host: ViewGroup,
        transferredCompactReady: Boolean,
    ): String {
        val failure =
            CcRenderSession.restoreAfterHotReload(
                host = host,
                sinks = CcRenderSession.Sinks(
                    onEvent = ::logRuntimeEvent,
                    isDetailedDiagnosticsEnabled = { deepDiagnosticsEnabled },
                    onProjectionReadinessChanged = ::onCcProjectionReadyChanged,
                ),
                transferredCompactReady = transferredCompactReady,
            )
        if (failure != null) {
            logDiagnostic(
                level = Log.WARN,
                event = "projection.restore",
                component = "controlCenterProjection",
                state = "fallback",
                "source" to "hot-reload-transfer",
                "reason" to failure.reason,
                "next" to "first-native-layout-prearm",
            )
            onCcFakeAttached(host)
            return "fallback-first-native-layout:" + failure.reason
        }

        val compactReady =
            CcRenderSession
                .nativeReadyForHotReload()
        logDiagnostic(
            level = Log.INFO,
            event = "projection.restore",
            component = "controlCenterProjection",
            state = if (compactReady) "ready" else "prepared",
            "source" to "hot-reload-transfer",
            "boundary" to "outside-native-layout",
            "transferredCompactReady" to transferredCompactReady,
            "next" to
                if (compactReady) {
                    "native-status-icons-layout-refresh"
                } else {
                    "native-status-icons-layout"
                },
        )
        return if (compactReady) {
            "restored-laid-out-compact-ready"
        } else {
            "restored-laid-out-native-layout-pending"
        }
    }

    private fun onCcFakeAttached(host: ViewGroup) {
        when (
            val result =
                CcRenderSession.prearmAfterNextNativeLayout(
                    host = host,
                    sinks = CcRenderSession.Sinks(
                        onEvent = ::logRuntimeEvent,
                        isDetailedDiagnosticsEnabled = { deepDiagnosticsEnabled },
                        onProjectionReadinessChanged = ::onCcProjectionReadyChanged,
                    ),
                )
        ) {
            is CcRenderSession.PrearmResult.Scheduled -> {
                logDiagnostic(
                    level = Log.INFO,
                    event = "projection.prearm",
                    component = "controlCenterProjection",
                    state = "scheduled",
                    "source" to "fake-root-attached",
                    "boundary" to "first-native-layout",
                    "reused" to result.reused,
                    "requestedVisible" to controlCenterSceneVisible,
                )
            }

            is CcRenderSession.PrearmResult.Failure -> {
                logDiagnostic(
                    level = Log.WARN,
                    event = "projection.prearm",
                    component = "controlCenterProjection",
                    state = "unavailable",
                    "source" to "fake-root-attached",
                    "reason" to result.reason,
                    "fallback" to "native-qs-fake",
                )
            }
        }
    }

    private fun prepareCcFake(
        host: ViewGroup,
        source: String,
    ): String? {
        val failure =
            CcRenderSession.attach(
                host = host,
                sinks = CcRenderSession.Sinks(
                    onEvent = ::logRuntimeEvent,
                    isDetailedDiagnosticsEnabled = { deepDiagnosticsEnabled },
                    onProjectionReadinessChanged = ::onCcProjectionReadyChanged,
                ),
            )
        if (failure != null) {
            logDiagnostic(
                level = Log.WARN,
                event = "projection.prepare",
                component = "controlCenterProjection",
                state = "unavailable",
                "source" to source,
                "reason" to failure.reason,
                "fallback" to "native-qs-fake",
            )
        }
        return failure?.reason
    }

    // Native CC scene authority gates Home, independently of the
    // QS_FAKE projection's readiness. A local failure cannot release
    // Home while CC remains expanded.
    private fun reconcileCcHomeAuthority(source: String) {
        val yielded = CcHomeHandoffPolicy.yieldToNativePanel(
            nativePanelVisible = controlCenterSceneVisible,
            nativeExpansion = ccExpansion,
            nativeZeroAwaitingCommit = ccNativeZeroAwaitingCommit,
        )
        val changed = yielded != ccHomeYieldedToPanel
        ccHomeYieldedToPanel = yielded
        HomeRenderSession.onControlCenterAuthorityChanged(!yielded)
        // The FAKE native lifetime and Guiyuan FAKE visual lifetime differ:
        // native CC may stay visible after fraction zero. Keep its ignored
        // slots until native hidden, but never paint two Guiyuan owners once
        // a live Home projection can draw.
        CcRenderSession.setPanelVisualOwner(
            yielded || !HomeRenderSession.canDrawHome(),
        )
        if (changed) {
            // One record per actual ownership edge, even if detailed diagnostics
            // were not active during the short native-return interval.
            logDiagnostic(
                level = Log.INFO,
                event = "presentation.handoff",
                component = "controlCenterProjection",
                state = if (yielded) "cc-owner" else "home-owner",
                "source" to source,
                "nativeVisible" to controlCenterSceneVisible,
                "nativeFraction" to ccExpansion,
                "nativeZeroAwaitingCommit" to ccNativeZeroAwaitingCommit,
                "projectionReady" to ccProjectionReadyForHandoff,
                "homeOverlayShown" to HomeRenderSession.isOverlayShown(),
                "homeVisibility" to HomeRenderSession.visibilityWitness(),
                "homeClaimed" to SysUiPresentationOwner.homeClaimed(),
                "homeCarrierShown" to SysUiPresentationOwner.homeCarrierVisible(),
                "ccFakeVisual" to CcRenderSession.visualState(),
                "ccTransitionVisual" to CcTransitionOwner.visualState(),
                "ccNativeVisual" to SysUiCcSource.nativeVisualState(),
            )
        }
    }

    private fun onCcProjectionReadyChanged(ready: Boolean) {
        CcTransitionOwner.onProjectionReadinessChanged(ready)
        if (!controlCenterSceneVisible) return
        ccProjectionReadyForHandoff = ready
        reconcileCcHomeAuthority("projection-readiness")
    }

    private fun onCcRuntimeFailure(error: Throwable) {
        if (retiredForHotReload) return
        val cleanupFailures = mutableListOf<String>()
        fun safely(step: String, block: () -> Unit) {
            try {
                block()
            } catch (cleanupError: Throwable) {
                SysUiPresentationRuntime.throwIfFatal(cleanupError)
                cleanupFailures += step + ":" + cleanupError.javaClass.simpleName
            }
        }

        if (keyguardCcLeaseActive) {
            safely("lease") {
                releaseKeyguardCcLease(
                    source = "panel-runtime-failure",
                    reconcileReadiness = false,
                )
            }
        }
        controlCenterSceneEligible = false
        ccProjectionReadyForHandoff = false
        controlCenterSourceScene = SourceScene.UNKNOWN
        safely("source-scene") {
            SysUiPresentationOwner.updateCcSourceScene(SourceScene.UNKNOWN)
        }
        safely("transition-eligibility") {
            CcTransitionOwner.setSceneEligible(false)
        }
        safely("transition-detach") {
            CcTransitionOwner.detach("panel-runtime-failure")
        }
        safely("render-eligibility") {
            CcRenderSession.setSceneEligible(false)
        }
        safely("home-authority") {
            reconcileCcHomeAuthority("panel-runtime-failure")
        }
        if (!SysUiPresentationOwner.ccReleased()) {
            cleanupFailures += "control-center-retirement-pending"
        }
        if (cleanupFailures.isNotEmpty()) {
            onPresentationCallbackFailure("panel-release-incomplete", error)
        }
        safely("error-report") {
            logDiagnostic(
                level = Log.ERROR,
                event = "runtime.callback",
                component = "panelTransition",
                state =
                    if (cleanupFailures.isEmpty()) "fallback-requested" else "cleanup-incomplete",
                "reason" to (error.message ?: error.javaClass.simpleName),
                "fallback" to
                    if (cleanupFailures.isEmpty()) "native-control-center" else "unconfirmed",
                "cleanupFailures" to
                    cleanupFailures.takeIf { it.isNotEmpty() }?.joinToString(","),
            )
            log(Log.ERROR, TAG, "Panel transition runtime callback failed", error)
        }
    }

    private fun installBatteryStateSource(
        classLoader: ClassLoader,
        source: String,
    ) {
        runCatching {
            SysUiBatteryRuntime.attach(
                module = this,
                classLoader = classLoader,
                sinks = SysUiBatterySource.Sinks(
                    onRuntimeFailure = { source, error ->
                        onPresentationCallbackFailure("battery-" + source, error)
                    },
                    onBatteryState = { state ->
                        val trace = beginRenderTrace("battery")
                        val previousCharging = StatusStateStore.snapshot().battery?.charging
                        PerformanceOwnedWorkCounters.observeStateReceipt(StateReceiptSource.BATTERY) {
                            StatusStateStore.updateBattery(state)
                        }?.let { snapshot ->
                            if (detailedDiagnosticsEnabled && previousCharging != state.charging) {
                                logDiagnostic(
                                    level = Log.INFO,
                                    event = "battery.stateCommitted",
                                    component = "batteryState",
                                    state = if (state.charging) "charging" else "not-charging",
                                    "semantic" to (state.semanticState?.name ?: "unavailable"),
                                    "commitElapsedRealtimeMs" to SystemClock.elapsedRealtime(),
                                )
                            }
                            onCombinedStateChanged(
                                snapshot = snapshot,
                                trace = markStateCommitted(trace),
                            )
                        }
                    },
                    onChargingIconResource = { resourceId ->
                        val trace = beginRenderTrace("battery-charging-glyph")
                        StatusStateStore.updateBatteryChargingIcon(resourceId)
                            ?.let { snapshot ->
                                onCombinedStateChanged(
                                    snapshot = snapshot,
                                    trace = markStateCommitted(trace),
                                )
                            }
                    },
                    onEvent = if (BuildConfig.RUNTIME_DIAGNOSTICS) ::logRuntimeEvent else null,
                    isDetailedDiagnosticsEnabled = { detailedDiagnosticsEnabled },
                ),
            )
        }.onSuccess { hooks ->
            val ready = hooks == SysUiBatterySource.HOOK_COUNT
            logDiagnostic(
                level = if (ready) Log.INFO else Log.WARN,
                event = "source.install",
                component = "batteryState",
                state = if (ready) "ready" else "partial",
                "hooks" to hooks,
                "expectedHooks" to SysUiBatterySource.HOOK_COUNT,
                "source" to source,
                "authority" to
                    "MiuiBatteryMeterIconView.getProgressStatus() via " +
                    "BatteryController callbacks",
            )
        }.onFailure { error ->
            SysUiHotReload.rethrowFatal(error)
            logDiagnostic(
                level = Log.ERROR,
                event = "source.install",
                component = "batteryState",
                state = "error",
                "reason" to (error.message ?: error.javaClass.simpleName),
                "hooks" to SysUiBatterySource.failedInstallHookCount,
                "source" to source,
            )
            log(Log.ERROR, TAG, "Battery state source installation failed", error)
        }
    }

    private fun installPresentationSources(
        classLoader: ClassLoader,
        source: String,
    ) {
        runCatching {
            SysUiPresentationRuntime.attach(
                module = this,
                classLoader = classLoader,
                sinks = SysUiPresentationRuntime.Sinks(
                    onTintState = ::onTintStateUpdate,
                    onSceneState = ::onSceneStateUpdate,
                    onMobileTypeChanged = { drawable ->
                        refreshMobilePresentation(
                            trace = beginRenderTrace("mobileType"),
                            pendingMobileTypeDrawable = drawable,
                        )
                    },
                    onRuntimeFailure = ::onPresentationCallbackFailure,
                    keyguard = SysUiPresentationRuntime.KeyguardSinks(
                        onAodState = ::onKeyguardAodStateUpdate,
                        onRuntimeFailure = { source, error ->
                            onKeyguardSourceRuntimeFailure("keyguard-" + source, error)
                        },
                        onFullAodStarted = ::onFullAodStarted,
                        onFullAodCommitted = ::onFullAodCommitted,
                        onIconTransition = ::onKeyguardIconTransition,
                    ),
                ),
                onEvent = if (BuildConfig.RUNTIME_DIAGNOSTICS) ::logRuntimeEvent else null,
                isDetailedDiagnosticsEnabled = { deepDiagnosticsEnabled },
            )
        }.onSuccess { result ->
            logDiagnostic(
                level =
                    if (result.tintReady && result.sceneReady && result.mobileTypeReady) {
                        Log.INFO
                    } else {
                        Log.WARN
                    },
                event = "source.install",
                component = "presentationRuntime",
                state =
                    if (result.tintReady && result.sceneReady && result.mobileTypeReady) {
                        "ready"
                    } else {
                        "partial"
                    },
                "tintHooks" to result.tintHooks,
                "tintFailure" to result.tintFailure,
                "sceneHooks" to result.sceneHooks,
                "sceneFailure" to result.sceneFailure,
                "mobileTypeHooks" to result.mobileTypeHooks,
                "mobileTypeFailure" to result.mobileTypeFailure,
                "keyguardAodHooks" to result.keyguardAodHooks,
                "keyguardAodReady" to result.keyguardAodReady,
                "keyguardFullAodHooks" to result.keyguardFullAodHooks,
                "keyguardFullAodReady" to result.keyguardFullAodReady,
                "keyguardStatusIconHooks" to result.keyguardStatusIconHooks,
                "keyguardStatusIconReady" to result.keyguardStatusIconReady,
                "source" to source,
            )
            if (result.keyguardAodReady) {
                SysUiKeyguardHostResolver.current()?.let { resolution ->
                    onKeyguardHostResolution(
                        resolution = resolution,
                        source = "aod-authority-ready",
                    )
                }
            }
        }.onFailure { error ->
            SysUiHotReload.rethrowFatal(error)
            logDiagnostic(
                level = Log.ERROR,
                event = "source.install",
                component = "presentationRuntime",
                state = "error",
                "reason" to (error.message ?: error.javaClass.simpleName),
                "tintCleanupRemainingHooks" to SysUiTintSource.failedInstallHookCount,
                "source" to source,
            )
            log(Log.ERROR, TAG, "Presentation runtime source installation failed", error)
        }
    }

    private fun refreshMobilePresentation(
        trace: RuntimeRenderTrace? = null,
        pendingMobileTypeDrawable: Drawable? = null,
        forceRefresh: Boolean = false,
        forceFontReport: Boolean = false,
    ) {
        val resolved =
            NativePresentationResolver.resolve(
                state = StatusStateStore.snapshot(),
                pendingMobileTypeDrawable = pendingMobileTypeDrawable,
            )
        val font = reportFontAxis(resolved.networkType, force = forceFontReport)
        val presentation = resolved.copy(
            networkType = resolved.networkType?.let { type ->
                type.copy(
                    typeface = font?.face ?: type.typeface,
                    fontPath = type.fontPath.takeIf { font?.face === type.typeface },
                    weight = font?.weight,
                )
            },
            mobileFont = font,
        )
        val changed =
            PresentationStore.updateMobilePresentation(presentation)
        val recoveryCompleted =
            StatusStateStore.completeMobileRecoveryIfReady(
                preferredSubscriptionId = presentation.effectiveDataSubscriptionId ?: -1,
                mobileTypeReady = presentation.networkType != null,
                mobileDataEnabled =
                    PresentationStore
                        .snapshot()
                        .connectivity
                        .mobileDataEnabled,
            )
        if (changed != null || recoveryCompleted != null || forceRefresh) {
            val presentationTrace =
                if (changed != null || recoveryCompleted != null) {
                    markPresentationCommitted(trace)
                } else {
                    trace
                }
            if (detailedDiagnosticsEnabled && changed != null) {
                val platformIds = presentation.platformActiveSubscriptionIds?.sorted()
                val mobile = StatusStateStore.snapshot().mobile
                logDiagnostic(
                    level = Log.INFO,
                    event = "presentation.resolve",
                    component = "mobilePresentation",
                    state = "ready",
                    "mode" to presentation.mode.name,
                    "boundRoots" to presentation.boundRoots,
                    "activeBoundRoots" to presentation.activeBoundRoots,
                    "visibleRoots" to presentation.visibleRoots,
                    "activeSubAuthority" to presentation.activeSubscriptionAuthority,
                    "activeSubIds" to presentation.activeSubscriptionIds.joinToString(","),
                    "platformSubIds" to platformIds?.joinToString(","),
                    "platformSignals" to platformIds?.joinToString(",") { id ->
                        val signal = mobile[id]?.signal
                        val level = when (signal) {
                            is SignalStrength.Level -> signal.value.toString()
                            SignalStrength.Unknown -> "unknown"
                            SignalStrength.Unavailable -> "unavailable"
                            null -> "missing"
                        }
                        "$id:$level"
                    },
                    "simSlots" to presentation.slotSubscriptionIds
                        .toSortedMap().entries.joinToString(",") { (slot, id) -> "$slot:$id" },
                    "presentationRootSubId" to presentation.presentationRootSubscriptionId,
                    "effectiveDataSubId" to presentation.effectiveDataSubscriptionId,
                    "networkTypeSubId" to presentation.networkTypeSubscriptionId,
                    "networkType" to presentation.networkType?.label,
                    "enhanced" to presentation.networkType?.enhanced,
                    "networkTypeSource" to presentation.networkType?.source?.name,
                    "nativeMobileReplacementReady" to presentation.nativeMobileReplacementReady,
                )
            }
            if (detailedDiagnosticsEnabled && recoveryCompleted != null) {
                logDiagnostic(
                    level = Log.INFO,
                    event = "mobile.recovery",
                    component = "network",
                    state = "ready",
                    "effectiveDataSubId" to presentation.effectiveDataSubscriptionId,
                    "networkType" to presentation.networkType?.label,
                )
            }
            onPresentationStateChanged(
                presentationTrace,
            )
        }
    }

    private fun reportFontAxis(
        networkType: NativePresentationResolver.NetworkType?,
        force: Boolean = false,
    ): NativeMobileFont? {
        val host = SysUiHostRegistry.current() as? View ?: return null
        val face = networkType?.typeface
        val coverage = NativeFontInputEvidence.mobileCoverage(networkType?.label.orEmpty())
        val batteryFont = SysUiBatterySource.readHostNumberFont(host)
        val batteryFace = batteryFont?.first
        val configuration = host.resources.configuration.hashCode()
        val selection = VisualPrefsOwner.current().typography
        val sameHost = !force && reportedFontHost === host &&
            reportedFontConfiguration == configuration && reportedFontSelection == selection
        val sameMobile = sameHost && reportedFont == face &&
            reportedFontSource == networkType?.source &&
            reportedFontPath == networkType?.fontPath && reportedFontCoverage == coverage
        val sameBattery = sameHost && reportedBatteryFont == batteryFace &&
            reportedBatteryFontPath == batteryFont?.second
        val wifiReport = wifiStandardFontReport(selection)
        val sameWifi = reportedWifiStandard == wifiReport
        if (sameMobile && sameBattery && sameWifi && fontAxisReported) return reportedMobileFont
        if (!sameWifi) {
            logDiagnostic(
                level = Log.INFO,
                event = "font.selection",
                component = "wifiStandardFont",
                state = when (wifiReport.state) {
                    NativeFontAxis.State.Pending -> "pending"
                    NativeFontAxis.State.Unavailable -> "unavailable"
                    else -> "ready"
                },
                "method" to wifiReport.method?.name,
                "family" to wifiReport.family?.name,
                "nativeWeight" to wifiReport.nativeWeight,
                "source" to if (StatusStateStore.snapshot().wifiStandard.style?.typography?.selection == selection)
                    "native-text-view" else "native-setter",
            )
        }
        // A live face without a verified file must not borrow the static font's axis.
        val mobileSource = when {
            sameMobile -> null
            face != null -> face to networkType?.fontPath
            // No live mobile glyph exists on Wi-Fi; only then use SystemUI's setter.
            // A present TextView/Drawable with no observed face cannot borrow its axis.
            networkType == null -> NativeMobileTypePresentation.systemMobileFont(host.context)
            else -> null
        }

        val mobileFileAxis = NativeFontInputEvidence.fileAxis(mobileSource?.second, selection.mode)
        val mobileFont = if (sameMobile) reportedMobileFont else {
            NativeFontWeightProbe.mobile(mobileSource?.first, coverage, selection, mobileFileAxis)
        }
        val batteryPath = batteryFont?.second
        val selectedBattery = if (sameBattery) {
            SysUiBatterySource.currentNumberFont()?.font
        } else {
            val fileAxis = if (!sameMobile && batteryPath != null && batteryPath == mobileSource?.second) {
                mobileFileAxis
            } else {
                NativeFontInputEvidence.fileAxis(batteryPath, selection.mode)
            }
            NativeFontWeightProbe.battery(batteryFace, selection, fileAxis)
        }
        SysUiBatterySource.setNumberFont(host, selectedBattery)
        // Cache the selected sources independently of broadcast delivery.
        reportedFont = face
        reportedFontSource = networkType?.source
        reportedFontPath = networkType?.fontPath
        reportedFontCoverage = coverage
        reportedMobileFont = mobileFont
        reportedBatteryFont = batteryFace
        reportedBatteryFontPath = batteryPath
        reportedWifiStandard = wifiReport
        reportedFontHost = host
        reportedFontConfiguration = configuration
        reportedFontSelection = selection
        fontAxisReported = false
        if (BuildConfig.RUNTIME_DIAGNOSTICS && detailedDiagnosticsEnabled && (!sameMobile || !sameBattery)) {
            logDiagnostic(
                level = Log.INFO,
                event = "font.selection",
                component = "nativeTypography",
                "mobileSource" to if (face != null) "live" else if (mobileFont != null) "native-default" else "unavailable",
                "mobileMethod" to (mobileFont?.weight?.method?.name ?: "unchanged"),
                "mobileWeightSupport" to mobileFont?.weight?.support,
                "mobileFamily" to mobileFont?.family?.name,
                "batteryMethod" to (selectedBattery?.weight?.method?.name ?: "unchanged"),
                "batteryWeightSupport" to selectedBattery?.weight?.support,
                "batteryFamily" to selectedBattery?.family?.name,
                "requestedFamily" to selection.family.name,
                "requestedMethod" to selection.mode.name,
            )
        }
        val intent = NativeFontAxis.putReports(
            Intent(NativeFontAxis.ACTION).setClassName("com.chaners.guiyuan", NativeFontAxis.RECEIVER),
            selection,
            mobileFont?.report() ?: NativeFontAxis.Report(),
            selectedBattery?.report() ?: NativeFontAxis.Report(),
            wifiReport,
        )
        runCatching {
            val options = BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle()
            host.context.sendBroadcast(intent, null, options)
        }.onSuccess {
            fontAxisReported = true
        }.onFailure { error ->
            SysUiHotReload.rethrowFatal(error)
            Log.w(TAG, "Unable to report verified native font axes", error)
        }
        return mobileFont
    }

    private fun onCombinedStateChanged(
        snapshot: StatusStateStore.Snapshot,
        trace: RuntimeRenderTrace? = null,
    ) {
        HomeRenderSession.onState(snapshot, trace)
        KeyguardRenderSession.onState(snapshot)
        CcRenderSession.onState(snapshot)
    }

    private fun onPresentationStateChanged(trace: RuntimeRenderTrace? = null) {
        HomeRenderSession.onPresentationStateChanged(trace)
        KeyguardRenderSession.onPresentationStateChanged()
        CcRenderSession.onPresentationStateChanged()
        refreshStatusIconObservation("presentation")
    }

    private fun refreshStatusIconObservation(source: String) {
        NativeStatusObserver.refreshObservation(source)
        // Reuse the existing Home observation boundary after native layout changes.
        SysUiNetworkSource.seedRestoredWifiStandard()?.let { publishWifiStandard(it, "wifiStandardLayout") }
    }

    private fun wifiStandardFontReport(selection: FontSelection): NativeFontAxis.Report {
        val live = StatusStateStore.snapshot().wifiStandard.style?.typography
            ?.takeIf { it.selection == selection }
        if (live != null) return live.report()
        val host = SysUiHostRegistry.current() as? View ?: return NativeFontAxis.Report()
        return WifiStandardNativeStyle.systemTypography(host.context, selection)?.report()
            ?: NativeFontAxis.Report(NativeFontAxis.State.Unavailable)
    }

    private fun publishWifiStandard(standard: com.chaners.guiyuan.xposed.network.WifiStandardState, source: String) {
        val before = StatusStateStore.snapshot().wifiStandard
        val snapshot = StatusStateStore.updateWifiStandard(standard) ?: return
        if (before.raw != standard.raw || before.system != standard.system ||
            (before.style?.placement != null) != (standard.style?.placement != null) ||
            (before.style != null) != (standard.style != null)
        ) {
            logDiagnostic(
                level = Log.INFO,
                event = "source.observe",
                component = "wifiStandard",
                state = if (standard.hasNumberAndPlacementEvidence)
                    "ready" else "partial",
                "raw" to standard.raw,
                "system" to standard.system,
                "font" to (standard.style != null),
                "placement" to (standard.style?.placement != null),
                "source" to source,
            )
        }
        val report = wifiStandardFontReport(VisualPrefsOwner.current().typography)
        if (report != reportedWifiStandard) {
            reportFontAxis(PresentationStore.snapshot().mobilePresentation?.networkType)
        }
        onCombinedStateChanged(snapshot, markStateCommitted(beginRenderTrace(source)))
    }

    private fun onStatusPresentationChanged(
        state: PresentationStore.StatusIconPresentation,
    ) {
        val trace = beginRenderTrace("statusIcons")
        val changed =
            PresentationStore.updateStatusIcons(state)

        HomeRenderSession.onStatusIconTintUpdate(
            state.appliedTint,
        )
        KeyguardRenderSession.onPresentationStateChanged()
        CcRenderSession.onPresentationStateChanged()

        if (changed != null) {
            val presentationTrace = markPresentationCommitted(trace)
            HomeRenderSession.onPresentationStateChanged(
                presentationTrace,
            )
            if (detailedDiagnosticsEnabled) {
                logDiagnostic(
                    level = Log.INFO,
                    event = "presentation.resolve",
                    component = "statusIcons",
                    state = "ready",
                    "tint" to
                        (
                            state.appliedTint?.let(::tintHexDigits)
                                ?: "none"
                        ),
                    "noSimVisible" to state.noSimVisible,
                    "noSimPackage" to state.noSimIcon?.packageName,
                    "noSimResId" to state.noSimIcon?.resourceId,
                )
            }
        } else {
            // A previous delivery may have committed the store before renderer failure.
            HomeRenderSession.onPresentationStateChanged()
        }
    }

    private fun onTintStateUpdate(update: SysUiTintSource.TintUpdate) {
        KeyguardRenderSession.onTintUpdate(update)
        HomeRenderSession.onTintUpdate(update)
        CcRenderSession.onTintUpdate(update)
    }

    private fun onFullAodStarted() {
        if (failNativeGate.suspended) return
        val settings = FeaturePrefsOwner.current()
        val homeOwnedAtStart =
            SysUiPresentationOwner
                .homeSlots()
                .isNotEmpty()
        val homeCarrierVisibleAtStart =
            SysUiPresentationOwner
                .homeCarrierVisible()

        if (
            SceneAodBoundaryPolicy.shouldArmHomeNativeAodFallbackCandidate(
                featureEnabled = settings.enabled,
                keyguardEnabled = settings.keyguard,
                aodEnabled = settings.aod,
                homePresentationOwned = homeOwnedAtStart,
                homeOriginConfirmed =
                    homeCarrierVisibleAtStart &&
                        steadyStatusSourceScene == SourceScene.HOME,
            )
        ) {
            homeAodFallback = HomeAodFallback.CANDIDATE
        }
        homeAodOriginPending =
            settings.enabled &&
                steadyStatusSourceScene == SourceScene.HOME &&
                stableFamilyScene ==
                    ScenePolicy.StableKeyguardAodScene.UNKNOWN &&
                homeOwnedAtStart &&
                (settings.keyguard || settings.aod)
        val boundaryPending =
            SysUiPresentationRuntime.keyguardStatusIconReady &&
                stableFamilyScene !=
                    ScenePolicy.StableKeyguardAodScene.UNKNOWN &&
                settings.keyguard != settings.aod
        aodWindow =
            AodWindow.Running(
                boundaryPending = boundaryPending,
                homeOwnedAtStart = homeOwnedAtStart,
            )

        logDiagnostic(
            level = Log.INFO,
            event = "aod.targetWindow",
            component = "keyguardAod",
            state = if (boundaryPending) "pending" else "observation-only",
            "source" to "animateFullAod:before",
            "visualBoundaryAuthority" to
                if (SysUiPresentationRuntime.keyguardStatusIconReady) {
                    "native-animateIconContainer"
                } else {
                    "status-icons-alpha-fallback"
                },
            "homeOriginLatched" to homeAodOriginPending,
            "homeNativeAodFallbackCandidate" to (homeAodFallback == HomeAodFallback.CANDIDATE),
            "homeNativeAodFallbackActive" to (homeAodFallback == HomeAodFallback.ACTIVE),
            "homePresentationOwnedAtStart" to homeOwnedAtStart,
            "homeCarrierVisibleAtStart" to homeCarrierVisibleAtStart,
        )
        if (deepDiagnosticsEnabled) {
            val host =
                (SysUiKeyguardHostResolver.current()
                    as? SysUiKeyguardHostResolver.ResolveResult.Ready)?.host
            logDiagnostic(
                level = Log.INFO,
                event = "aod.nativeSleepLinkage",
                component = "keyguardAod",
                state = "sampled",
                "source" to "animateFullAod:before",
                "native" to host?.let(SysUiSleepLinkageDiagnostic::read),
            )
        }
    }

    private fun onFullAodCommitted() {
        if (failNativeGate.suspended) return
        val running = aodWindow as? AodWindow.Running
        val boundaryPending = running?.boundaryPending == true
        val homeOwnedAtStart = running?.homeOwnedAtStart == true
        val settings = FeaturePrefsOwner.current()
        val resolution = SysUiKeyguardHostResolver.current()
        val target =
            (resolution as? SysUiKeyguardHostResolver.ResolveResult.Ready)
                ?.host
                ?.let { resolved ->
                    SysUiKeyguardNativeSignals.nativeToLockScreenTarget(resolved)
                }

        val holdNativeBattery =
            (resolution as? SysUiKeyguardHostResolver.ResolveResult.Ready)
                ?.host
                ?.let { holdKeyguardForAodBattery(it, settings) } == true
        aodWindow =
            if (target != null && (boundaryPending || holdNativeBattery)) {
                AodWindow.Waiting(target, boundaryPending)
            } else {
                null
            }
        if (target != false) {
            homeAodOriginPending = false
            homeAodTargetPrearmPending = false
            homeAodFallback = HomeAodFallback.NONE
        }

        logDiagnostic(
            level = if (target != null) Log.INFO else Log.WARN,
            event = "aod.target",
            component = "keyguardAod",
            state =
                when (target) {
                    true -> "keyguard"
                    false -> "aod"
                    null -> "unavailable"
                },
            "source" to "animateFullAod:after",
            "authority" to "native-mToLockScreen",
            "visualBoundaryPending" to (aodWindow?.boundaryPending == true),
            "homeOriginLatched" to homeAodOriginPending,
            "homeNativeAodFallbackCandidate" to (homeAodFallback == HomeAodFallback.CANDIDATE),
            "homeNativeAodFallbackActive" to (homeAodFallback == HomeAodFallback.ACTIVE),
        )

        val releaseTransientHomeKeyguard =
            ScenePolicy.shouldReleaseTransientHomeKeyguardForDisabledAod(
                settings = settings,
                homeNativeAodFallbackCandidate =
                    (homeAodFallback == HomeAodFallback.CANDIDATE),
                homePresentationOwnedAtFullAodStart = homeOwnedAtStart,
                nativeToLockScreenTarget = target,
            )
        if (releaseTransientHomeKeyguard) {
            homeAodFallback = HomeAodFallback.ACTIVE
            homeAodOriginPending = false
            homeAodTargetPrearmPending = false
            clearBoundaryHandoff()
            deactivateKeyguardRuntime("home-aod-disabled-target")
            logDiagnostic(
                level = Log.INFO,
                event = "aod.homeTransientKeyguard",
                component = "keyguardPresentation",
                state = "released",
                "source" to "animateFullAod:after",
                "target" to "native-aod",
                "authority" to
                    "home-full-aod-candidate+home-owner+native-mToLockScreen",
            )
        }

        (resolution as? SysUiKeyguardHostResolver.ResolveResult.Ready)?.let { ready ->
            // A reverse target must reacquire AOD peers even without an icon boundary.
            if (target == false) syncAodPeers(ready.host, target)
            if (!releaseTransientHomeKeyguard) {
                armBoundaryHandoff(
                    resolution = ready,
                    nativeToLockScreenTarget = target,
                    source = "animateFullAod:after",
                    visualBoundaryReached = false,
                )
            }
            val prearmed =
                armHomeAodPrearm(
                    resolution = ready,
                    nativeToLockScreenTarget = target,
                    source = "animateFullAod:after",
                )
            if (
                homeAodOriginPending &&
                target == false &&
                !prearmed
            ) {
                onKeyguardHostResolution(
                    resolution = ready,
                    source = "home-aod-origin:animateFullAod:after",
                )
            }
        }
    }

    private fun onKeyguardIconTransition() {
        val resolution =
            SysUiKeyguardHostResolver.current()
                as? SysUiKeyguardHostResolver.ResolveResult.Ready
                ?: run {
                    // Missing host invalidates the start snapshot as well as the boundary.
                    aodWindow =
                        when (val state = aodWindow) {
                            is AodWindow.Running ->
                                state.copy(
                                    boundaryPending = false,
                                    homeOwnedAtStart = false,
                                )
                            is AodWindow.Waiting -> null
                            null -> null
                        }
                    homeAodFallback = HomeAodFallback.NONE
                    homeAodOriginPending = false
                    homeAodTargetPrearmPending = false
                    return
                }
        val aodState =
            SysUiKeyguardAodSource.currentState(resolution.host.battery)
        val target =
            SysUiKeyguardNativeSignals.nativeToLockScreenTarget(resolution.host)

        val prearmed =
            armHomeAodPrearm(
                resolution = resolution,
                nativeToLockScreenTarget = target,
                source = "animateIconContainer",
            )
        if (
            homeAodOriginPending &&
            target == false &&
            !prearmed
        ) {
            onKeyguardHostResolution(
                resolution = resolution,
                source = "home-aod-origin:animateIconContainer",
            )
        }

        // Native icon motion can occur before a stable-family boundary is recorded.
        syncAodPeers(resolution.host, target)
        if (aodWindow?.boundaryPending != true) {
            return
        }

        val nativeState =
            if (deepDiagnosticsEnabled) {
                SysUiKeyguardAodSource.nativeState(resolution.host.battery)
            } else {
                null
            }
        val eligible = target != null
        logDiagnostic(
            level = if (eligible) Log.INFO else Log.WARN,
            event = "aod.visualBoundary",
            component = "keyguardAod",
            state = if (eligible) "ready" else "ignored",
            "source" to "animateIconContainer",
            "target" to
                when (target) {
                    true -> "keyguard"
                    false -> "aod"
                    null -> "unavailable"
                },
            "isAodAnimate" to aodState?.isAodAnimate,
            "cachedToAod" to aodState?.toAod,
            "nativeToAod" to nativeState?.toAod,
            "nativeIsAodAnimate" to nativeState?.isAodAnimate,
            "cacheMatchesNative" to
                if (aodState != null && nativeState != null) {
                    aodState == nativeState
                } else {
                    null
                },
            "statusIconsAlpha" to
                SysUiKeyguardNativeSignals.statusIconsPresentationAlpha(
                    resolution.host,
                ),
            "authority" to "native-status-icon-animation",
        )
        if (deepDiagnosticsEnabled) {
            logDiagnostic(
                level = Log.INFO,
                event = "aod.visibleLayers",
                component = "keyguardAod",
                state = "sampled",
                "source" to "animateIconContainer",
                "targetToLockScreen" to target,
                "familyVisual" to KeyguardRenderSession.visualState(),
                "ccFakeVisual" to CcRenderSession.visualState(),
                "ccTransitionVisual" to CcTransitionOwner.visualState(),
                "ccNativeVisual" to SysUiCcSource.nativeVisualState(),
                "nativeSleepLinkage" to
                    SysUiSleepLinkageDiagnostic.read(resolution.host),
                "nativeKeyguardShown" to resolution.host.host.isShown,
                "nativeStatusShown" to resolution.host.statusIcons.isShown,
                "nativeStatusAlpha" to resolution.host.statusIcons.alpha,
                "nativeSystemShown" to resolution.host.systemIcons.isShown,
                "homeCombinedShown" to HomeRenderSession.isOverlayShown(),
                "homeCarrierShown" to SysUiPresentationOwner.homeCarrierVisible(),
                "ccVisible" to controlCenterSceneVisible,
            )
        }
        if (!eligible) return

        KeyguardRenderSession.onNativeIconTransition(toLockScreen = target == true)
        val visualOnlyIncomingKeyguard =
            armBoundaryHandoff(
                resolution = resolution,
                nativeToLockScreenTarget = target,
                source = "status-icon-animation",
                visualBoundaryReached = true,
            )
        if (!visualOnlyIncomingKeyguard) {
            onKeyguardHostResolution(
                resolution = resolution,
                source = "status-icon-animation",
                fullAodVisualBoundary = true,
            )
        }
        clearAodBoundary()
    }

    private fun syncAodPeers(
        host: SysUiKeyguardHostResolver.ResolvedHost,
        target: Boolean?,
    ) {
        val settings = FeaturePrefsOwner.current()
        when (
            SceneAodBoundaryPolicy.aodPeerAction(
                enabled = settings.enabled,
                keyguardEnabled = settings.keyguard,
                aodEnabled = settings.aod,
                aodClaimed = SysUiPresentationOwner.aodClaimed(host),
                nativeToLockScreenTarget = target,
            )
        ) {
            ScenePolicy.AodPeerAction.RELEASE ->
                SysUiPresentationOwner.onAodIconTransition(host, toLockScreen = true)
            ScenePolicy.AodPeerAction.RECLAIM ->
                SysUiPresentationOwner.onAodIconTransition(host, toLockScreen = false)
            ScenePolicy.AodPeerAction.NONE -> Unit
        }
    }

    private fun clearAodBoundary() {
        // The visual boundary can finish before animateFullAod itself does.
        aodWindow =
            when (val state = aodWindow) {
                is AodWindow.Running -> state.copy(boundaryPending = false)
                is AodWindow.Waiting -> state.copy(boundaryPending = false)
                null -> null
            }
    }

    private fun armBoundaryHandoff(
        resolution: SysUiKeyguardHostResolver.ResolveResult.Ready,
        nativeToLockScreenTarget: Boolean?,
        source: String,
        visualBoundaryReached: Boolean,
    ): Boolean {
        if (boundaryHandoff != null) {
            if (nativeToLockScreenTarget == true) {
                if (visualBoundaryReached) {
                    onBoundaryVisualReady(source)
                }
                return true
            }
            clearBoundaryHandoff()
        }

        val settings = FeaturePrefsOwner.current()
        val eligible =
            ScenePolicy.shouldUseKeyguardBoundaryVisualHandoff(
                settings = settings,
                lastStableFamilyScene = stableFamilyScene,
                nativeToLockScreenTarget = nativeToLockScreenTarget,
                homeNativeAodFallbackActive = (homeAodFallback == HomeAodFallback.ACTIVE),
            )
        if (!eligible) return false

        beginBoundaryHandoff(
            resolution = resolution,
            source = source,
            visualBoundaryReached = visualBoundaryReached,
        )
        return boundaryHandoff != null
    }

    private fun beginBoundaryHandoff(
        resolution: SysUiKeyguardHostResolver.ResolveResult.Ready,
        source: String,
        visualBoundaryReached: Boolean,
    ) {
        val settings = FeaturePrefsOwner.current()
        val statusIconsAlphaAtArm =
            SysUiKeyguardNativeSignals.statusIconsPresentationAlpha(
                resolution.host,
            )
        val battery = resolution.host.battery
        val nativeAod = SysUiKeyguardAodSource.nativeState(battery)
        val batteryWidth = battery.width
        val carrierWidth = resolution.host.batteryCarrier.width
        val nativeAodLayout =
            nativeAod?.toAod == true &&
                SysUiKeyguardAodSource.usesAnimatedBatteryMode(battery) &&
                batteryWidth > carrierWidth &&
                carrierWidth > 0
        val visualHandoffEligible =
            ScenePolicy.shouldUseKeyguardBoundaryVisualHandoff(
                settings = settings,
                lastStableFamilyScene = stableFamilyScene,
                nativeToLockScreenTarget =
                    SysUiKeyguardNativeSignals.nativeToLockScreenTarget(resolution.host),
                homeNativeAodFallbackActive = (homeAodFallback == HomeAodFallback.ACTIVE),
            )
        val precommit = ScenePolicy.shouldPrecommitKeyguardBoundaryLayout(
            visualHandoffEligible = visualHandoffEligible,
            statusIconsPresentationAlpha = statusIconsAlphaAtArm,
            nativeAodLayout = nativeAodLayout,
        )
        if (!precommit && deepDiagnosticsEnabled) {
            logDiagnostic(
                level = Log.INFO,
                event = "aod.geometry",
                component = "keyguardPresentation",
                state = "visual-only",
                "source" to source,
                "geometry" to SysUiKeyguardHostProbe.boundaryGeometry(resolution.host),
            )
        }
        boundaryHandoff =
            BoundaryHandoff(
                precommit = precommit,
                visualReady = visualBoundaryReached,
                visibleAtArm =
                    precommit && nativeAodLayout && statusIconsAlphaAtArm == 1f,
            )

        val attached =
            attachKeyguardRenderer(
                resolved = resolution.host,
                source = source + ":visual-only",
            )
        if (!attached) {
            clearBoundaryHandoff()
            return
        }
        logDiagnostic(
            level = Log.INFO,
            event = "aod.visualHandoff",
            component = "keyguardPresentation",
            state = "armed",
            "source" to source,
            "nativeLayoutOwnership" to
                if (precommit) {
                    "precommit-before-reveal"
                } else {
                    "deferred-until-stable"
                },
            "nativeVisualMask" to "clipBounds",
            "renderer" to "keyguard-combined",
            "statusIconsAlphaAtArm" to statusIconsAlphaAtArm,
            "nativeAodLayout" to nativeAodLayout,
            "nativeLifecycleAuthority" to "status-icons-presentation-alpha",
        )
    }

    private fun precommitBoundaryLayout(source: String) {
        val handoff = boundaryHandoff ?: return
        if (!handoff.precommit) return
        when (
            val result =
                SysUiPresentationOwner.commitKeyguardDeferredLayoutOwnership()
        ) {
            is SysUiPresentationOwner.Result.Active -> {
                onBoundaryPrelayoutReady(
                    result = result,
                    source = source + ":precommit-ready",
                )
            }

            is SysUiPresentationOwner.Result.Prepared -> {
                keyguardRuntimeReady = false
                KeyguardRenderSession.setNativeHandoffActive(true)
                logDiagnostic(
                    level = Log.INFO,
                    event = "presentation.cutover",
                    component = "keyguardPresentation",
                    state = "prelayout-pending",
                    "source" to source,
                    "representedSlots" to result.representedSlots,
                    "reused" to result.reused,
                    "next" to "native-status-icons-layout-before-reveal",
                )
            }

            is SysUiPresentationOwner.Result.Failure -> {
                onKeyguardRuntimeFailure(result.reason)
                deactivateKeyguardRuntime("boundary-prelayout-commit-failed")
            }

            is SysUiPresentationOwner.Result.Inactive -> {
                deactivateKeyguardRuntime("boundary-prelayout-session-missing")
            }
        }
    }

    private fun onBoundaryPrelayoutReady(
        result: SysUiPresentationOwner.Result.Active,
        source: String,
    ) {
        val handoff = boundaryHandoff
        if (handoff == null || !handoff.precommit) {
            completeKeyguardCutover(
                result = result,
                source = source,
            )
            return
        }
        handoff.layoutReady = true
        keyguardRuntimeReady = false
        val canReveal = handoff.visualReady || handoff.visibleAtArm
        KeyguardRenderSession.setNativeHandoffActive(!canReveal)
        logDiagnostic(
            level = Log.INFO,
            event = "presentation.cutover",
            component = "keyguardPresentation",
            state =
                if (canReveal) {
                    "visual-handoff-prelayout-ready"
                } else {
                    "prelayout-ready-hidden"
                },
            "source" to source,
            "representedSlots" to result.representedSlots,
            "maskedViews" to result.maskedViews,
            "nativeVisualBoundaryReached" to handoff.visualReady,
            "nativeVisibleAtArm" to handoff.visibleAtArm,
        )
        if (canReveal) {
            reconcileCcForKeyguard(
                "keyguard-boundary-layout-ready",
            )
        }
    }

    private fun onBoundaryVisualReady(source: String) {
        val handoff = boundaryHandoff ?: return
        handoff.visualReady = true
        if (!handoff.precommit) return
        if (handoff.layoutReady) {
            KeyguardRenderSession.setNativeHandoffActive(false)
            logDiagnostic(
                level = Log.INFO,
                event = "aod.visualHandoff",
                component = "keyguardPresentation",
                state = "revealed",
                "source" to source,
                "layoutAuthority" to "precommitted-before-native-animation",
            )
            reconcileCcForKeyguard(
                "keyguard-boundary-visual-ready",
            )
        } else {
            KeyguardRenderSession.setNativeHandoffActive(true)
            logDiagnostic(
                level = Log.WARN,
                event = "aod.visualHandoff",
                component = "keyguardPresentation",
                state = "waiting-prelayout",
                "source" to source,
                "fallback" to "native-until-compact-layout-ready",
            )
        }
    }

    private fun clearBoundaryHandoff() {
        boundaryHandoff = null
    }

    private fun completeBoundaryHandoff(source: String): Boolean {
        val handoff = boundaryHandoff ?: return false
        if (handoff.precommit) {
            clearBoundaryHandoff()
            onKeyguardReadyChanged(
                ready = true,
                source = source + ":precommitted-layout",
            )
            return true
        }
        if (deepDiagnosticsEnabled) {
            val ready = SysUiKeyguardHostResolver.current()
                as? SysUiKeyguardHostResolver.ResolveResult.Ready
            if (ready != null) {
                logDiagnostic(
                    level = Log.INFO,
                    event = "aod.geometry",
                    component = "keyguardPresentation",
                    state = "before-stable-commit",
                    "source" to source,
                    "geometry" to SysUiKeyguardHostProbe.boundaryGeometry(ready.host),
                )
            }
        }
        boundaryHandoff = null
        return when (
            val result =
                SysUiPresentationOwner.commitKeyguardDeferredLayoutOwnership()
        ) {
            is SysUiPresentationOwner.Result.Active -> {
                completeKeyguardCutover(
                    result = result,
                    source = source + ":compact-ready",
                )
                true
            }

            is SysUiPresentationOwner.Result.Prepared -> {
                keyguardRuntimeReady = false
                KeyguardRenderSession.setNativeHandoffActive(false)
                logDiagnostic(
                    level = Log.INFO,
                    event = "presentation.cutover",
                    component = "keyguardPresentation",
                    state = "visual-handoff-layout-pending",
                    "source" to source,
                    "representedSlots" to result.representedSlots,
                    "reused" to result.reused,
                    "nativeVisuals" to "masked",
                    "next" to "native-status-icons-layout",
                )
                true
            }

            is SysUiPresentationOwner.Result.Failure -> {
                onKeyguardRuntimeFailure(result.reason)
                deactivateKeyguardRuntime("boundary-layout-commit-failed")
                true
            }

            is SysUiPresentationOwner.Result.Inactive -> {
                deactivateKeyguardRuntime("boundary-layout-session-missing")
                true
            }
        }
    }

    private fun armHomeAodPrearm(
        resolution: SysUiKeyguardHostResolver.ResolveResult.Ready,
        nativeToLockScreenTarget: Boolean?,
        source: String,
    ): Boolean {
        val settings = FeaturePrefsOwner.current()
        val homeOwned =
            SysUiPresentationOwner
                .homeSlots()
                .isNotEmpty()

        if (nativeToLockScreenTarget == true) {
            homeAodOriginPending = false
            homeAodTargetPrearmPending = false
            return false
        }

        if (homeAodTargetPrearmPending) {
            if (!settings.enabled || !settings.aod) {
                homeAodTargetPrearmPending = false
                return false
            }
            return true
        }

        val currentOriginEligible =
            ScenePolicy.shouldArmHomeAodTargetPrearm(
                settings = settings,
                steadySourceScene = steadyStatusSourceScene,
                lastStableFamilyScene = stableFamilyScene,
                homePresentationOwned = homeOwned,
                nativeToLockScreenTarget = nativeToLockScreenTarget,
            )
        val eligible =
            settings.enabled &&
                settings.aod &&
                nativeToLockScreenTarget == false &&
                (homeAodOriginPending || currentOriginEligible)
        if (!eligible) return false

        homeAodTargetPrearmPending = true
        logDiagnostic(
            level = Log.INFO,
            event = "aod.homePrearm",
            component = "keyguardAod",
            state = "armed",
            "source" to source,
            "target" to "aod",
            "origin" to
                if (homeAodOriginPending) {
                    "latched-home"
                } else {
                    "home"
                },
            "homePresentationOwnedAtArm" to homeOwned,
        )
        onKeyguardHostResolution(
            resolution = resolution,
            source = "home-aod-target-prearm:" + source,
        )
        return true
    }

    private fun onKeyguardAodStateUpdate(
        update: SysUiKeyguardAodSource.AodUpdate,
    ) {
        val waiting = aodWindow as? AodWindow.Waiting
        if (
            waiting != null &&
            !update.isAodAnimate &&
            SceneAodBoundaryPolicy.fullAodPendingTargetReachedStableState(
                pendingTargetToLockScreen = waiting.toLockScreen,
                toAod = update.toAod,
                isAodAnimate = update.isAodAnimate,
            )
        ) {
            aodWindow = null
        }

        val settings = FeaturePrefsOwner.current()
        if (
            settings.enabled && settings.aod && !settings.keyguard &&
            !update.toAod &&
            SysUiKeyguardAodSource.usesAnimatedBatteryMode(update.sourceView)
        ) {
            val resolved =
                SysUiKeyguardHostResolver.current()
                    as? SysUiKeyguardHostResolver.ResolveResult.Ready
            if (
                resolved != null && resolved.host.battery === update.sourceView &&
                SysUiKeyguardNativeSignals.nativeToLockScreenTarget(resolved.host) == true
            ) {
                SysUiPresentationOwner.releaseAodBatteryMask(resolved.host)
            }
        }
        // Battery toAod is not the destination while native animateFullAod runs.
        val activateHomeNativeAodFallback =
            aodWindow !is AodWindow.Running &&
                ScenePolicy.shouldConsumeHomeNativeAodFallbackOnAodState(
                candidateActive = (homeAodFallback == HomeAodFallback.CANDIDATE),
                settings = settings,
                toAod = update.toAod,
                isAodAnimate = update.isAodAnimate,
            )
        if (activateHomeNativeAodFallback) {
            homeAodFallback = HomeAodFallback.ACTIVE
            clearBoundaryHandoff()
            deactivateKeyguardRuntime("home-aod-disabled-native-transition")
            logDiagnostic(
                level = Log.INFO,
                event = "aod.homeTransientKeyguard",
                component = "keyguardPresentation",
                state = "released",
                "source" to "aod:" + update.source,
                "target" to "native-aod",
                "authority" to
                    "home-full-aod-candidate+native-toAod-animation",
            )
        }

        val stableAod =
            SysUiKeyguardAodPolicy.isStableAod(
                toAod = update.toAod,
                isAodAnimate = update.isAodAnimate,
            )
        if (aodWindow !is AodWindow.Running && stableAod) {
            homeAodFallback = HomeAodFallback.NONE
            homeAodOriginPending = false
            homeAodTargetPrearmPending = false
            if (boundaryHandoff != null) {
                clearBoundaryHandoff()
                deactivateKeyguardRuntime("boundary-handoff-returned-to-aod")
            }
        }

        refreshStableFamilyFromAod(update)
        if (
            !update.isAodAnimate &&
            !update.toAod &&
            steadyStatusSourceScene == SourceScene.KEYGUARD
        ) {
            homeAodFallback = HomeAodFallback.NONE
        }
        if (update.blocksProjection) {
            releaseKeyguardCcLease(
                source = "aod:" + update.source,
                reconcileReadiness = false,
            )
        }
        val boundaryHandoffHandled =
            !update.isAodAnimate &&
                !update.toAod &&
                completeBoundaryHandoff(
                    source = "aod:" + update.source,
                )
        if (!boundaryHandoffHandled && boundaryHandoff == null) {
            SysUiKeyguardHostResolver.current()?.let { resolution ->
                onKeyguardHostResolution(
                    resolution = resolution,
                    source = "aod:" + update.source,
                )
            }
        }
        KeyguardRenderSession.onAodState(update)
        if (detailedDiagnosticsEnabled) {
            logDiagnostic(
                level = Log.INFO,
                event = "aod.state",
                component = "keyguardAod",
                state =
                    when {
                        stableAod -> "aod-stable"
                        update.blocksProjection -> "native-transition"
                        else -> "keyguard-eligible"
                    },
                "source" to update.source,
                "toAod" to update.toAod,
                "isAodAnimate" to update.isAodAnimate,
                "animToAod" to update.animToAod,
                "blocksProjection" to update.blocksProjection,
                "pendingTarget" to
                    when ((aodWindow as? AodWindow.Waiting)?.toLockScreen) {
                        true -> "keyguard"
                        false -> "aod"
                        null -> "none"
                    },
                "homeOriginLatched" to homeAodOriginPending,
                "homeNativeAodFallbackCandidate" to (homeAodFallback == HomeAodFallback.CANDIDATE),
                "homeNativeAodFallbackActive" to (homeAodFallback == HomeAodFallback.ACTIVE),
            )
            if (update.toAod && update.source == "toggleAodMode") {
                logDiagnostic(
                    level = Log.INFO,
                    event = "aod.windowWitness",
                    component = "keyguardAod",
                    state = "sampled",
                    "source" to "native-battery-mode",
                    "ccNativeVisual" to SysUiCcSource.nativeVisualState(),
                    "nativeSleepLinkage" to
                        (SysUiKeyguardHostResolver.current()
                            as? SysUiKeyguardHostResolver.ResolveResult.Ready)
                            ?.host
                            ?.let(SysUiSleepLinkageDiagnostic::read),
                    "ccVisible" to controlCenterSceneVisible,
                    "homeOverlayShown" to HomeRenderSession.isOverlayShown(),
                    "familyVisual" to KeyguardRenderSession.visualState(),
                )
            }
        }
    }

    private fun onKeyguardSourceRuntimeFailure(source: String, error: Throwable) {
        if (retiredForHotReload || failNativeGate.suspended) return
        if (Looper.myLooper() !== Looper.getMainLooper()) {
            val posted = postSettingsChangeToMain(
                Runnable { onKeyguardSourceRuntimeFailure(source, error) },
            )
            if (posted) return
            onPresentationCallbackFailure(source + "-dispatch", error)
            return
        }
        val failures = mutableListOf<String>()
        fun restore(step: String, action: () -> Unit) {
            try {
                action()
            } catch (failure: Throwable) {
                SysUiPresentationRuntime.throwIfFatal(failure)
                failures += step + ":" + failure.javaClass.simpleName
            }
        }
        restore("aod") { deactivateAodRuntime(source + "-callback-failed") }
        restore("keyguard") { deactivateKeyguardRuntime(source + "-callback-failed") }
        if (controlCenterSourceScene == SourceScene.KEYGUARD) {
            controlCenterSceneEligible = false
            restore("cc-renderer") { CcRenderSession.setSceneEligible(false) }
            restore("cc-transition") { CcTransitionOwner.setSceneEligible(false) }
            restore("cc-lease") {
                releaseKeyguardCcLease(
                    source = "keyguard-source-failed",
                    reconcileReadiness = false,
                )
            }
        } else {
            restore("cc-projection") { refreshCcSourceEligibility("keyguard-source-failed") }
        }
        if (!SysUiPresentationOwner.keyguardFamilyReleased()) {
            failures += "family-native-retirement-pending"
        }
        if (controlCenterSourceScene == SourceScene.KEYGUARD && !SysUiPresentationOwner.ccReleased()) {
            failures += "control-center-retirement-pending"
        }
        if (failures.isNotEmpty()) {
            onPresentationCallbackFailure(source + "-release-incomplete", error)
        }
        logDiagnostic(
            level = Log.ERROR,
            event = "runtime.callback",
            component = source + "Source",
            state = if (failures.isEmpty()) "family-native" else "cleanup-incomplete",
            "reason" to (error.message ?: error.javaClass.simpleName),
            "fallback" to if (failures.isEmpty()) "native-keyguard-aod" else "unconfirmed",
            "cleanupFailures" to failures.takeIf { it.isNotEmpty() }?.joinToString(","),
        )
    }

    // An actual cross-scene failure fences *all* new owners before starting cleanup.
    private fun onPresentationCallbackFailure(source: String, error: Throwable) {
        if (retiredForHotReload || !failNativeGate.beginGlobalFailure()) return
        val release = Runnable {
            // An old module's queued callback cannot release a newer ClassLoader owner.
            if (retiredForHotReload) return@Runnable
            val failures = mutableListOf<String>()
            fun restore(step: String, action: () -> Unit) {
                try {
                    action()
                } catch (failure: Throwable) {
                    SysUiPresentationRuntime.throwIfFatal(failure)
                    failures += step + ":" + failure.javaClass.simpleName
                }
            }
            val disabled = FeaturePrefsOwner.current().copy(enabled = false)
            restore("home-renderer") { HomeRenderSession.onFeatureCfgChanged(disabled) }
            restore("keyguard-renderer") { KeyguardRenderSession.onFeatureCfgChanged(disabled) }
            restore("cc-renderer") { CcRenderSession.onFeatureCfgChanged(disabled) }
            restore("cc-transition") { CcTransitionOwner.detach("runtime-suspended") }
            restore("presentation-release") {
                releaseFeatureOwnership(source + "-callback-failed")
            }
            restore("aod-renderer") { deactivateAodRuntime("runtime-suspended") }
            restore("keyguard-renderer-detach") { deactivateKeyguardRuntime("runtime-suspended") }
            if (!SysUiPresentationOwner.allScenesReleased()) {
                failures += "native-owner-retirement-pending"
            }
            val complete = failures.isEmpty()
            failNativeGate.globalCleanupCompleted(complete)
            logDiagnostic(
                level = Log.ERROR,
                event = "runtime.callback",
                component = source + "Source",
                state = if (complete) "runtime-suspended" else "cleanup-incomplete",
                "reason" to (error.message ?: error.javaClass.simpleName),
                "fallback" to if (complete) "native-systemui" else "unconfirmed",
                "cleanupFailures" to failures.takeIf { it.isNotEmpty() }?.joinToString(","),
                "restartScope" to !complete,
            )
        }
        if (Looper.myLooper() === Looper.getMainLooper()) {
            release.run()
        } else if (!postSettingsChangeToMain(release)) {
            failNativeGate.globalCleanupCompleted(false)
            logDiagnostic(
                level = Log.ERROR,
                event = "runtime.callback",
                component = source + "Source",
                state = "cleanup-incomplete",
                "reason" to "main-thread-dispatch-failed",
                "fallback" to "unconfirmed",
                "restartScope" to true,
            )
        }
    }

    private fun onSceneStateUpdate(update: SysUiSceneSource.SceneUpdate) {
        if (failNativeGate.suspended) return
        val sourceScene = SysUiSceneSource.steadySourceScene(update)
        if (
            steadyStatusSourceScene == SourceScene.HOME &&
            sourceScene == SourceScene.KEYGUARD &&
            stableFamilyScene == ScenePolicy.StableKeyguardAodScene.UNKNOWN &&
            aodWindow == null &&
            homeAodFallback == HomeAodFallback.NONE
        ) {
            val settings = FeaturePrefsOwner.current()
            if (
                SceneAodBoundaryPolicy.shouldArmHomeNativeAodFallbackCandidate(
                    featureEnabled = settings.enabled,
                    keyguardEnabled = settings.keyguard,
                    aodEnabled = settings.aod,
                    homePresentationOwned =
                        SysUiPresentationOwner.homeSlots().isNotEmpty(),
                    homeOriginConfirmed = true,
                )
            ) {
                // Keyguard ancestry can hide Home before the native AOD target arrives.
                homeAodFallback = HomeAodFallback.CANDIDATE
            }
        }
        if (sourceScene != SourceScene.UNKNOWN) {
            steadyStatusSourceScene = sourceScene
        }
        refreshStableFamilyFromScene(update, sourceScene)
        if (sourceScene == SourceScene.KEYGUARD) {
            SysUiKeyguardHostResolver.observe(update)?.let { resolution ->
                onKeyguardHostResolution(
                    resolution = resolution,
                    source = "scene-state",
                )
            }
        }
        if (sourceScene == SourceScene.HOME) {
            if (aodWindow !is AodWindow.Running) {
                homeAodFallback = HomeAodFallback.NONE
            }
            // UNLOCKED_STATUS_BAR + Home ancestry is the authoritative unlock
            // boundary. A Keyguard Control Center lease must never outlive it:
            // otherwise a fast first pull-down can consume stale KEYGUARD
            // source state and temporarily fall back to native QS icons.
            if (keyguardCcLeaseActive) {
                releaseKeyguardCcLease(
                    source = "authoritative-home",
                    reconcileReadiness = false,
                )
            }
            updateCcSourceEligibility(
                sourceScene = SourceScene.HOME,
                authority = "steady-source-view",
            )

            if (aodRendererAttached) {
                val retainAodHandoff =
                    SysUiPresentationOwner.aodClaimed()
                if (!retainAodHandoff) {
                    deactivateAodRuntime("home-source-active")
                } else {
                    logDiagnostic(
                        level = Log.INFO,
                        event = "scene.defer",
                        component = "aodPresentation",
                        state = "retained",
                        "source" to "steady-source-view",
                        "observedScene" to sourceScene.name,
                        "reason" to "aod-to-home-continuous-handoff",
                    )
                }
            }
            // Clear the old Keyguard renderer only after Control Center source
            // ownership has already moved to Home. Any readiness callback caused
            // by teardown therefore refreshes HOME eligibility, never stale
            // KEYGUARD eligibility.
            deactivateKeyguardRuntime("home-source-active")
        } else if (sourceScene != SourceScene.UNKNOWN) {
            updateCcSourceEligibility(
                sourceScene = sourceScene,
                authority = "steady-source-view",
            )
        }

        if (deepDiagnosticsEnabled) {
            SysUiPresentationRuntime.emitPassiveDiagnostic {
                SysUiKeyguardHostProbe.capture(update)?.let(::onKeyguardHostProbe)
            }
        }

        SysUiTintSource.currentState(update.sourceView)?.let { state ->
            onTintStateUpdate(
                SysUiTintSource.TintUpdate(
                    sourceView = update.sourceView,
                    state = state,
                ),
            )
        }
        if (
            update.surface ==
                SysUiSceneSource.Surface.UNLOCKED_STATUS_BAR
        ) {
            refreshStatusIconObservation("scene-unlocked")
        }
    }

    private fun refreshStableFamilyFromAod(
        update: SysUiKeyguardAodSource.AodUpdate,
    ) {
        if (update.isAodAnimate) return
        val waiting = aodWindow as? AodWindow.Waiting
        if (
            waiting != null &&
            !SceneAodBoundaryPolicy.fullAodPendingTargetReachedStableState(
                pendingTargetToLockScreen = waiting.toLockScreen,
                toAod = update.toAod,
                isAodAnimate = update.isAodAnimate,
            )
        ) {
            // A late result from the previous scene cannot override the current target.
            return
        }
        val next =
            when {
                SysUiKeyguardAodPolicy.isStableAod(
                    toAod = update.toAod,
                    isAodAnimate = update.isAodAnimate,
                ) ->
                    ScenePolicy.StableKeyguardAodScene.AOD

                !update.toAod &&
                    steadyStatusSourceScene == SourceScene.KEYGUARD ->
                    ScenePolicy.StableKeyguardAodScene.KEYGUARD

                steadyStatusSourceScene == SourceScene.HOME ->
                    ScenePolicy.StableKeyguardAodScene.UNKNOWN

                else -> null
            }
        if (next != null) {
            updateStableFamily(next, "aod:" + update.source)
        }
    }

    private fun refreshStableFamilyFromScene(
        update: SysUiSceneSource.SceneUpdate,
        sourceScene: SourceScene,
    ) {
        when (sourceScene) {
            SourceScene.HOME -> {
                val aodState = SysUiKeyguardAodSource.currentState(update.sourceView)
                if (
                    aodState != null &&
                    !aodState.isAodAnimate &&
                    !aodState.toAod
                ) {
                    updateStableFamily(
                        ScenePolicy.StableKeyguardAodScene.UNKNOWN,
                        "scene-home-stable",
                    )
                }
            }

            SourceScene.KEYGUARD -> {
                val aodState = SysUiKeyguardAodSource.currentState(update.sourceView)
                if (
                    aodState != null &&
                    !aodState.isAodAnimate &&
                    !SysUiKeyguardAodPolicy.isStableAod(
                        toAod = aodState.toAod,
                        isAodAnimate = aodState.isAodAnimate,
                    )
                ) {
                    updateStableFamily(
                        ScenePolicy.StableKeyguardAodScene.KEYGUARD,
                        "scene-keyguard",
                    )
                }
            }

            SourceScene.UNKNOWN -> Unit
        }
    }

    private fun updateStableFamily(
        next: ScenePolicy.StableKeyguardAodScene,
        source: String,
    ) {
        if (next == stableFamilyScene) return
        val previous = stableFamilyScene
        stableFamilyScene = next
        logDiagnostic(
            level = Log.INFO,
            event = "scene.stableFamily",
            component = "keyguardAod",
            state = next.name.lowercase(),
            "source" to source,
            "previous" to previous.name,
        )
    }

    private fun holdKeyguardForAodBattery(
        host: SysUiKeyguardHostResolver.ResolvedHost,
        cfg: FeatureCfg,
    ): Boolean {
        if (
            !cfg.enabled || !cfg.keyguard || cfg.aod ||
            steadyStatusSourceScene != SourceScene.KEYGUARD
        ) {
            return false
        }
        val waiting = aodWindow as? AodWindow.Waiting
        val nativeBattery = SysUiKeyguardAodSource.currentState(host.battery)
            ?: return false
        val eligible = ScenePolicy.keyguardAodBatteryEligible(
            settings = cfg,
            sourceScene = steadyStatusSourceScene,
            nativeToLockScreenTarget = SysUiKeyguardNativeSignals.nativeToLockScreenTarget(host),
            batteryInAodMode = nativeBattery.toAod,
        )
        return ScenePolicy.shouldHoldKeyguardForAodBattery(
            eligible = eligible,
            nativeHandoffActive =
                aodWindow is AodWindow.Running || waiting?.toLockScreen == false,
            keyguardClaimed = SysUiPresentationOwner.keyguardClaimed(),
            animatedBatteryMode = SysUiKeyguardAodSource.usesAnimatedBatteryMode(host.battery),
        )
    }

    private fun resolveKeyguardAodProjection(
        resolved: SysUiKeyguardHostResolver.ResolvedHost,
        fullAodVisualBoundary: Boolean = false,
    ): ScenePolicy.KeyguardAodProjection? {
        val settings = FeaturePrefsOwner.current()
        val aodState =
            SysUiKeyguardAodSource.currentState(resolved.battery)
                ?: return null
        return ScenePolicy.resolveKeyguardAodProjection(
            ScenePolicy.KeyguardAodProjectionInputs(
                feature = ScenePolicy.AodFeatureFlags(
                    featureEnabled = settings.enabled,
                    keyguardEnabled = settings.keyguard,
                    aodEnabled = settings.aod,
                    toAod = aodState.toAod,
                    isAodAnimate = aodState.isAodAnimate,
                ),
                scene = ScenePolicy.AodSceneEvidence(
                    steadySourceScene = steadyStatusSourceScene,
                    lastStableFamilyScene = stableFamilyScene,
                    homePresentationOwned =
                        SysUiPresentationOwner
                            .homeSlots()
                            .isNotEmpty(),
                ),
                signal = ScenePolicy.AodNativeSignalEvidence(
                    keyguardStatusIconsAlpha =
                        SysUiKeyguardNativeSignals
                            .statusIconsPresentationAlpha(resolved),
                    nativeToLockScreenTarget =
                        SysUiKeyguardNativeSignals
                            .nativeToLockScreenTarget(resolved),
                ),
                boundary = ScenePolicy.AodNativeBoundaryEvidence(
                    fullAodTargetSourceReady =
                        SysUiPresentationRuntime.keyguardFullAodReady,
                    fullAodTargetPending = aodWindow?.boundaryPending == true,
                    fullAodVisualBoundary = fullAodVisualBoundary,
                    outgoingAodOwned =
                        (aodWindow as? AodWindow.Waiting)?.toLockScreen == true &&
                            SysUiPresentationOwner.aodClaimed(resolved),
                ),
                home = ScenePolicy.AodHomeEvidence(
                    homeAodTransitionOrigin = homeAodOriginPending,
                    homeAodTargetPrearm = homeAodTargetPrearmPending,
                    homeNativeAodFallbackActive = (homeAodFallback == HomeAodFallback.ACTIVE),
                ),
            ),
        )
    }

    private fun onKeyguardHostResolution(
        resolution: SysUiKeyguardHostResolver.ResolveResult,
        source: String,
        fullAodVisualBoundary: Boolean = false,
    ) {
        if (failNativeGate.suspended) return
        val settings = FeaturePrefsOwner.current()
        when (resolution) {
            is SysUiKeyguardHostResolver.ResolveResult.Ready -> {
                if (!settings.enabled) {
                    deactivateAodRuntime("feature-ineligible")
                    deactivateKeyguardRuntime("feature-ineligible")
                    return
                }
                if (!SysUiPresentationRuntime.keyguardAodReady) {
                    deactivateAodRuntime("aod-authority-unavailable")
                    deactivateKeyguardRuntime("aod-authority-unavailable")
                    if (settings.keyguard || settings.aod) {
                        logDiagnostic(
                            level = Log.WARN,
                            event = "aod.authority",
                            component = "keyguardAod",
                            state = "unavailable",
                            "source" to source,
                            "fallback" to "native-keyguard-aod",
                        )
                    }
                    return
                }

                if (holdKeyguardForAodBattery(resolution.host, settings)) {
                    logDiagnostic(
                        level = Log.INFO,
                        event = "aod.batteryHandoff",
                        component = "keyguardPresentation",
                        state = "held",
                        "source" to source,
                        "authority" to "native-battery-mode",
                    )
                    return
                }

                val projection =
                    resolveKeyguardAodProjection(
                        resolved = resolution.host,
                        fullAodVisualBoundary = fullAodVisualBoundary,
                    )
                        ?: run {
                            deactivateAodRuntime("aod-state-unavailable")
                            deactivateKeyguardRuntime("aod-state-unavailable")
                            logDiagnostic(
                                level = Log.WARN,
                                event = "aod.state",
                                component = "keyguardAod",
                                state = "unavailable",
                                "source" to source,
                                "fallback" to "native-keyguard-aod",
                            )
                            return
                        }
                when (projection) {
                    ScenePolicy.KeyguardAodProjection.AOD -> {
                        if (
                            attachAodRenderer(
                                resolved = resolution.host,
                                source = source,
                            )
                        ) {
                            deactivateKeyguardRuntime("aod-family-handoff")
                        }
                    }

                    ScenePolicy.KeyguardAodProjection.KEYGUARD -> {
                        if (
                            attachKeyguardRenderer(
                                resolved = resolution.host,
                                source = source,
                            )
                        ) {
                            deactivateAodRuntime("keyguard-family-handoff")
                        }
                    }

                    ScenePolicy.KeyguardAodProjection.NATIVE -> {
                        deactivateAodRuntime("keyguard-aod-native")
                        deactivateKeyguardRuntime("keyguard-aod-native")
                    }
                }
            }

            is SysUiKeyguardHostResolver.ResolveResult.Inactive -> {
                deactivateAodRuntime(
                    "scene-inactive:" + resolution.surface.name,
                )
                deactivateKeyguardRuntime(
                    "scene-inactive:" + resolution.surface.name,
                )
            }

            is SysUiKeyguardHostResolver.ResolveResult.Failure -> {
                if (settings.enabled && (settings.keyguard || settings.aod)) {
                    deactivateAodRuntime("resolver-failed")
                    deactivateKeyguardRuntime("resolver-failed")
                    logDiagnostic(
                        level = Log.WARN,
                        event = "host.resolve",
                        component = "keyguardAodRenderer",
                        state = "unavailable",
                        "source" to source,
                        "reason" to resolution.reason,
                        "fallback" to "native-keyguard-aod",
                    )
                }
            }
        }
    }

    private fun attachKeyguardRenderer(
        resolved: SysUiKeyguardHostResolver.ResolvedHost,
        source: String,
    ): Boolean {
        val failure =
            KeyguardRenderSession.attach(
                resolved = resolved,
                sceneEligible = true,
                sinks = KeyguardRenderSession.Sinks(
                    onEvent = ::logRuntimeEvent,
                    isDetailedDiagnosticsEnabled = { deepDiagnosticsEnabled },
                    onPresentationReadinessChanged = { ready ->
                        onKeyguardReadyChanged(
                            ready = ready,
                            source = source,
                        )
                    },
                ),
            )
        return if (failure == null) {
            aodRendererAttached = false
            logDiagnostic(
                level = Log.INFO,
                event = "renderer.attach",
                component = "keyguardRenderer",
                state = "ready",
                "source" to source,
                "rawState" to resolved.rawState,
                "aodOwned" to false,
            )
            true
        } else {
            deactivateKeyguardRuntime("renderer-attach-failed")
            logDiagnostic(
                level = Log.WARN,
                event = "renderer.attach",
                component = "keyguardRenderer",
                state = "unavailable",
                "source" to source,
                "reason" to failure,
                "fallback" to "native-keyguard",
            )
            false
        }
    }

    private fun attachAodRenderer(
        resolved: SysUiKeyguardHostResolver.ResolvedHost,
        source: String,
    ): Boolean {
        val failure =
            KeyguardRenderSession.attachAod(
                resolved = resolved,
                sceneEligible = true,
                sinks = KeyguardRenderSession.Sinks(
                    onEvent = ::logRuntimeEvent,
                    isDetailedDiagnosticsEnabled = { deepDiagnosticsEnabled },
                    onPresentationReadinessChanged = { ready ->
                        onAodReadyChanged(
                            ready = ready,
                            source = source,
                        )
                    },
                ),
            )
        return if (failure == null) {
            aodRendererAttached = true
            logDiagnostic(
                level = Log.INFO,
                event = "renderer.attach",
                component = "aodRenderer",
                state = "ready",
                "source" to source,
                "rawState" to resolved.rawState,
                "aodOwned" to true,
            )
            true
        } else {
            deactivateAodRuntime("renderer-attach-failed")
            logDiagnostic(
                level = Log.WARN,
                event = "renderer.attach",
                component = "aodRenderer",
                state = "unavailable",
                "source" to source,
                "reason" to failure,
                "fallback" to "native-aod",
            )
            false
        }
    }

    private fun onKeyguardReadyChanged(
        ready: Boolean,
        source: String,
    ) {
        if (failNativeGate.suspended) return
        keyguardReadyObserved = ready
        if (!ready) {
            if (incomingKeyguardReadyForCc()) {
                logDiagnostic(
                    level = Log.INFO,
                    event = "presentation.readiness",
                    component = "keyguardPresentation",
                    state = "retained",
                    "source" to source,
                    "reason" to "incoming-boundary-presentation-ready",
                    "nativeFraction" to ccExpansion,
                    "leaseActive" to keyguardCcLeaseActive,
                        )
                return
            }
            if (shouldRetainKeyguardCcLease()) {
                logDiagnostic(
                    level = Log.INFO,
                    event = "presentation.readiness",
                    component = "keyguardPresentation",
                    state = "retained",
                    "source" to source,
                    "nativeFraction" to ccExpansion,
                    "leaseActive" to keyguardCcLeaseActive,
                    "cleanupDeferredUntil" to "native-control-center-handoff-end",
                        )
                return
            }
            onKeyguardReadinessLost(source)
            return
        }

        val settings = FeaturePrefsOwner.current()
        if (!settings.enabled || !settings.keyguard) {
            deactivateKeyguardRuntime("feature-ineligible")
            return
        }

        val resolved = SysUiKeyguardHostResolver.current()
        if (resolved !is SysUiKeyguardHostResolver.ResolveResult.Ready) {
            deactivateKeyguardRuntime("resolver-not-ready")
            return
        }
        if (
            resolveKeyguardAodProjection(
                resolved = resolved.host,
                fullAodVisualBoundary = boundaryHandoff != null,
            ) != ScenePolicy.KeyguardAodProjection.KEYGUARD
        ) {
            deactivateKeyguardRuntime("projection-ineligible")
            return
        }

        val visualOnlyBoundary = boundaryHandoff != null
        when (
            val result =
                SysUiPresentationOwner.activateKeyguard(
                    resolved = resolved.host,
                    deferNativeLayoutOwnershipUntilCommit = visualOnlyBoundary,
                    onEvent = ::logRuntimeEvent,
                    onFailNative = ::onKeyguardRuntimeFailure,
                    onReady = { active ->
                        if (
                            boundaryHandoff?.precommit == true
                        ) {
                            onBoundaryPrelayoutReady(
                                result = active,
                                source = "native-layout",
                            )
                        } else {
                            completeKeyguardCutover(
                                result = active,
                                source = "native-layout",
                            )
                        }
                    },
                )
        ) {
            is SysUiPresentationOwner.Result.Active -> {
                if (visualOnlyBoundary && boundaryHandoff?.precommit == true) {
                    onBoundaryPrelayoutReady(
                        result = result,
                        source = source,
                    )
                } else {
                    completeKeyguardCutover(
                        result = result,
                        source = source,
                    )
                }
            }

            is SysUiPresentationOwner.Result.Prepared -> {
                if (visualOnlyBoundary && boundaryHandoff?.precommit == true) {
                    keyguardRuntimeReady = false
                    KeyguardRenderSession.setNativeHandoffActive(true)
                    precommitBoundaryLayout(source)
                    return
                }
                keyguardRuntimeReady = false
                KeyguardRenderSession.setNativeHandoffActive(
                    !visualOnlyBoundary,
                )
                logDiagnostic(
                    level = Log.INFO,
                    event = "presentation.cutover",
                    component = "keyguardPresentation",
                    state =
                        if (visualOnlyBoundary) {
                            "visual-handoff"
                        } else {
                            "prepared"
                        },
                    "source" to source,
                    "representedSlots" to result.representedSlots,
                    "reused" to result.reused,
                    "next" to
                        if (visualOnlyBoundary) {
                            "stable-keyguard-layout-commit"
                        } else {
                            "native-status-icons-layout"
                        },
                    "fallback" to
                        if (visualOnlyBoundary) {
                            "combined-visual-native-layout-deferred"
                        } else {
                            "native-keyguard-until-compact-layout"
                        },
                )
                if (!visualOnlyBoundary) {
                    refreshCcSourceEligibility(
                        "keyguard-compact-layout-pending",
                    )
                }
            }

            is SysUiPresentationOwner.Result.Failure -> {
                keyguardRuntimeReady = false
                KeyguardRenderSession.setNativeHandoffActive(true)
                SysUiPresentationOwner.deactivateKeyguard("activation-failed")
                logDiagnostic(
                    level = Log.WARN,
                    event = "presentation.cutover",
                    component = "keyguardPresentation",
                    state = "native",
                    "source" to source,
                    "reason" to result.reason,
                    "fallback" to "native-keyguard",
                )
                refreshCcSourceEligibility("keyguard-activation-failed")
            }

            is SysUiPresentationOwner.Result.Inactive -> Unit
        }
    }

    private fun onKeyguardReadinessLost(source: String) {
        clearBoundaryHandoff()
        keyguardRuntimeReady = false
        KeyguardRenderSession.setNativeHandoffActive(true)
        SysUiPresentationOwner.deactivateKeyguard("readiness-lost:" + source)
        reconcileCcForKeyguard("keyguard-readiness-lost")
    }

    private fun completeKeyguardCutover(
        result: SysUiPresentationOwner.Result.Active,
        source: String,
    ) {
        if (failNativeGate.suspended) return
        val settings = FeaturePrefsOwner.current()
        val resolved = SysUiKeyguardHostResolver.current()
        if (
            !settings.enabled ||
            !settings.keyguard ||
            resolved !is SysUiKeyguardHostResolver.ResolveResult.Ready ||
            resolveKeyguardAodProjection(resolved.host) !=
                ScenePolicy.KeyguardAodProjection.KEYGUARD
        ) {
            deactivateKeyguardRuntime("cutover-projection-ineligible")
            return
        }
        keyguardRuntimeReady = true
        keyguardReadyObserved = true
        if (aodWindow == null && homeAodFallback == HomeAodFallback.CANDIDATE) {
            // A real Keyguard cutover supersedes the preceding Home-origin hint.
            homeAodFallback = HomeAodFallback.NONE
        }
        KeyguardRenderSession.setNativeHandoffActive(false)
        logDiagnostic(
            level = Log.INFO,
            event = "presentation.cutover",
            component = "keyguardPresentation",
            state = "combined",
            "source" to source,
            "representedSlots" to result.representedSlots,
            "maskedViews" to result.maskedViews,
            "motion" to "inherited-from-keyguard-system-icons",
            "aodOwned" to false,
        )
        refreshCcSourceEligibility("keyguard-ready")
    }

    private fun onKeyguardRuntimeFailure(reason: String) {
        if (retiredForHotReload) return
        clearBoundaryHandoff()
        keyguardCcLeaseActive = false
        keyguardReadyObserved = false
        keyguardRuntimeReady = false
        KeyguardRenderSession.setNativeHandoffActive(true)
        val released = SysUiPresentationOwner.keyguardFamilyReleased()
        logDiagnostic(
            level = if (released) Log.WARN else Log.ERROR,
            event = "presentation.failNative",
            component = "keyguardPresentation",
            state = if (released) "native" else "cleanup-incomplete",
            "reason" to reason,
            "fallback" to if (released) "native-keyguard" else "unconfirmed",
        )
        if (!released) {
            onPresentationCallbackFailure("keyguard-release-incomplete", IllegalStateException(reason))
            return
        }
        reconcileCcForKeyguard("keyguard-fail-native")
    }

    private fun deactivateKeyguardRuntime(source: String) {
        val wasReady = keyguardRuntimeReady
        clearBoundaryHandoff()
        keyguardCcLeaseActive = false
        keyguardReadyObserved = false
        keyguardRuntimeReady = false
        KeyguardRenderSession.setNativeHandoffActive(true)
        SysUiPresentationOwner.deactivateKeyguard(source)
        KeyguardRenderSession.detach()
        if (wasReady) {
            reconcileCcForKeyguard("keyguard-deactivate:" + source)
        }
    }

    private fun onAodReadyChanged(
        ready: Boolean,
        source: String,
    ) {
        if (failNativeGate.suspended) return
        if (!ready) {
            onAodReadinessLost(source)
            return
        }

        val settings = FeaturePrefsOwner.current()
        if (!settings.enabled || !settings.aod) {
            deactivateAodRuntime("feature-ineligible")
            return
        }

        val resolved = SysUiKeyguardHostResolver.current()
        if (resolved !is SysUiKeyguardHostResolver.ResolveResult.Ready) {
            deactivateAodRuntime("resolver-not-ready")
            return
        }
        val aodState =
            SysUiKeyguardAodSource.currentState(resolved.host.battery)
                ?: run {
                    deactivateAodRuntime("aod-state-unavailable")
                    return
                }
        if (
            resolveKeyguardAodProjection(resolved.host) !=
            ScenePolicy.KeyguardAodProjection.AOD
        ) {
            deactivateAodRuntime("projection-ineligible")
            return
        }
        val homeTransitionPrearm =
            homeAodTargetPrearmPending ||
                (
                    aodState.isAodAnimate &&
                        steadyStatusSourceScene == SourceScene.HOME &&
                        SysUiPresentationOwner
                            .homeSlots()
                            .isNotEmpty()
                )

        when (
            val result =
                SysUiPresentationOwner.activateAod(
                    resolved = resolved.host,
                    preMaskBeforeLayout = homeTransitionPrearm,
                    onEvent = ::logRuntimeEvent,
                    onFailNative = ::onAodRuntimeFailure,
                    onReady = { active ->
                        completeAodCutover(
                            result = active,
                            source = "native-layout",
                        )
                    },
                )
        ) {
            is SysUiPresentationOwner.Result.Active -> {
                completeAodCutover(
                    result = result,
                    source = source,
                )
            }

            is SysUiPresentationOwner.Result.Prepared -> {
                KeyguardRenderSession.setAodNativeHandoffActive(true)
                logDiagnostic(
                    level = Log.INFO,
                    event = "presentation.cutover",
                    component = "aodPresentation",
                    state = "prepared",
                    "source" to source,
                    "representedSlots" to result.representedSlots,
                    "reused" to result.reused,
                    "next" to "native-status-icons-layout",
                    "preMasked" to homeTransitionPrearm,
                    "fallback" to
                        if (homeTransitionPrearm) {
                            "outgoing-guiyuan-or-masked-native-until-compact-layout"
                        } else {
                            "native-aod-until-compact-layout"
                        },
                )
            }

            is SysUiPresentationOwner.Result.Failure -> {
                KeyguardRenderSession.setAodNativeHandoffActive(true)
                SysUiPresentationOwner.deactivateAod("activation-failed")
                logDiagnostic(
                    level = Log.WARN,
                    event = "presentation.cutover",
                    component = "aodPresentation",
                    state = "native",
                    "source" to source,
                    "reason" to result.reason,
                    "fallback" to "native-aod",
                )
            }

            is SysUiPresentationOwner.Result.Inactive -> Unit
        }
    }

    private fun onAodReadinessLost(source: String) {
        KeyguardRenderSession.setAodNativeHandoffActive(true)
        SysUiPresentationOwner.deactivateAod("readiness-lost:" + source)
    }

    private fun completeAodCutover(
        result: SysUiPresentationOwner.Result.Active,
        source: String,
    ) {
        if (failNativeGate.suspended) return
        val settings = FeaturePrefsOwner.current()
        val resolved = SysUiKeyguardHostResolver.current()
        if (
            !settings.enabled ||
            !settings.aod ||
            resolved !is SysUiKeyguardHostResolver.ResolveResult.Ready ||
            resolveKeyguardAodProjection(resolved.host) !=
                ScenePolicy.KeyguardAodProjection.AOD
        ) {
            deactivateAodRuntime("cutover-projection-ineligible")
            return
        }

        KeyguardRenderSession.setAodNativeHandoffActive(false)
        logDiagnostic(
            level = Log.INFO,
            event = "presentation.cutover",
            component = "aodPresentation",
            state = "combined",
            "source" to source,
            "representedSlots" to result.representedSlots,
            "maskedViews" to result.maskedViews,
            "motion" to "native-aod-host-inherited",
            "aodOwned" to true,
        )
    }

    private fun onAodRuntimeFailure(reason: String) {
        if (retiredForHotReload) return
        KeyguardRenderSession.setAodNativeHandoffActive(true)
        val released = SysUiPresentationOwner.keyguardFamilyReleased()
        logDiagnostic(
            level = if (released) Log.WARN else Log.ERROR,
            event = "presentation.failNative",
            component = "aodPresentation",
            state = if (released) "native" else "cleanup-incomplete",
            "reason" to reason,
            "fallback" to if (released) "native-aod" else "unconfirmed",
        )
        if (!released) {
            onPresentationCallbackFailure("aod-release-incomplete", IllegalStateException(reason))
        }
    }

    private fun deactivateAodRuntime(source: String) {
        homeAodTargetPrearmPending = false
        aodRendererAttached = false
        KeyguardRenderSession.setAodNativeHandoffActive(true)
        SysUiPresentationOwner.deactivateAod(source)
        KeyguardRenderSession.detachAod()
    }

    private fun onKeyguardHostProbe(snapshot: SysUiKeyguardHostProbe.Snapshot) {
        logDiagnostic(
            level = Log.INFO,
            event = "keyguard.hostProbe",
            component = "keyguardProbe",
            state = if (snapshot.complete) "ready" else "partial",
            "source" to "MiuiBatteryMeterView.updateState",
            "rawState" to snapshot.rawState,
            "host" to snapshot.host.summary,
            "systemIcons" to snapshot.systemIcons?.summary,
            "statusIcons" to snapshot.statusIcons?.summary,
            "battery" to snapshot.battery?.summary,
            "batteryCarrier" to snapshot.batteryCarrier?.summary,
            "batteryCarrierWidthPx" to snapshot.batteryCarrierWidthPx,
            "batteryMatchesSceneSource" to snapshot.batteryMatchesSceneSource,
            "selectedRealSystemIcons" to snapshot.selectedRealSystemIcons?.summary,
            "selectedAsRealSystemIcons" to snapshot.selectedAsRealSystemIcons,
            "complete" to snapshot.complete,
            "retryPolicy" to "later-keyguard-scene-event-until-positive-ready",
            "rendering" to
                if (FeaturePrefsOwner.current().keyguard) {
                    "candidate"
                } else {
                    "disabled"
                },
            "suppression" to if (keyguardRuntimeReady) "active" else "native",
            "healthSnapshot" to false,
        )
    }

    private fun teardownOldGeneration() {
        retiredForHotReload = true
        visualChangeLog.clear()
        clearHotReloadSceneState()
        homeAodTargetPrearmPending = false
        ccExpansion = 0f
        keyguardRuntimeReady = false
        aodRendererAttached = false
        keyguardReadyObserved = false
        keyguardCcLeaseActive = false

        // One failed participant must not leave the other old callbacks registered.
        val errors = ArrayList<Throwable>(1)
        fun release(action: () -> Unit) {
            try {
                action()
            } catch (error: Throwable) {
                SysUiPresentationRuntime.throwIfFatal(error)
                errors.add(error)
            }
        }

        release { CcTransitionOwner.detach("hotReload-oldGeneration") }
        release { CcRenderSession.detach(source = "hotReload-oldGeneration") }
        // The outgoing renderer and masks are retired before the next generation.
        // Restore native layout in both orientations; compact slots are no longer owned.
        release { HomeRenderSession.detach() }
        release { KeyguardRenderSession.detach() }
        release { KeyguardRenderSession.detachAod() }
        var restoredViews: Int? = null
        release {
            restoredViews = SysUiPresentationOwner.releaseGenerationForHotReload()
        }
        release { NativeStatusObserver.deactivate() }
        release { StatusBarStableSession.detach() }
        release { NativeStatusInventory.detach() }
        release { SysUiCoreRuntime.detach() }
        release { SysUiPresentationRuntime.resetRuntimeState() }
        release { SysUiKeyguardHostResolver.resetRuntimeState() }
        release { PresentationStore.reset() }
        release { SysUiIslandSource.resetRuntimeState() }
        release { SysUiCcSource.resetRuntimeState() }
        release {
            logDiagnostic(
                level = if (errors.isEmpty()) Log.INFO else Log.ERROR,
                event = "runtime.teardown",
                component = "runtimeSession",
                state = if (errors.isEmpty()) "released" else "error",
                "source" to "hotReload.oldGeneration",
                "homePresentationRestoredViews" to restoredViews,
            )
        }
        release { unbindRuntimeDiagnostics() }
        release { FeaturePrefsOwner.unbind() }
        release { PerformanceActivityHost.retire() }
        release { VisualPrefsOwner.unbind() }
        release { SandboxHost.unbind() }

        throwIfCleanupIncomplete("old-generation-cleanup-incomplete", errors)
    }

    private fun attachHostRuntime(
        host: Any,
        source: String,
        initialTintState: TintState? = null,
        allowLiveTintSeed: Boolean = true,
        deferProbe: Boolean = false,
        prearmHome: Boolean = false,
    ) {
        val hostContext = (host as? android.view.View)?.context
        val coreRuntime =
            hostContext?.let { context ->
                SysUiCoreRuntime.attach(
                    context = context,
                    onAirplaneMode = { enabled ->
                        val trace = beginRenderTrace("airplaneObserver")
                        val changed = StatusStateStore.updateAirplaneMode(enabled)
                        onCombinedStateChanged(
                            snapshot = changed ?: StatusStateStore.snapshot(),
                            trace = if (changed != null) markStateCommitted(trace) else trace,
                        )
                        refreshStatusIconObservation("airplane")
                    },
                    onDefaultDataSubscriptionChanged = {
                        SysUiConnectivitySource.refreshDataSubscription()
                        refreshMobilePresentation(
                            beginRenderTrace("defaultDataSubscription"),
                            forceRefresh = true,
                        )
                    },
                    onConnectivityState = { state ->
                        val trace = beginRenderTrace("connectivity")
                        val changed =
                            PresentationStore.updateConnectivity(state)
                        val presentationTrace =
                            if (changed != null) {
                                markPresentationCommitted(trace)
                            } else {
                                trace
                            }
                        refreshMobilePresentation(presentationTrace)
                        changed?.let {
                            onPresentationStateChanged(
                                presentationTrace,
                            )
                        }
                    },
                    onEvent =
                        if (BuildConfig.RUNTIME_DIAGNOSTICS) {
                            ::logRuntimeEvent
                        } else {
                            null
                        },
                )
            }

        logDiagnostic(
            level = if (coreRuntime?.airplaneReady == true) Log.INFO else Log.WARN,
            event = "source.attach",
            component = "airplane",
            state = if (coreRuntime?.airplaneReady == true) "ready" else "unavailable",
            "source" to source,
            "observer" to "settings-global-content-observer",
        )
        logDiagnostic(
            level =
                if (coreRuntime?.defaultDataSubscriptionReady == true) Log.INFO else Log.WARN,
            event = "source.attach",
            component = "defaultDataSubscription",
            state =
                if (coreRuntime?.defaultDataSubscriptionReady == true) "ready" else "unavailable",
            "source" to source,
            "observer" to "default-data-subscription-broadcast",
            "subscriptionId" to SysUiDefaultDataSubSource.currentSubscriptionId(),
        )
        logDiagnostic(
            level = if (coreRuntime?.connectivityReady == true) Log.INFO else Log.WARN,
            event = "source.attach",
            component = "connectivity",
            state = if (coreRuntime?.connectivityReady == true) "ready" else "unavailable",
            "source" to source,
        )
        refreshMobilePresentation()

        val stableFailure =
            try {
                StatusBarStableSession.attach(
                    host = host,
                    onEvent = ::logRuntimeEvent,
                )
            } catch (error: Throwable) {
                SysUiPresentationRuntime.throwIfFatal(error)
                "stable-status-attach-failed:" + error.javaClass.simpleName
            }
        logDiagnostic(
            level = if (stableFailure == null) Log.INFO else Log.WARN,
            event = "session.attach",
            component = "stableStatus",
            state = if (stableFailure == null) "ready" else "unavailable",
            "source" to source,
            "reason" to stableFailure,
        )
        // Native charging identity is independent of the diagnostic anchor observer.
        if (StatusStateStore.snapshot().battery?.charging == true) {
            val iconId = SysUiBatterySource.readHostChargingIconId(host)
            if (iconId != null) {
                StatusStateStore.updateBatteryChargingIcon(iconId)?.let { snapshot ->
                    onCombinedStateChanged(snapshot)
                }
            }
            logDiagnostic(
                level = Log.INFO,
                event = "glyph.seed",
                component = "batteryState",
                state = if (iconId != null) "ready" else "unavailable",
                "source" to source,
                "chargingIconId" to (iconId ?: "unavailable"),
                "storedIconId" to
                    (StatusStateStore.snapshot().battery?.chargingIconResId ?: "unavailable"),
            )
        }

        when (
            val observation =
                NativeStatusObserver.attachObserver(
                    host = host,
                    source = source,
                )
        ) {
            is NativeStatusObserver.Result.Active -> {
                logDiagnostic(
                    level = Log.INFO,
                    event = "source.attach",
                    component = "statusIconObservation",
                    state = "ready",
                    "source" to source,
                    "mode" to "observation-only",
                )
            }
            is NativeStatusObserver.Result.Pending -> {
                logDiagnostic(
                    level = Log.INFO,
                    event = "source.attach",
                    component = "statusIconObservation",
                    state = "pending",
                    "source" to source,
                    "reason" to observation.reason,
                    "trigger" to "home-dark-icon-manager-registration",
                )
            }
            is NativeStatusObserver.Result.Failure -> {
                logDiagnostic(
                    level = Log.WARN,
                    event = "source.attach",
                    component = "statusIconObservation",
                    state = "unavailable",
                    "source" to source,
                    "reason" to observation.reason,
                    "fallback" to "native-systemui",
                )
            }
            is NativeStatusObserver.Result.Inactive -> Unit
        }

        val rendererInitialTintState =
            initialTintState?.let { transferred ->
                TintAuthority.rebaseTransferred(
                    transferred = transferred,
                    liveStatusIconTint =
                        NativeStatusObserver
                            .currentAppliedStatusIconTint(),
                )
            }

        // Native layout must see the represented Home slots excluded before
        // the renderer's first layout probe, not only after ownerReady=true.
        val homePrearmed =
            if (
                SysUiHotReload.shouldPrearmHome(
                    transferEligible = prearmHome,
                    featureEnabled = FeaturePrefsOwner.current().enabled && !failNativeGate.suspended,
                    mobileReady = SysUiNetworkRuntime.mobileReady,
                    batteryReady = StatusStateStore.snapshot().battery != null,
                )
            ) {
                when (
                    SysUiPresentationOwner.activate(
                        host = host,
                        requestNativeStatusIconLayout = true,
                    )
                ) {
                    is SysUiPresentationOwner.Result.Active -> true
                    else -> {
                        SysUiPresentationOwner.deactivate("hotReload-prearm-failed")
                        false
                    }
                }
            } else {
                false
            }
        if (prearmHome) {
            logDiagnostic(
                level = Log.INFO,
                event = "homeLayoutPrearm",
                component = "homePresentation",
                state = if (homePrearmed) "ready" else "native",
                "source" to source,
                "owner" to if (homePrearmed) "before-renderer-native-layout" else "native",
            )
        }
        var rendererReadyOnAttach = false
        val renderFailure =
            try {
                HomeRenderSession.attach(
                    host = host,
                    // A new Home renderer may attach while Control Center
                    // still owns the scene (notably during rotation). Copy
                    // the coordinator's actual state instead of resetting
                    // the new session to Home-eligible until another CC edge.
                    initialControlCenterAllowsHome = !ccHomeYieldedToPanel,
                    initialTintState = rendererInitialTintState,
                    allowLiveTintSeed = allowLiveTintSeed,
                    sinks = HomeRenderSession.Sinks(
                        onEvent = ::logRuntimeEvent,
                        onLatencySample = ::onRenderLatencySample,
                        isDetailedDiagnosticsEnabled = { deepDiagnosticsEnabled },
                        onNativeConfigurationChanged = {
                            // Let native configuration dispatch finish before taking font evidence.
                            Handler(Looper.getMainLooper()).post {
                                if (!retiredForHotReload && SysUiHostRegistry.current() === host) {
                                    refreshMobilePresentation(forceRefresh = true, forceFontReport = true)
                                }
                            }
                        },
                        onPresentationReadinessChanged = { ready, readinessSource ->
                            rendererReadyOnAttach = ready
                            onHomeReadyChanged(host, ready, source, readinessSource)
                        },
                        onHomeFrameDrawn = {
                            if (detailedDiagnosticsEnabled) {
                                logDiagnostic(
                                    level = Log.INFO,
                                    event = "presentation.homeFrameDrawn",
                                    component = "homePresentation",
                                    state = "ready",
                                    "nativePanelVisible" to controlCenterSceneVisible,
                                    "nativeFraction" to ccExpansion,
                                    "homeVisibility" to HomeRenderSession.visibilityWitness(),
                                    "ccFakeVisual" to CcRenderSession.visualState(),
                                    "ccNativeVisual" to SysUiCcSource.nativeVisualState(),
                                )
                            }
                            reconcileCcHomeAuthority("home-frame-drawn")
                        },
                        onBatteryDrawn = { model, elapsedMs ->
                            if (detailedDiagnosticsEnabled) {
                                logDiagnostic(
                                    level = Log.INFO,
                                    event = "battery.onDraw",
                                    component = "homeRenderer",
                                    state = if (model.charging) "charging" else "not-charging",
                                    "semantic" to model.batterySemanticState.name,
                                    "drawElapsedRealtimeMs" to elapsedMs,
                                )
                            }
                        },
                    ),
                )
            } catch (error: Throwable) {
                // Roll back before propagating the attachment error, without
                // discarding the original cause if native cleanup also fails.
                if (homePrearmed) {
                    try {
                        SysUiPresentationOwner.deactivate("hotReload-prearm-attach-failed")
                    } catch (cleanup: Throwable) {
                        SysUiHotReload.rethrowFatal(cleanup)
                        if (cleanup !== error) error.addSuppressed(cleanup)
                    }
                }
                throw error
            }
        if (renderFailure == null) {
            // Native icon Tint can arrive before Home attaches during Hot Reload.
            if (!allowLiveTintSeed && rendererInitialTintState == null) {
                HomeRenderSession.onStatusIconTintUpdate(
                    PresentationStore.snapshot().statusIcons.appliedTint,
                )
            }
            logDiagnostic(
                level = Log.INFO,
                event = "renderer.attach",
                component = "renderer",
                state = "ready",
                "source" to source,
            )
        } else {
            logDiagnostic(
                level = Log.WARN,
                event = "renderer.attach",
                component = "renderer",
                state = "unavailable",
                "reason" to renderFailure,
                "source" to source,
            )
        }

        // If the new renderer is not ready, restore the native layout.
        if (prearmHome && !rendererReadyOnAttach) {
            if (homePrearmed) {
                SysUiPresentationOwner.deactivate("hotReload-prearm-renderer-not-ready")
            } else {
                SysUiHotReload.requestNativeHomeRelayoutAfterFailedTransfer(host)
            }
        }

        try {
            scheduleNativeSlotProbe(host = host, source = source, deferProbe = deferProbe)
        } catch (error: Throwable) {
            // A passive diagnostic must not invalidate an already attached native host.
            SysUiHotReload.rethrowFatal(error)
            log(Log.WARN, TAG, "Native slot diagnostic unavailable", error)
        }

        logDiagnostic(
            level = Log.INFO,
            event = "runtime.attach",
            component = "runtimeSession",
            state = "ready",
            "source" to source,
        )
    }

    private fun onHomeReadyChanged(
        host: Any,
        ready: Boolean,
        source: String,
        readinessSource: String,
    ) {
        if (failNativeGate.suspended || !FeaturePrefsOwner.current().enabled) {
            HomeRenderSession.setNativeHandoffActive(true)
            SysUiPresentationOwner.deactivate("feature-disabled:" + source)
            return
        }
        if (!ready) {
            val previouslyClaimed = SysUiPresentationOwner.homeClaimed()
            val visibilityBeforeRelease = HomeRenderSession.visibilityWitness()
            HomeRenderSession.setNativeHandoffActive(true)
            SysUiPresentationOwner.deactivate("readiness-lost:" + source)
            if (controlCenterSceneVisible) {
                reconcileCcHomeAuthority("home-readiness-lost")
            }
            logDiagnostic(
                level = Log.INFO,
                event = "presentation.cutover",
                component = "homePresentation",
                state = "native",
                "reason" to "owner-readiness-lost",
                "source" to source,
                "readinessSource" to readinessSource,
                "homeVisibilityBeforeRelease" to visibilityBeforeRelease,
                "previouslyClaimed" to previouslyClaimed,
            )
            return
        }
        // Missing mobile data is a diagnosable degradation, not an unsafe host.
        // Complete renderer and native ownership validation still gate cutover.
        when (val result = SysUiPresentationOwner.activate(host)) {
            is SysUiPresentationOwner.Result.Active -> {
                HomeRenderSession.setNativeHandoffActive(false)
                if (controlCenterSceneVisible) {
                    reconcileCcHomeAuthority("home-readiness-combined")
                }
                logDiagnostic(
                    level = Log.INFO,
                    event = "presentation.cutover",
                    component = "homePresentation",
                    state = "combined",
                    "source" to source,
                    "representedSlots" to result.representedSlots,
                    "maskedViews" to result.maskedViews,
                    "islandMotion" to "inherited-from-system_icon_area",
                )
            }
            is SysUiPresentationOwner.Result.Prepared -> {
                HomeRenderSession.setNativeHandoffActive(true)
                SysUiPresentationOwner.deactivate("unexpected-prepared")
                logDiagnostic(
                    level = Log.WARN,
                    event = "presentation.cutover",
                    component = "homePresentation",
                    state = "native",
                    "source" to source,
                    "reason" to "unexpected-prepared-state",
                    "fallback" to "native-systemui",
                )
            }
            is SysUiPresentationOwner.Result.Failure -> {
                HomeRenderSession.setNativeHandoffActive(true)
                SysUiPresentationOwner.deactivate("activation-failed")
                logDiagnostic(
                    level = Log.WARN,
                    event = "presentation.cutover",
                    component = "homePresentation",
                    state = "native",
                    "source" to source,
                    "reason" to result.reason,
                    "fallback" to "native-systemui",
                )
            }
            is SysUiPresentationOwner.Result.Inactive -> Unit
        }
    }

    private fun onHomeRuntimeFailure(reason: String) {
        if (retiredForHotReload) return
        HomeRenderSession.setNativeHandoffActive(true)
        val released = SysUiPresentationOwner.homeReleased()
        logDiagnostic(
            level = if (released) Log.WARN else Log.ERROR,
            event = "presentation.failNative",
            component = "homePresentation",
            state = if (released) "native" else "cleanup-incomplete",
            "reason" to reason,
            "fallback" to if (released) "native-systemui" else "unconfirmed",
        )
        if (!released) {
            onPresentationCallbackFailure("home-release-incomplete", IllegalStateException(reason))
        }
    }

    private fun scheduleNativeSlotProbe(
        host: Any,
        source: String,
        deferProbe: Boolean,
    ) {
        if (!deepDiagnosticsEnabled) {
            return
        }

        SysUiNetworkSource.bindingTopologyLines().forEach { line ->
            log(Log.INFO, TAG, line)
        }



        NativeStatusInventory.schedule(host, defer = deferProbe) { snapshot ->
            log(Log.INFO, TAG, snapshot.summary)
            log(Log.INFO, TAG, snapshot.hostLine)
            snapshot.entries.forEach { entry ->
                log(Log.INFO, TAG, entry.logLine)
            }
            snapshot.statusIconSubtree?.let { subtree ->
                log(Log.INFO, TAG, subtree.summary)
                subtree.entries.forEach { entry ->
                    log(Log.INFO, TAG, entry.logLine)
                }
                logDiagnostic(
                    level = Log.INFO,
                    event = "slot.probe",
                    component = "nativeSlot",
                            "source" to source,
                    "root" to subtree.rootClassName,
                    "children" to subtree.rootChildCount,
                    "nodes" to subtree.entries.size,
                    "truncated" to subtree.truncated,
                )
            }
        }
    }

    private fun onStatusHostCaptured(capture: SysUiHostRegistry.Capture) {
        try {
            SysUiPresentationRuntime.emitPassiveDiagnostic {
                logDiagnostic(
                    level = Log.INFO,
                    event = "host.capture",
                    component = "statusHost",
                    "identity" to capture.identity,
                    "replacement" to capture.replacement,
                )
            }
            attachHostRuntime(
                host = capture.host,
                source = if (capture.replacement) "hostReplacement" else "hostCapture",
            )
        } catch (error: Throwable) {
            retireFailedHostAttach(capture.host, error)
            throw error
        }
    }

    private fun retireFailedHostAttach(host: Any, error: Throwable) {
        if (SysUiHostRegistry.current() !== host) return

        // Retire independently; never replace the attach error with ordinary cleanup failures.
        fun retire(action: () -> Unit) {
            try {
                action()
            } catch (failure: Throwable) {
                SysUiHotReload.rethrowFatal(failure)
                if (failure !== error) error.addSuppressed(failure)
            }
        }
        retire { releaseFeatureOwnership("host-attach-failed") }
        retire { HomeRenderSession.detach() }
        retire { StatusBarStableSession.detach() }
        retire { SysUiCoreRuntime.detach() }
    }

    private fun bindRuntimeDiagnostics() {
        if (!BuildConfig.RUNTIME_DIAGNOSTICS) {
            DiagPrefsOwner.unbind()
            detailedDiagnosticsEnabled = BuildConfig.DEVELOPMENT_PROBES
            logDiagnostic(
                level = Log.INFO,
                event = "diagnostics.bind",
                component = "diagnostics",
                state = "disabled",
                "channel" to BuildConfig.BUILD_CHANNEL,
            )
            return
        }

        runCatching {
            DiagPrefsOwner.bind(
                prefs = getRemotePreferences(RUNTIME_REMOTE_PREFS_NAME),
                forceDetailed = BuildConfig.DEVELOPMENT_PROBES,
                onChanged = ::setDetailedDiagnosticsEnabled,
            )
        }.onSuccess { result ->
            logDiagnostic(
                level = Log.INFO,
                event = "diagnostics.bind",
                component = "diagnostics",
                state = "ready",
                "level" to if (result.detailed) "detailed" else "general",
                "transport" to "remote-preferences",
            )
        }.onFailure { error ->
            DiagPrefsOwner.unbind()
            detailedDiagnosticsEnabled = BuildConfig.DEVELOPMENT_PROBES
            SysUiHotReload.rethrowFatal(error)
            logDiagnostic(
                level = Log.WARN,
                event = "diagnostics.bind",
                component = "diagnostics",
                state = "unavailable",
                "reason" to (error.message ?: error.javaClass.simpleName),
            )
            log(Log.WARN, TAG, "Runtime diagnostics preference unavailable", error)
        }
    }

    private fun bindFeatureCfg() {
        runCatching {
            FeaturePrefsOwner.bind(
                source = getRemotePreferences(RUNTIME_REMOTE_PREFS_NAME),
                onChanged = ::onFeatureCfgChanged,
            )
        }.onSuccess { cfg ->
            logDiagnostic(
                level = Log.INFO,
                event = "runtimePreferences.bind",
                component = "featureSettings",
                state = "ready",
                "combinedStatusEnabled" to cfg.enabled,
                "keyguardEnabled" to cfg.keyguard,
                "aodEnabled" to cfg.aod,
                "transport" to "remote-preferences",
            )
        }.onFailure { error ->
            FeaturePrefsOwner.unbind()
            SysUiHotReload.rethrowFatal(error)
            onFeatureCfgChanged(
                FeaturePrefsOwner.current(),
                null,
            )
            logDiagnostic(
                level = Log.WARN,
                event = "runtimePreferences.bind",
                component = "featureSettings",
                state = "unavailable",
                "reason" to (error.message ?: error.javaClass.simpleName),
                "fallback" to "native-systemui",
            )
        }
    }

    // Retain native host-first delivery, with Main Looper fallback on failure.
    private fun postSettingsChangeToMain(dispatch: Runnable): Boolean {
        val hostView = SysUiHostRegistry.current() as? android.view.View
        if (hostView?.post(dispatch) == true) {
            PerformanceOwnedWorkCounters.ownedActivity(com.chaners.guiyuan.performance.OwnedActivityEvent.MAIN_DISPATCH_HOST_ACCEPTED)
            return true
        }
        val accepted = Handler(Looper.getMainLooper()).post(dispatch)
        PerformanceOwnedWorkCounters.ownedActivity(
            if (accepted) com.chaners.guiyuan.performance.OwnedActivityEvent.MAIN_DISPATCH_HANDLER_ACCEPTED
            else com.chaners.guiyuan.performance.OwnedActivityEvent.MAIN_DISPATCH_REJECTED,
        )
        return accepted
    }

    private fun onFeatureCfgChanged(
        cfg: FeatureCfg,
        transportNs: Long?,
    ) {
        if (retiredForHotReload) return
        if (Looper.myLooper() !== Looper.getMainLooper()) {
            val dispatch =
                Runnable {
                    onFeatureCfgChanged(
                        cfg = cfg,
                        transportNs = transportNs,
                    )
                }
            if (postSettingsChangeToMain(PerformanceOwnedWorkCounters.wrapDispatch(
                    com.chaners.guiyuan.performance.DispatchPath.FEATURE, dispatch,
                ))) return
            logDiagnostic(
                level = Log.ERROR,
                event = "featureSettings.dispatch",
                component = "combinedStatus",
                state = "error",
                "reason" to "main-thread-dispatch-failed",
                "combinedStatusEnabled" to cfg.enabled,
                "keyguardEnabled" to cfg.keyguard,
                "aodEnabled" to cfg.aod,
                "fallback" to "leave-current-native-ownership-unchanged",
            )
            return
        }

        if (cfg != FeaturePrefsOwner.current()) return
        if (cfg.enabled && !failNativeGate.allowManualEnable()) {
            logDiagnostic(
                level = Log.WARN,
                event = "featureSettings.changed",
                component = "combinedStatus",
                state = if (failNativeGate.restartRequired) "restart-required" else "runtime-suspended",
                "combinedStatusEnabled" to cfg.enabled,
                "fallback" to "native-systemui",
            )
            return
        }

        if (
            !cfg.enabled ||
            !cfg.keyguard ||
            cfg.aod
        ) {
            homeAodFallback = HomeAodFallback.NONE
        }
        // A disabled setting must remain committed even when native cleanup is incomplete.
        // Run every independent release before reporting an error; otherwise one failing
        // surface can strand another Guiyuan owner and roll back FeaturePrefsOwner's state.
        val cleanupError =
            if (!cfg.enabled) {
                runCatching {
                    releaseAll(
                        { HomeRenderSession.onFeatureCfgChanged(cfg) },
                        { KeyguardRenderSession.onFeatureCfgChanged(cfg) },
                        { CcRenderSession.onFeatureCfgChanged(cfg) },
                        { releaseFeatureOwnership("feature-disabled") },
                        { deactivateAodRuntime("feature-disabled") },
                        { deactivateKeyguardRuntime("feature-disabled") },
                        { refreshCcSourceEligibility("feature-settings") },
                    )
                }.exceptionOrNull()?.also(SysUiPresentationRuntime::throwIfFatal)
            } else {
                HomeRenderSession.onFeatureCfgChanged(cfg)
                HomeRenderSession.onPresentationStateChanged()
                KeyguardRenderSession.onFeatureCfgChanged(cfg)
                CcRenderSession.onFeatureCfgChanged(cfg)
                if (!cfg.keyguard) {
                    deactivateKeyguardRuntime("keyguard-feature-disabled")
                }
                if (!cfg.aod) {
                    deactivateAodRuntime("aod-feature-disabled")
                }
                SysUiKeyguardHostResolver.current()?.let { resolution ->
                    onKeyguardHostResolution(
                        resolution = resolution,
                        source = "feature-settings",
                    )
                }
                refreshCcSourceEligibility("feature-settings")
                null
            }

        val cleanupComplete =
            cfg.enabled || (cleanupError == null && SysUiPresentationOwner.allScenesReleased())
        if (!cfg.enabled) failNativeGate.manualDisableCompleted(cleanupComplete)
        val incomplete = cleanupError != null || !cleanupComplete

        logDiagnostic(
            level = if (incomplete) Log.ERROR else Log.INFO,
            event = "featureSettings.changed",
            component = "combinedStatus",
            state = when {
                incomplete -> "cleanup-incomplete"
                cfg.enabled -> "enabled"
                else -> "disabled"
            },
            "combinedStatusEnabled" to cfg.enabled,
            "keyguardEnabled" to cfg.keyguard,
            "aodEnabled" to cfg.aod,
            "preferenceTransportMs" to
                (
                    transportNs
                        ?.let { nanos -> nanos / 1_000_000.0 }
                        ?: "initial-bind"
                ),
            "reason" to (cleanupError?.message ?: if (!cleanupComplete) "native-owner-retirement-pending" else null),
            "fallback" to when {
                cfg.enabled -> "combined-status"
                incomplete -> "unconfirmed"
                else -> "native-systemui"
            },
            "restartScope" to (!cfg.enabled && failNativeGate.restartRequired),
        )
    }

    private fun releaseFeatureOwnership(source: String) {
        aodWindow = null
        clearBoundaryHandoff()
        homeAodFallback = HomeAodFallback.NONE
        homeAodOriginPending = false
        homeAodTargetPrearmPending = false
        controlCenterSceneEligible = false
        keyguardCcLeaseActive = false
        ccExpansion = 0f
        ccProjectionReadyForHandoff = false
        ccHomeYieldedToPanel = false
        ccNativeZeroAwaitingCommit = false
        // A failing surface must not prevent sibling native representations from returning.
        val failures = ArrayList<Throwable>(1)
        fun release(action: () -> Unit) {
            try {
                action()
            } catch (error: Throwable) {
                SysUiPresentationRuntime.throwIfFatal(error)
                failures.add(error)
            }
        }
        release { CcRenderSession.setSceneEligible(false) }
        release { CcTransitionOwner.setSceneEligible(false) }
        release { SysUiPresentationOwner.deactivateCc(source) }
        release { SysUiPresentationOwner.deactivateAod(source) }
        release { SysUiPresentationOwner.deactivateKeyguard(source) }
        release { SysUiPresentationOwner.deactivate(source) }
        release { NativeStatusObserver.deactivate() }
        release { HomeRenderSession.setNativeHandoffActive(true) }
        throwIfCleanupIncomplete("feature-ownership-release-incomplete", failures)
    }

    private fun bindSandbox() {
        runCatching {
            SandboxHost.bind(
                prefs = getRemotePreferences(SANDBOX_PREFS),
                canBind = { !retiredForHotReload },
            ) { received ->
                if (retiredForHotReload) return@bind
                // Steady HOME is the only consumer; never update CC/Keyguard/AOD scenes.
                HomeRenderSession.onPresentationStateChanged()
                runCatching {
                    logDiagnostic(
                        level = Log.INFO,
                        event = "sandbox.lease",
                        component = "sandbox",
                        state = if (received == null) "cleared" else "active",
                        "network" to received?.networkMode,
                        "airplane" to received?.airplaneMode,
                        "wifiState" to received?.wifiState,
                        "wifiBars" to received?.wifiSignalLevel,
                        "dualEnabled" to received?.simCards?.let { it == PreviewSimCards.BOTH },
                        "dualEffective" to (received?.dualLevels != null),
                        "sim1Bars" to received?.mobileSignalLevel,
                        "sim2Bars" to received?.sim2SignalLevel,
                        "battery" to received?.batteryPercent,
                    )
                }.onFailure(SysUiHotReload::rethrowFatal)
            }
        }.onFailure { error ->
            SandboxHost.unbind()
            SysUiHotReload.rethrowFatal(error)
            log(Log.WARN, TAG, "Steady sandbox unavailable", error)
        }
    }

    private fun onPerformanceActivityRequest(raw: String?) {
        PerformanceActivityHost.onRequest(raw, runtimeSessionBeganElapsedMs) { summary ->
            if (!retiredForHotReload) {
                logDiagnostic(
                    level = Log.INFO,
                    event = "performance.activitySummary",
                    component = "performance",
                    state = "complete",
                    "requestToken" to summary.token,
                    "observedFromElapsedMs" to summary.observedFromElapsedMs,
                    "observedUntilElapsedMs" to summary.observedUntilElapsedMs,
                    "modelEvaluations" to summary.modelEvaluations,
                    "modelChanges" to summary.modelChanges,
                    com.chaners.guiyuan.performance.ModelLocationEvidence.FIELD to summary.modelLocations?.encode(summary.modelChanges),
                    "redrawRequests" to summary.redrawRequests,
                    "completedDraws" to summary.completedDraws,
                    "modelTimingSamples" to summary.modelTiming?.samples,
                    "modelTimingTotalNs" to summary.modelTiming?.totalNs,
                    "modelTimingMaxNs" to summary.modelTiming?.maxNs,
                    "drawTimingSamples" to summary.drawTiming?.samples,
                    "drawTimingTotalNs" to summary.drawTiming?.totalNs,
                    "drawTimingMaxNs" to summary.drawTiming?.maxNs,
                    "modelTimingBandsV1" to summary.modelTiming?.verifiedBands()?.joinToString(","),
                    "drawTimingBandsV1" to summary.drawTiming?.verifiedBands()?.joinToString(","),
                    com.chaners.guiyuan.performance.StateReceiptEvidence.FIELD to summary.stateReceipts?.encode(),
                    com.chaners.guiyuan.performance.StatePathTimingEvidence.FIELD to summary.statePathTiming?.encode(summary.stateReceipts, summary.observedUntilElapsedMs - summary.observedFromElapsedMs),
                    com.chaners.guiyuan.performance.SlowPathEvidence.FIELD to summary.slowPaths?.encode(summary.observedUntilElapsedMs - summary.observedFromElapsedMs),
                    com.chaners.guiyuan.performance.OwnedWorkTiming.FIELD_V2 to summary.ownedWorkTiming?.encode(),
                    com.chaners.guiyuan.performance.OwnedActivityEvidence.FIELD to summary.ownedActivity?.encode(),
                    com.chaners.guiyuan.performance.DispatchTimingEvidence.FIELD to summary.dispatchTiming?.encode(),
                    "ccVisibilityReceipts" to summary.ccVisibility?.receipts,
                    "ccVisibleHiddenPairs" to summary.ccVisibility?.visibleHiddenPairs,
                    "redrawSourceModel" to summary.redrawEvidence?.model,
                    "redrawSourceTint" to summary.redrawEvidence?.tint,
                    "redrawSourceVisual" to summary.redrawEvidence?.visual,
                    "redrawSourceViewport" to summary.redrawEvidence?.viewport,
                    "redrawSourceOther" to summary.redrawEvidence?.other,
                    "redrawDirectTransition" to summary.redrawEvidence?.nativeTransition,
                    "redrawVisibilityRevealed" to summary.redrawEvidence?.visibilityRevealed,
                    "redrawVisibilityRedundant" to summary.redrawEvidence?.redundantVisible,
                    "ccNativeFractionReceipts" to summary.ccExpansionEvidence?.fractionReceipts,
                    "ccFullRangeVisibleHiddenPairs" to summary.ccExpansionEvidence?.fullRangeVisibleHiddenPairs,
                    "build" to BuildConfig.BUILD_ID,
                )
            }
        }
    }

    private fun bindVisualCfg() {
        visualChangeLog.clear()
        runCatching {
            VisualPrefsOwner.bind(
                source = getRemotePreferences(RUNTIME_REMOTE_PREFS_NAME),
                onAxisRequest = ::onFontAxisRequest,
                onPerformanceRequest = ::onPerformanceActivityRequest,
                onChanged = ::onVisualCfgChanged,
            )
        }.onSuccess { settings ->
            logDiagnostic(
                level = Log.INFO,
                event = "runtimePreferences.bind",
                component = "visualSettings",
                state = "ready",
                "layout" to settings.layout.persistedValue,
                "mobileFollowsBattery" to settings.mobileFollowsBatteryColor,
                "networkFollowsBattery" to settings.centerFollowsBatteryColor,
                "batteryNumber" to settings.showTopReadout,
                "chargingIcon" to settings.showChargingIcon,
                "batteryNumberFollowsBattery" to settings.topTextFollowsBatteryColor,
                "chargingIconFollowsBattery" to
                    settings.topChargingIconFollowsBatteryColor,
                "transport" to "remote-preferences",
            )
        }.onFailure { error ->
            VisualPrefsOwner.unbind()
            SysUiHotReload.rethrowFatal(error)
            logDiagnostic(
                level = Log.WARN,
                event = "runtimePreferences.bind",
                component = "visualSettings",
                state = "unavailable",
                "reason" to (error.message ?: error.javaClass.simpleName),
            )
        }
    }

    // An app data reset loses the received axis report, not SystemUI's font source.
    private fun onFontAxisRequest() {
        if (retiredForHotReload) return
        if (Looper.myLooper() !== Looper.getMainLooper()) {
            val task = PerformanceOwnedWorkCounters.wrapDispatch(
                com.chaners.guiyuan.performance.DispatchPath.FONT, Runnable { onFontAxisRequest() },
            )
            val accepted = Handler(Looper.getMainLooper()).post(task)
            PerformanceOwnedWorkCounters.ownedActivity(
                if (accepted) com.chaners.guiyuan.performance.OwnedActivityEvent.FONT_DISPATCH_ACCEPTED
                else com.chaners.guiyuan.performance.OwnedActivityEvent.FONT_DISPATCH_REJECTED,
            )
            return
        }
        // A request refreshes delivery, not a verified unchanged font.
        fontAxisReported = false
        PerformanceOwnedWorkCounters.measureOwnedWork(com.chaners.guiyuan.performance.OwnedWorkPath.FONT_REFRESH) {
            refreshMobilePresentation(forceRefresh = true)
        }
    }

    private fun onVisualCfgChanged(
        visual: VisualCfg,
    ) {
        if (retiredForHotReload) return
        if (Looper.myLooper() !== Looper.getMainLooper()) {
            val dispatch =
                Runnable {
                    onVisualCfgChanged(visual)
                }
            if (postSettingsChangeToMain(PerformanceOwnedWorkCounters.wrapDispatch(
                    com.chaners.guiyuan.performance.DispatchPath.VISUAL, dispatch,
                ))) return
            logDiagnostic(
                level = Log.ERROR,
                event = "visualSettings.dispatch",
                component = "renderer",
                state = "error",
                "reason" to "main-thread-dispatch-failed",
                "fallback" to "retain-last-visual-settings",
            )
            return
        }

        if (visual != VisualPrefsOwner.current()) {
            return
        }

        if (reportedFontSelection != visual.typography) {
            // Refresh the native Wi-Fi receipt before publishing the new selection's report.
            SysUiNetworkSource.seedRestoredWifiStandard()?.let(StatusStateStore::updateWifiStandard)
            refreshMobilePresentation(forceRefresh = true, forceFontReport = true)
        }
        HomeRenderSession.onVisualCfgChanged(visual)
        KeyguardRenderSession.onVisualCfgChanged(visual)
        CcRenderSession.onVisualCfgChanged(visual)
        SysUiPresentationOwner.onVisualCfgChanged()
        // A changed SIM display preference needs no additional radio event.
        onPresentationStateChanged()
        visualChangeLog.record(visual, detailedDiagnosticsEnabled)
    }

    private fun logVisualChange(visual: VisualCfg, adjustment: VisualAdjustment?) {
        if (retiredForHotReload || !detailedDiagnosticsEnabled) return
        if (adjustment != null) {
            logDiagnostic(
                level = Log.INFO,
                event = "visualSettings.changed",
                component = "renderer",
                "setting" to adjustment.setting,
                "previousValue" to adjustment.from,
                "finalValue" to adjustment.to,
                "updates" to adjustment.updates,
                "layout" to visual.layout.persistedValue,
            )
        } else {
            logDiagnostic(
                level = Log.INFO,
                event = "visualSettings.changed",
                component = "renderer",
                "layout" to visual.layout.persistedValue,
                "combinedScale" to visual.combinedScale,
                "wifiSizeScale" to visual.wifiScale,
                "mobileTypeSizeScale" to visual.mobileTypeScale,
                "mobileFollowsBattery" to visual.mobileFollowsBatteryColor,
                "networkFollowsBattery" to visual.centerFollowsBatteryColor,
                "batteryNumber" to visual.showTopReadout,
                "chargingIcon" to visual.showChargingIcon,
                "batteryNumberFollowsBattery" to visual.topTextFollowsBatteryColor,
                "chargingIconFollowsBattery" to
                    visual.topChargingIconFollowsBatteryColor,
            )
        }
    }

    private fun logCurrentDiagnosticsHealth() {
        val state =
            when {
                !BuildConfig.RUNTIME_DIAGNOSTICS -> "disabled"
                DiagPrefsOwner.isBound -> "ready"
                else -> "unavailable"
            }
        logDiagnostic(
            level = if (state == "unavailable") Log.WARN else Log.INFO,
            event = "diagnostics.snapshot",
            component = "diagnostics",
            state = state,
            "level" to if (detailedDiagnosticsEnabled) "detailed" else "general",
            "channel" to BuildConfig.BUILD_CHANNEL,
        )
    }

    private fun unbindRuntimeDiagnostics() {
        DiagPrefsOwner.unbind()
    }

    private fun setDetailedDiagnosticsEnabled(enabled: Boolean) {
        val previous = detailedDiagnosticsEnabled
        detailedDiagnosticsEnabled = enabled
        if (!enabled) visualChangeLog.cancelPending()
        if (previous != detailedDiagnosticsEnabled) {
            if (deepDiagnosticsEnabled) {
                SysUiTintSource.resetDiagnosticProbes()
            }
            logDiagnostic(
                level = Log.INFO,
                event = "diagnostics.level",
                component = "diagnostics",
                state = if (DiagPrefsOwner.isBound) "ready" else "unavailable",
                "level" to if (detailedDiagnosticsEnabled) "detailed" else "general",
            )
        }
    }

    private fun rotateDiagnosticSession() {
        runtimeSessionId = newRuntimeSessionId()
        runtimeSessionBeganElapsedMs = SystemClock.elapsedRealtime()
        diagnosticSequence.set(0L)
        renderTraceSequence.set(0L)
        lastBatteryNumberProbeSummary = null
        lastMobileTargetProbeSummary = null
        ccPeerGeometryStage = -1
        ccPeerGeometrySamples = 0
    }

    private fun beginRenderTrace(source: String): RuntimeRenderTrace? {
        if (!deepDiagnosticsEnabled) {
            return null
        }

        return RuntimeRenderTrace(
            id = renderTraceSequence.incrementAndGet(),
            source = source,
            sourceNanos = SystemClock.elapsedRealtimeNanos(),
        )
    }

    private fun markStateCommitted(trace: RuntimeRenderTrace?): RuntimeRenderTrace? =
        trace?.withStateCommitted(SystemClock.elapsedRealtimeNanos())

    private fun markPresentationCommitted(trace: RuntimeRenderTrace?): RuntimeRenderTrace? =
        trace?.withPresentationCommitted(SystemClock.elapsedRealtimeNanos())

    private fun onRenderLatencySample(sample: RuntimeRenderLatencySample) {
        if (!deepDiagnosticsEnabled) {
            return
        }

        logDiagnostic(
            level = Log.INFO,
            event = "pipeline.latency",
            component = "renderLatency",
            "traceId" to sample.traceId,
            "source" to sample.source,
            "sourceToStateUs" to sample.sourceToStateUs,
            "sourceToPresentationUs" to sample.sourceToPresentationUs,
            "stateToPresentationUs" to sample.stateToPresentationUs,
            "stateToModelUs" to sample.stateToModelUs,
            "presentationToModelUs" to sample.presentationToModelUs,
            "modelToDrawUs" to sample.modelToDrawUs,
            "sourceToDrawUs" to sample.sourceToDrawUs,
            "commitMainThread" to sample.committedOnMainThread,
            "sampling" to "latest-visible-change-only",
            "healthSnapshot" to false,
        )
    }

    private fun newRuntimeSessionId(): String =
        BuildConfig.BUILD_ID + "-" +
            Process.myPid() + "-" +
            SystemClock.elapsedRealtime().toString(36)

    private fun logRuntimeEvent(event: String) {
        if (!detailedDiagnosticsEnabled) return
        log(Log.INFO, TAG, event)
        // Take one read-only native frame when a real capacity clamp occurs.
        if (event.startsWith("controlCenterPresentation fakePeerCapacity state=bounded")) {
            CcTransitionOwner.capacityGeometryProbe()?.let { witness ->
                logDiagnostic(
                    level = Log.INFO,
                    event = "transition.capacityWitness",
                    component = "controlCenterProjection",
                    state = "pre-native-reservation-write",
                    "nativeFrame" to witness,
                )
            }
        }
    }

    private fun logDiagnostic(
        level: Int,
        event: String,
        component: String,
        state: String,
        vararg fields: Pair<String, Any?>,
    ) {
        writeDiagnostic(level, event, component, state, fields)
    }

    private fun logDiagnostic(
        level: Int,
        event: String,
        component: String,
        vararg fields: Pair<String, Any?>,
    ) {
        writeDiagnostic(level, event, component, null, fields)
    }

    private fun writeDiagnostic(
        level: Int,
        event: String,
        component: String,
        state: String?,
        fields: Array<out Pair<String, Any?>>,
    ) {
        val values =
            buildMap {
                fields.forEach { (key, value) ->
                    if (value != null) {
                        put(key, value.toString())
                    }
                }
                put("sessionId", runtimeSessionId)
                put("uptimeMs", SystemClock.elapsedRealtime().toString())
                put("sequence", diagnosticSequence.incrementAndGet().toString())
            }
        log(
            level,
            TAG,
            DiagProtocol.format(
                event = event,
                component = component,
                state = state,
                fields = values,
            ),
        )
    }

    private companion object {
        const val TAG = "CombinedStatus"
        const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        const val SETTINGS_PACKAGE = "com.android.settings"
        const val SETTINGS_RELOAD = "guiyuan.settings"
    }
}
