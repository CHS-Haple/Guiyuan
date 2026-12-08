package com.chaners.guiyuan

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.chaners.guiyuan.settings.FEATURE_PREFS
import com.chaners.guiyuan.settings.COMBINED_STATUS_VISUAL_PREFS_NAME
import com.chaners.guiyuan.settings.DIAG_PREFS
import com.chaners.guiyuan.settings.DIAG_SNAPSHOT_REQUEST_KEY
import com.chaners.guiyuan.settings.isDiagKey
import com.chaners.guiyuan.settings.RUNTIME_REMOTE_PREFS_NAME
import com.chaners.guiyuan.settings.RuntimeSnapshot
import com.chaners.guiyuan.settings.putRuntimeSnapshot
import com.chaners.guiyuan.settings.readRuntimeSnapshot
import com.chaners.guiyuan.settings.SETTINGS_ENTRY_PREFS
import com.chaners.guiyuan.settings.isFeatureKey
import com.chaners.guiyuan.settings.isSettingsEntryKey
import com.chaners.guiyuan.settings.isVisualPreferenceKey
import com.chaners.guiyuan.settings.migrateVisualPrefsIfNeeded
import com.chaners.guiyuan.sandbox.SandboxClient
import com.chaners.guiyuan.ui.screens.PreviewSandboxUiState
import com.chaners.guiyuan.system.PerformanceActivityClient
import com.chaners.guiyuan.system.PerformanceSession
import com.chaners.guiyuan.system.PerformanceInterruption
import com.chaners.guiyuan.system.RestartTarget
import com.chaners.guiyuan.system.ScopeRestart
import com.chaners.guiyuan.system.XposedStatus
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class GyApplication :
    Application(),
    XposedServiceHelper.OnServiceListener {

    private val diagPrefs: SharedPreferences by lazy {
        getSharedPreferences(DIAG_PREFS, Context.MODE_PRIVATE)
    }

    private val featurePrefs: SharedPreferences by lazy {
        getSharedPreferences(FEATURE_PREFS, Context.MODE_PRIVATE)
    }

    private val visualPrefs: SharedPreferences by lazy {
        getSharedPreferences(COMBINED_STATUS_VISUAL_PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val settingsPrefs: SharedPreferences by lazy {
        getSharedPreferences(SETTINGS_ENTRY_PREFS, Context.MODE_PRIVATE)
    }

    @Volatile
    private var xposedService: XposedService? = null

    @Volatile
    private var lastMirror: Pair<XposedService, RuntimeSnapshot>? = null

    private val fontAxisRequestId = SystemClock.elapsedRealtimeNanos().coerceAtLeast(1L)

    private val performanceSessionDelegate = lazy {
        PerformanceSession(
            this,
            PerformanceActivityClient { xposedService },
            config = { readRuntimeSnapshot(settingsPrefs, diagPrefs, featurePrefs, visualPrefs) },
        )
    }
    internal val performanceSession by performanceSessionDelegate

    private val sandbox = SandboxClient { xposedService }
    internal val sandboxActive = sandbox.active

    internal fun startSandbox(state: PreviewSandboxUiState) = sandbox.start(state)
    internal fun updateSandbox(state: PreviewSandboxUiState) = sandbox.update(state)
    internal fun stopSandbox() = sandbox.stop()

    private val handler = Handler(Looper.getMainLooper())
    private val pendingScope = MutableStateFlow<ScopeRequest?>(null)
    internal val scopeRequestInFlight: Flow<Boolean> =
        pendingScope.map { it != null }.distinctUntilChanged()
    internal val scopeRequestActive: Boolean
        get() = pendingScope.value != null

    private val pendingReload = MutableStateFlow<HotReloadPending?>(null)
    internal val hotReloadInFlight: Flow<Boolean> =
        pendingReload.map { it != null }.distinctUntilChanged()
    internal val hotReloadActive: Boolean
        get() = pendingReload.value != null
    private val _xposedStatus =
        MutableStateFlow<XposedStatus>(XposedStatus.Checking)
    internal val xposedStatus: StateFlow<XposedStatus> =
        _xposedStatus.asStateFlow()

    private val bindTimeout =
        Runnable {
            if (
                xposedService == null &&
                _xposedStatus.value == XposedStatus.Checking
            ) {
                _xposedStatus.value = XposedStatus.FrameworkUnavailable
            }
        }

    private val runtimePrefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            val runtimeKey = when {
                prefs === diagPrefs -> isDiagKey(key)
                prefs === featurePrefs -> isFeatureKey(key)
                prefs === visualPrefs -> isVisualPreferenceKey(key)
                prefs === settingsPrefs -> isSettingsEntryKey(key)
                else -> false
            }
            if (runtimeKey) {
                if (performanceSessionDelegate.isInitialized()) {
                    performanceSession.interrupt(PerformanceInterruption.CONFIGURATION_CHANGED)
                }
                xposedService?.let(::syncRuntime)
            }
        }

    override fun onCreate() {
        super.onCreate()
        migrateVisualPrefsIfNeeded(visualPrefs)
        diagPrefs.registerOnSharedPreferenceChangeListener(runtimePrefsListener)
        featurePrefs.registerOnSharedPreferenceChangeListener(runtimePrefsListener)
        visualPrefs.registerOnSharedPreferenceChangeListener(runtimePrefsListener)
        settingsPrefs.registerOnSharedPreferenceChangeListener(runtimePrefsListener)
        XposedServiceHelper.registerListener(this)
        handler.postDelayed(
            bindTimeout,
            XPOSED_BIND_TIMEOUT_MS,
        )
    }

    override fun onServiceBind(service: XposedService) {
        // Framework Binder callbacks are not confined to the UI thread.
        handler.post {
            handler.removeCallbacks(bindTimeout)
            if (xposedService !== service) {
                if (xposedService != null && performanceSessionDelegate.isInitialized()) performanceSession.manualConnectionLost()
                sandbox.stop()
                finishScopeRequest(false)
                finishHotReload()
            }
            xposedService = service
            lastMirror = null
            syncRuntime(service)
            refreshXposedStatus(service)
        }
    }

    override fun onServiceDied(service: XposedService) {
        handler.post {
            if (xposedService === service) {
                if (performanceSessionDelegate.isInitialized()) performanceSession.manualConnectionLost()
                sandbox.stop()
                xposedService = null
                lastMirror = null
                finishScopeRequest(false)
                finishHotReload()
                _xposedStatus.value = XposedStatus.FrameworkUnavailable
            }
        }
    }

    override fun onTerminate() {
        sandbox.stop()
        diagPrefs.unregisterOnSharedPreferenceChangeListener(runtimePrefsListener)
        featurePrefs.unregisterOnSharedPreferenceChangeListener(runtimePrefsListener)
        visualPrefs.unregisterOnSharedPreferenceChangeListener(runtimePrefsListener)
        settingsPrefs.unregisterOnSharedPreferenceChangeListener(runtimePrefsListener)
        handler.removeCallbacks(bindTimeout)
        xposedService = null
        lastMirror = null
        pendingScope.value = null
        pendingReload.value = null
        super.onTerminate()
    }

    // One-shot observation through the existing remote preference transport.
    // The module does not replay a stored request when binding a new generation.
    internal suspend fun <T> withDiagnosticsSnapshotRequest(read: suspend (String?) -> T): T {
        val service = xposedService ?: return read(null)
        val remote = withContext(Dispatchers.IO) { diagnosticsRemotePreferences(service) }
            ?: return read(null)
        val token = UUID.randomUUID().toString()
        try {
            val published = withContext(Dispatchers.IO) {
                publishDiagnosticsRequest(service, remote, token)
            }
            return read(token.takeIf { published })
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                clearDiagnosticsRequest(remote, token)
            }
        }
    }

    private fun diagnosticsRemotePreferences(service: XposedService): SharedPreferences? =
        diagnosticsExchange {
            service.takeIf { it.apiVersion >= 102 && SYS_UI_PROCESS in it.scope }
                ?.getRemotePreferences(RUNTIME_REMOTE_PREFS_NAME)
        }

    private fun publishDiagnosticsRequest(
        service: XposedService,
        remote: SharedPreferences,
        token: String,
    ): Boolean {
        if (xposedService !== service) return false
        return diagnosticsExchange {
            remote.edit()?.putString(DIAG_SNAPSHOT_REQUEST_KEY, token)?.commit() == true
        } == true
    }

    private fun clearDiagnosticsRequest(remote: SharedPreferences, token: String) {
        diagnosticsExchange {
            if (remote.getString(DIAG_SNAPSHOT_REQUEST_KEY, null) == token) {
                remote.edit()?.remove(DIAG_SNAPSHOT_REQUEST_KEY)?.commit()
            }
        }
    }

    private fun <T> diagnosticsExchange(action: () -> T): T? =
        runCatching(action).onFailure { error ->
            if (error !is Exception || error is CancellationException) throw error
            Log.w(TAG, "Diagnostics snapshot exchange failed", error)
        }.getOrNull()

    internal fun refreshXposedStatus() {
        xposedService?.let(::refreshXposedStatus)
    }

    // The framework's scope is authoritative, independent of UI feature toggles.
    fun enabledScopes(): Set<String>? {
        val service = xposedService ?: return null
        if (service.apiVersion < 102) return null
        return runCatching { service.scope.toSet() }
            .onFailure { Log.w(TAG, "Unable to read enabled scopes", it) }
            .getOrNull()
    }

    fun settingsInScope(): Boolean = enabledScopes()?.contains(SETTINGS_PROCESS) == true

    // Check both pending framework operations before taking ownership of a Root restart.
    internal fun canRestartScopes(): Boolean =
        pendingScope.value == null && pendingReload.value == null && !ScopeRestart.isRunning

    internal fun restartScopes(targets: Set<RestartTarget>): Boolean {
        if (!canRestartScopes()) return false
        return ScopeRestart.start(this, targets) { refreshXposedStatus() }
    }

    fun requestSettingsScope(onComplete: (Boolean) -> Unit): Boolean =
        requestScope(SETTINGS_PROCESS, onComplete)

    fun requestSysUiScope(onComplete: (Boolean) -> Unit): Boolean =
        requestScope(SYS_UI_PROCESS, onComplete)

    private fun requestScope(pkg: String, onComplete: (Boolean) -> Unit): Boolean {
        val service = xposedService ?: return false
        if (service.apiVersion < 102 || !canRestartScopes()) return false

        val inScope = runCatching { pkg in service.scope }
            .getOrElse { return false }
        if (inScope) {
            refreshXposedStatus(service)
            onComplete(true)
            return true
        }

        val request = ScopeRequest(service, onComplete)
        pendingScope.value = request
        return runCatching {
            service.requestScope(
                listOf(pkg),
                object : XposedService.OnScopeEventListener {
                    override fun onScopeRequestApproved(scope: List<String>) {
                        mainExecutor.execute {
                            if (xposedService === request.service && pendingScope.value === request) {
                                refreshXposedStatus(request.service)
                                finishScopeRequest(
                                    runCatching { pkg in service.scope }.getOrDefault(false),
                                )
                            }
                        }
                    }

                    override fun onScopeRequestFailed(message: String) {
                        Log.w(TAG, "Scope request failed: $message")
                        mainExecutor.execute {
                            if (xposedService === request.service && pendingScope.value === request) {
                                finishScopeRequest(false)
                            }
                        }
                    }
                },
            )
            true
        }.getOrElse { throwable ->
            if (pendingScope.value === request) pendingScope.value = null
            Log.w(TAG, "Unable to request $pkg scope: " + throwable.message)
            false
        }
    }

    private fun finishScopeRequest(granted: Boolean) {
        val request = pendingScope.value ?: return
        pendingScope.value = null
        request.onComplete(granted)
    }

    fun hotReloadSysUi(): Boolean {
        val service = xposedService ?: return false
        if (service.apiVersion < 102 || !canRestartScopes()) return false

        val target =
            runCatching {
                service.runningTargets.firstOrNull { it.processName == SYS_UI_PROCESS }
            }.getOrElse { throwable ->
                Log.w(TAG, "Unable to query running targets: " + throwable.message)
                return false
            } ?: return false

        val pending = HotReloadPending(service)
        pendingReload.value = pending
        return runCatching {
            service.hotReloadModule(target, null) { process, result ->
                Log.i(
                    TAG,
                    "Hot reload completed process=" + process.processName + " result=" + result,
                )
                mainExecutor.execute {
                    if (xposedService === pending.service && pendingReload.value === pending) {
                        refreshXposedStatus(pending.service)
                        finishHotReload()
                    }
                }
            }
            true
        }.getOrElse { throwable ->
            if (pendingReload.value === pending) pendingReload.value = null
            Log.w(TAG, "Unable to request hot reload: " + throwable.message)
            false
        }
    }

    private fun finishHotReload() {
        pendingReload.value = null
    }

    private fun refreshXposedStatus(service: XposedService) {
        _xposedStatus.value =
            runCatching {
                XposedStatus.Connected(
                    apiVersion = service.apiVersion,
                    scopes = service.scope.toSet(),
                    runningTargets = service.runningTargets.associate { it.processName to it.state },
                )
            }.getOrElse { throwable ->
                Log.w(
                    TAG,
                    "Unable to query Xposed runtime status: " + throwable.message,
                )
                XposedStatus.QueryUnavailable
            }
    }

    // App prefs are authoritative; replay on bind, retry after errors, skip identical commits.
    private fun syncRuntime(service: XposedService) {
        val snapshot = readRuntimeSnapshot(settingsPrefs, diagPrefs, featurePrefs, visualPrefs)
        val previous = lastMirror
        if (previous?.first === service && previous.second == snapshot) return

        runCatching {
            val remote = service.getRemotePreferences(RUNTIME_REMOTE_PREFS_NAME)
            val editor = remote.edit() ?: error("remote preference editor unavailable")
            editor.putRuntimeSnapshot(snapshot, fontAxisRequestId)
            check(editor.commit()) { "remote preference commit failed" }
            if (xposedService === service) lastMirror = service to snapshot
        }.onFailure { throwable ->
            lastMirror = null
            Log.w(
                TAG,
                "Unable to mirror runtime preferences: " + throwable.message,
            )
        }
    }

    private class ScopeRequest(
        val service: XposedService,
        val onComplete: (Boolean) -> Unit,
    )

    private class HotReloadPending(val service: XposedService)

    private companion object {
        const val TAG = "CombinedStatus[App]"
        const val SYS_UI_PROCESS = "com.android.systemui"
        const val SETTINGS_PROCESS = "com.android.settings"
        const val XPOSED_BIND_TIMEOUT_MS = 1_000L
    }
}
