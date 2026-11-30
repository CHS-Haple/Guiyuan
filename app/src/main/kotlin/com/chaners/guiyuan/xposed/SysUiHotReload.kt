package com.chaners.guiyuan.xposed

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import com.chaners.guiyuan.xposed.network.SysUiNetworkSource
import com.chaners.guiyuan.xposed.network.SignalStrength
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedModuleInterface.HotReloadedParam
import io.github.libxposed.api.XposedModuleInterface.HotReloadingParam

internal object SysUiHotReload {
    internal fun rethrowFatal(error: Throwable) = SysUiFatal.rethrow(error)

    internal sealed interface PrepareResult {
        data class Ready(
            val host: Any,
            val wifiRoots: Int,
            val mobileRoots: Int,
            val tintTransferred: Boolean,
            val controlCenterCompactReady: Boolean,
        ) : PrepareResult

        data class Unavailable(
            val reason: String,
            val wifiRoots: Int = 0,
            val mobileRoots: Int = 0,
        ) : PrepareResult
    }

    internal data class HookTakeover(
        val removedHooks: Int,
        val classLoader: ClassLoader,
    )

    // Mobile type can fail native from its verified SystemUI view after a rootless handoff.
    // A visible Wi-Fi state without its model cannot be reseeded safely.
    internal fun networkTransferReady(
        wifi: StatusStateStore.WifiState,
        boundWifiRoots: Int,
    ): Boolean =
        wifi !is StatusStateStore.WifiState.Visible || boundWifiRoots > 0

    // A live native mobile root is not proof that the next generation has received
    // an authoritative level; unlike Wi-Fi, mobile has no verified restore seed.
    internal fun mobileTransferReady(
        snapshot: StatusStateStore.Snapshot,
        nativeHomeSubscriptions: List<Int>,
    ): Boolean =
        snapshot.airplaneMode == true ||
            nativeHomeSubscriptions.all { id ->
                when (snapshot.mobile[id]?.signal) {
                    is SignalStrength.Level, SignalStrength.Unavailable -> true
                    else -> false
                }
            }

    fun prepare(
        param: HotReloadingParam,
    ): PrepareResult {
        if (!SysUiHostHook.isReady) {
            return PrepareResult.Unavailable("status-host-hook-not-ready")
        }

        val host =
            SysUiHostRegistry.current()
                ?: return PrepareResult.Unavailable("status-host-not-captured")
        // A captured host can survive detachment; it must not own the next generation.
        if ((host as? View)?.isAttachedToWindow != true) {
            return PrepareResult.Unavailable("status-host-detached")
        }
        val snapshot = StatusStateStore.snapshot()
        val stableTint = HomeRenderSession.currentTintState()
        val bindingCounts = SysUiNetworkSource.hotReloadBindingCounts()
        if (!networkTransferReady(snapshot.wifi, bindingCounts.first)) {
            return PrepareResult.Unavailable(
                reason = "visible-wifi-binding-missing",
                wifiRoots = bindingCounts.first,
                mobileRoots = bindingCounts.second,
            )
        }

        val nativeMobileSubscriptions =
            SysUiNetworkSource.mobilePresentationBindings().map { it.subscriptionId }
        if (!mobileTransferReady(snapshot, nativeMobileSubscriptions)) {
            return PrepareResult.Unavailable(
                reason = "native-mobile-signal-transfer-missing",
                wifiRoots = bindingCounts.first,
                mobileRoots = bindingCounts.second,
            )
        }

        val transfer =
            HotReloadTransfer.capture(
                host = host,
                state = StatusStateStore.exportHotReloadState(),
                bindings = SysUiNetworkSource.exportHotReloadBindings(),
                controlCenterHomeEligible =
                    SysUiCcSource.currentHomeEligibility(),
                tint = stableTint,
                controlCenterFakeHost =
                    CcRenderSession.hotReloadHost(),
            ) ?: return PrepareResult.Unavailable(
                reason = "state-transfer-capture-failed",
                wifiRoots = bindingCounts.first,
                mobileRoots = bindingCounts.second,
            )

        runCatching {
            param.setSavedInstanceState(transfer)
        }.getOrElse { error ->
            rethrowFatal(error)
            return PrepareResult.Unavailable(
                reason = error.message ?: error.javaClass.simpleName,
                wifiRoots = bindingCounts.first,
                mobileRoots = bindingCounts.second,
            )
        }

        return PrepareResult.Ready(
            host = host,
            wifiRoots = bindingCounts.first,
            mobileRoots = bindingCounts.second,
            tintTransferred = stableTint != null,
            // V10 retires native CC layout before the new module can adopt it.
            controlCenterCompactReady = false,
        )
    }

    fun retireOnMain(cleanup: () -> Unit): Boolean {
        val main = Looper.getMainLooper()
        if (Looper.myLooper() === main) {
            cleanup()
            return true
        }
        val handler = Handler(main)
        return MainThreadRetire(handler::post, handler::removeCallbacks).run(cleanup)
    }

    @Suppress("TooGenericExceptionCaught")
    fun releaseOldHooks(param: HotReloadedParam): Int =
        param.oldHookHandles.count { it.unhookFailed() }

    @Suppress("TooGenericExceptionCaught")
    fun takeOverHooks(
        param: HotReloadedParam,
        onCaptured: (SysUiHostRegistry.Capture) -> Unit,
    ): HookTakeover? {
        val oldHandles = param.oldHookHandles
        val hostHandle = SysUiHostHook.findOwnedHandle(oldHandles)
            ?: run {
                val failed = releaseOldHooks(param)
                if (failed > 0) {
                    error("status-host-hook-missing-cleanup-failed:$failed")
                }
                return null
            }
        val classLoader = hostHandle.executable.declaringClass.classLoader
            ?: return null

        var removed = 0
        oldHandles.forEach { handle ->
            if (handle !== hostHandle) {
                try {
                    handle.unhook()
                } catch (error: Throwable) {
                    rethrowFatal(error)
                    throw IllegalStateException("stale-hook-unhook-failed", error)
                }
                removed += 1
            }
        }

        SysUiHostHook.replace(
            handle = hostHandle,
            onCaptured = onCaptured,
        )

        return HookTakeover(
            removedHooks = removed,
            classLoader = classLoader,
        )
    }

    // Preserve native for any incomplete in-place Home transfer; never prearm
    // outside an eligible Hot Reload or when native replacement is unavailable.
    internal fun shouldPrearmHome(
        transferEligible: Boolean,
        featureEnabled: Boolean,
        mobileReady: Boolean,
        batteryReady: Boolean,
    ): Boolean =
        transferEligible && featureEnabled && mobileReady && batteryReady

    // Failure-only native fallback. Ordinary same-host transfer must not
    // add a second native relayout after the new presentation is ready.
    fun requestNativeHomeRelayoutAfterFailedTransfer(host: Any?) {
        val view = host as? ViewGroup ?: return
        val reflow = {
            if (view.isAttachedToWindow) {
                val battery =
                    (0 until view.childCount)
                        .map(view::getChildAt)
                        .firstOrNull {
                            it.javaClass.name ==
                                "com.android.systemui.statusbar.views.MiuiStatusBatteryContainer"
                        } as? ViewGroup
                val icons =
                    battery?.let { parent ->
                        (0 until parent.childCount)
                            .map(parent::getChildAt)
                            .firstOrNull {
                                it.javaClass.name ==
                                    "com.android.systemui.statusbar.views.MiuiStatusIconContainer"
                            }
                    }
                (icons ?: view).requestLayout()
            }
        }
        if (Looper.myLooper() === Looper.getMainLooper()) reflow() else view.post(reflow)
    }

    fun restoreTransfer(param: HotReloadedParam): HotReloadTransfer.Restored? =
        HotReloadTransfer.restore(param.savedInstanceState)
}
