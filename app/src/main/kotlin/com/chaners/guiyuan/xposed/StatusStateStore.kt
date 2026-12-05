package com.chaners.guiyuan.xposed

import android.os.Bundle
import com.chaners.guiyuan.xposed.battery.BatterySemanticState
import com.chaners.guiyuan.xposed.network.SignalStrength
import com.chaners.guiyuan.xposed.network.WifiStandardState

internal object StatusStateStore {
    @Volatile
    private var current = Snapshot()

    fun snapshot(): Snapshot = current

    @Synchronized
    fun updateBattery(state: BatteryState): Snapshot? {
        val previous = current.battery
        if (previous == state) return null
        val next = state.withRetainedChargingIcon(previous)
        if (previous == next) return null

        current = current.copy(battery = next)
        return current
    }

    @Synchronized
    fun updateBatteryChargingIcon(resourceId: Int): Snapshot? {
        val battery = current.battery ?: return null
        if (!battery.charging || resourceId <= 0 || battery.chargingIconResId == resourceId) return null

        val next = battery.copy(chargingIconResId = resourceId)

        current = current.copy(battery = next)
        return current
    }

    @Synchronized
    fun updateWifi(state: WifiState): Snapshot? {
        if (current.wifi == state) {
            return null
        }

        current = current.copy(
            wifi = state,
            wifiActivityResId = if (state is WifiState.Visible) current.wifiActivityResId else null,
            wifiActivityObserved = current.wifiActivityObserved || state is WifiState.Hidden,
            wifiStandard = if (state is WifiState.Hidden) WifiStandardState() else current.wifiStandard,
        )
        return current
    }

    @Synchronized
    fun updateWifiStandard(state: WifiStandardState): Snapshot? {
        if (current.wifiStandard == state) return null
        current = current.copy(wifiStandard = state)
        return current
    }

    @Synchronized
    fun updateWifiActivity(resourceId: Int?): Snapshot? {
        // Explicit absence is an observation too: an older Hot Reload snapshot
        // must not restore a resource after a newer collector has cleared it.
        // The OEM activity drawable can arrive before WifiIcon.Visible during a
        // network handoff. Keep that fresh resource independently of the Wi-Fi
        // icon's visibility; the RenderModel gates actual drawing on Wifi.
        // Entering WifiState.Hidden already clears an older stale resource.
        val next = resourceId?.takeIf { it > 0 }
        val changed = current.wifiActivityResId != next
        if (!changed && current.wifiActivityObserved) return null
        current = current.copy(
            wifiActivityResId = next,
            wifiActivityObserved = true,
        )
        return current.takeIf { changed }
    }

    @Synchronized
    fun updateMobileActivity(subscriptionId: Int, resourceId: Int?): Snapshot? =
        commitMobileActivityReceipt(subscriptionId, resourceId, observeResource = true, visible = null)

    // The resource collector supplies a paired drawable and visibility receipt.
    @Synchronized
    fun updateMobileActivityResource(
        subscriptionId: Int,
        resourceId: Int?,
        visible: Boolean,
    ): Snapshot? =
        commitMobileActivityReceipt(subscriptionId, resourceId, observeResource = true, visible = visible)

    // Visibility-only observations cannot change drawable identity.
    @Synchronized
    fun updateMobileActivityVisibility(
        subscriptionId: Int,
        visible: Boolean,
    ): Snapshot? =
        commitMobileActivityReceipt(subscriptionId, null, observeResource = false, visible = visible)

    // All callers hold the writer monitor. Publish one complete snapshot even
    // when the native collector reports both resource and visibility together.
    // A null resource is explicit absence only when observeResource is true.
    private fun commitMobileActivityReceipt(
        subscriptionId: Int,
        resourceId: Int?,
        observeResource: Boolean,
        visible: Boolean?,
    ): Snapshot? {
        if (subscriptionId < 0) return null
        val before = current
        val nextResourceId = resourceId?.takeIf { it > 0 }
        val resourceChanged = observeResource && before.mobileActivityResIds[subscriptionId] != nextResourceId
        val firstResourceObservation = observeResource && subscriptionId !in before.mobileActivityObservedIds
        val visibilityChanged = visible != null && (subscriptionId in before.mobileActivityShownIds) != visible
        val firstVisibilityObservation = visible != null && subscriptionId !in before.mobileActivityVisibilityObservedIds
        if (!resourceChanged && !firstResourceObservation && !visibilityChanged && !firstVisibilityObservation) {
            return null
        }

        val nextResources = if (resourceChanged) {
            before.mobileActivityResIds.toSortedMap().apply {
                if (nextResourceId == null) remove(subscriptionId)
                else put(subscriptionId, nextResourceId)
            }
        } else before.mobileActivityResIds
        current = before.copy(
            mobileActivityResIds = nextResources,
            mobileActivityObservedIds = if (firstResourceObservation) {
                before.mobileActivityObservedIds + subscriptionId
            } else before.mobileActivityObservedIds,
            mobileActivityShownIds = when {
                !visibilityChanged -> before.mobileActivityShownIds
                visible == true -> before.mobileActivityShownIds + subscriptionId
                else -> before.mobileActivityShownIds - subscriptionId
            },
            mobileActivityVisibilityObservedIds = if (firstVisibilityObservation) {
                before.mobileActivityVisibilityObservedIds + subscriptionId
            } else before.mobileActivityVisibilityObservedIds,
        )
        // Preserve the resource-only API's observation-without-render-change result.
        return current.takeIf { resourceChanged || visible != null }
    }

    @Synchronized
    fun updateAirplaneMode(enabled: Boolean): Snapshot? {
        if (current.airplaneMode == enabled) {
            return null
        }

        val recoveryPending =
            current.airplaneMode == true &&
                !enabled
        val mobile =
            if (recoveryPending) {
                current.mobile.mapValuesTo(sortedMapOf<Int, MobileState>()) { (_, state) ->
                    state.copy(signal = SignalStrength.Unknown)
                }
            } else {
                current.mobile
            }

        current =
            current.copy(
                mobile = mobile,
                mobileActivityResIds = if (enabled) emptyMap() else current.mobileActivityResIds,
                mobileActivityShownIds = if (enabled) emptySet() else current.mobileActivityShownIds,
                mobileActivityObservedIds = if (enabled) {
                    current.mobileActivityObservedIds + current.mobileActivityResIds.keys
                } else current.mobileActivityObservedIds,
                airplaneMode = enabled,
                mobileRecoveryPending = recoveryPending,
            )
        return current
    }

    @Synchronized
    fun completeMobileRecoveryIfReady(
        preferredSubscriptionId: Int,
        mobileTypeReady: Boolean,
        mobileDataEnabled: Boolean?,
    ): Snapshot? {
        if (!current.mobileRecoveryPending) {
            return null
        }

        val preferredReady =
            preferredSubscriptionId >= 0 &&
                current.mobile[preferredSubscriptionId]?.signal is SignalStrength.Level
        val signalReady =
            preferredReady ||
                (
                    preferredSubscriptionId < 0 &&
                        current.mobile.values.any { state ->
                            state.signal is SignalStrength.Level
                        }
                )
        val presentationReady =
            mobileTypeReady ||
                mobileDataEnabled == false

        if (!signalReady || !presentationReady) {
            return null
        }

        current = current.copy(mobileRecoveryPending = false)
        return current
    }

    @Synchronized
    fun updateMobileSignal(
        subscriptionId: Int,
        signal: SignalStrength,
    ): Snapshot? {
        if (subscriptionId < 0) return null
        val previous = current.mobile[subscriptionId]?.signal ?: SignalStrength.Unknown
        if (previous == signal) return null
        val next = MobileState(signal = signal)

        val mobile = current.mobile.toSortedMap()
        mobile[subscriptionId] = next
        current = current.copy(mobile = mobile)
        return current
    }

    @Synchronized
    fun exportHotReloadState(): Bundle = HotReloadSnapshotCodec.export(current)

    @Synchronized
    fun restoreHotReloadState(bundle: Bundle?): Snapshot {
        if (bundle == null) {
            current = Snapshot()
            return current
        }

        // New hooks can report state before the saved snapshot is restored.
        val observed = current
        current = HotReloadSnapshotMergePolicy.merge(
            saved = HotReloadSnapshotCodec.restore(bundle),
            fresh = observed,
        )
        return current
    }

    internal data class Snapshot(
        val battery: BatteryState? = null,
        val wifi: WifiState = WifiState.Unknown,
        val wifiActivityResId: Int? = null,
        val wifiActivityObserved: Boolean = false,
        val mobile: Map<Int, MobileState> = emptyMap(),
        val mobileActivityResIds: Map<Int, Int> = emptyMap(),
        val mobileActivityObservedIds: Set<Int> = emptySet(),
        val mobileActivityShownIds: Set<Int> = emptySet(),
        val mobileActivityVisibilityObservedIds: Set<Int> = emptySet(),
        val airplaneMode: Boolean? = null,
        val mobileRecoveryPending: Boolean = false,
        val wifiStandard: WifiStandardState = WifiStandardState(),
    )

    internal data class BatteryState(
        val percent: Int,
        val charging: Boolean,
        val semanticState: BatterySemanticState? = null,
        val systemSemanticColor: Int? = null,
        val chargingIconResId: Int? = null,
        val lowSystemColor: Int? = null,
    ) {
        fun withRetainedChargingIcon(previous: BatteryState?): BatteryState =
            if (charging && chargingIconResId == null && previous?.charging == true) {
                copy(chargingIconResId = previous.chargingIconResId)
            } else {
                this
            }
    }

    internal sealed interface WifiState {
        data object Unknown : WifiState
        data object Hidden : WifiState

        data class Visible(
            val iconResId: Int?,
            val signal: SignalStrength,
            val internetValidated: Boolean? = null,
        ) : WifiState
    }

    internal data class MobileState(
        val signal: SignalStrength = SignalStrength.Unknown,
    )

}
