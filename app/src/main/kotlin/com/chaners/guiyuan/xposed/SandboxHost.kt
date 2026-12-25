package com.chaners.guiyuan.xposed

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.chaners.guiyuan.sandbox.SANDBOX_DATA_KEY
import com.chaners.guiyuan.performance.OwnedActivityEvent
import com.chaners.guiyuan.sandbox.SANDBOX_LEASE_MS
import com.chaners.guiyuan.sandbox.SandboxLease
import com.chaners.guiyuan.sandbox.rethrowSandboxFatal
import com.chaners.guiyuan.ui.screens.PreviewSandboxUiState
import com.chaners.guiyuan.ui.screens.PreviewSysUiResources
import com.chaners.guiyuan.ui.screens.PreviewRenderOptions
import com.chaners.guiyuan.ui.screens.toRenderModel
import com.chaners.guiyuan.xposed.prefs.FeaturePrefsOwner
import com.chaners.guiyuan.xposed.prefs.VisualPrefsOwner
import com.chaners.guiyuan.xposed.prefs.PrefListenerRetirement
import com.chaners.guiyuan.ui.screens.previewCenterSource

// Temporary Home presentation only. Native state continues updating underneath.
internal object SandboxHost {
    private val handler = Handler(Looper.getMainLooper())
    private var source: SharedPreferences? = null
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private val listenerRetirement = PrefListenerRetirement(
        OwnedActivityEvent.SANDBOX_LISTENER_REMOVED, OwnedActivityEvent.SANDBOX_LISTENER_REMOVE_FAILED,
    )
    private var onChanged: ((PreviewSandboxUiState?) -> Unit)? = null
    @Volatile private var current: SandboxLease? = null
    private var resources: PreviewSysUiResources? = null
    private val expiry = Runnable { refresh() }

    fun bind(
        prefs: SharedPreferences,
        canBind: () -> Boolean,
        changed: (PreviewSandboxUiState?) -> Unit,
    ) {
        // A bind posted before Hot Reload may arrive after the old owner was retired.
        if (!canBind()) return
        if (Looper.myLooper() !== Looper.getMainLooper()) {
            handler.post { bind(prefs, canBind, changed) }
            return
        }
        unbind()
        source = prefs
        onChanged = changed
        val observer =
            SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, key ->
                if (key == SANDBOX_DATA_KEY && changedPrefs === source) {
                    handler.post {
                        if (changedPrefs === source) refresh()
                    }
                }
            }
        listener = observer
        prefs.registerOnSharedPreferenceChangeListener(observer)
        PerformanceOwnedWorkCounters.ownedActivity(OwnedActivityEvent.SANDBOX_LISTENER_REGISTERED)
        refresh()
    }

    fun unbind() {
        if (Looper.myLooper() !== Looper.getMainLooper()) {
            handler.post { unbind() }
            return
        }
        handler.removeCallbacks(expiry)
        val notify = if (current != null) onChanged else null
        current = null
        val prefs = source
        val observer = listener
        // Retire state before entering the framework listener and notifying renderers.
        source = null
        listener = null
        onChanged = null
        resources = null
        try {
            listenerRetirement.unregister(prefs, observer)
        } finally {
            notify?.invoke(null)
        }
    }

    fun active(): Boolean = validLease() != null

    private fun validLease(): SandboxLease? {
        val lease = current ?: return null
        if (!lease.valid(SystemClock.elapsedRealtime(), System.currentTimeMillis())) {
            handler.post { refresh() }
            return null
        }
        return lease
    }

    fun model(context: Context): RenderModel? {
        val lease = validLease() ?: return null
        return runCatching {
            val resolver = resources ?: PreviewSysUiResources(context.applicationContext).also {
                resources = it
            }
            val native = PresentationStore.snapshot().mobilePresentation?.mobileFont
            if (lease.state.dataMobileNetwork ==
                com.chaners.guiyuan.ui.screens.PreviewMobileNetwork.FIVE_GA &&
                lease.state.previewCenterSource() ==
                com.chaners.guiyuan.ui.screens.PreviewCenterSource.MOBILE &&
                native == null
            ) {
                null
            } else {
                val model = lease.state.toRenderModel(
                    resolver,
                    PreviewRenderOptions(
                        dualSignalEnabled = VisualPrefsOwner.current().dualSignal,
                        mobileFont = native,
                        lowBatteryThreshold = FeaturePrefsOwner.current().lowBatteryThreshold,
                        nativeLowColor = StatusStateStore.snapshot().battery?.lowSystemColor,
                        fontSelection = VisualPrefsOwner.current().typography,
                    ),
                )
                val center = model.centerIndicator as? com.chaners.guiyuan.xposed.network.CenterIndicator.Wifi
                val nativeStyle = StatusStateStore.snapshot().wifiStandard.style
                    ?.takeIf { it.typography.selection == VisualPrefsOwner.current().typography }
                if (center != null && nativeStyle != null) {
                    // The sandbox supplies its own native-resource geometry if the
                    // real status icon has not been measured. Its font stays live.
                    val style = nativeStyle.copy(placement = nativeStyle.placement ?: center.standard.style?.placement)
                    model.copy(centerIndicator = center.copy(standard = center.standard.copy(style = style)))
                } else model
            }
        }.getOrElse { error ->
            rethrowSandboxFatal(error)
            null
        }
    }

    private fun refresh() {
        handler.removeCallbacks(expiry)
        val next =
            source
                ?.let { prefs ->
                    runCatching { SandboxLease.decode(prefs.getString(SANDBOX_DATA_KEY, null)) }
                        .getOrElse { error ->
                            rethrowSandboxFatal(error)
                            null
                        }
                }
                ?.takeIf { it.valid(SystemClock.elapsedRealtime(), System.currentTimeMillis()) }
        val previous = current
        current = next
        if (next != null) {
            val remaining = (next.elapsedAt + SANDBOX_LEASE_MS - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            handler.postDelayed(expiry, remaining + 1L)
        }
        if ((previous?.state != next?.state) || (previous == null) != (next == null)) {
            onChanged?.invoke(next?.state)
        }
    }
}
