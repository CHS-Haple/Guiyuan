package com.chaners.guiyuan.xposed

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.telephony.SubscriptionManager
import android.view.View
import android.view.ViewGroup
import com.chaners.guiyuan.xposed.network.SysUiDefaultDataSubSource
import com.chaners.guiyuan.xposed.network.SysUiNetworkSource
import com.chaners.guiyuan.xposed.network.SignalStrength

internal object NativePresentationResolver {
    fun resolve(
        state: StatusStateStore.Snapshot,
        defaultDataSubscriptionId: Int =
            SysUiDefaultDataSubSource.currentSubscriptionId(),
        pendingMobileTypeDrawable: Drawable? = null,
    ): Snapshot {
        val bindings =
            SysUiNetworkSource.mobilePresentationBindings()
                .filter { binding -> binding.root.isAttachedToWindow }
        val semanticActiveSubIds = linkedSetOf<Int>()
        val boundSubscriptionIds = collectBoundSubscriptionIds(state, bindings, semanticActiveSubIds)
        val platformSubscriptions = bindings.firstOrNull()?.root?.context?.let(::activeSubscriptions)
        val platformActive = platformSubscriptions?.mapTo(linkedSetOf<Int>()) { it.first }
        val resolvedActive =
            NativeSubscriptionPolicy.resolveActiveSubIds(
                boundSubscriptionIds = boundSubscriptionIds,
                semanticActiveSubscriptionIds = semanticActiveSubIds,
                authoritativeActiveSubscriptionIds =
                    platformActive,
            )
        val activeBindingSubIds = resolvedActive.subscriptionIds
        val slotSubscriptionIds =
            NativeSubscriptionPolicy.resolveSlotSubscriptions(
                activeBindingSubIds,
                platformSubscriptions,
            )
        val activeBindings = bindings.filter { it.subscriptionId in activeBindingSubIds }
        val visible = activeBindings.filter { it.root.visibility == View.VISIBLE }

        val mode = classifyPresentation(activeBindings, visible, activeBindingSubIds.size)

        val effectiveDataSubscriptionId =
            defaultDataSubscriptionId
                .takeIf { subscriptionId -> subscriptionId >= 0 }
                ?: activeBindingSubIds.firstOrNull()

        val target = selectNativePresentationRoot(mode, visible, effectiveDataSubscriptionId)

        val networkTypeSubscriptionId =
            NativeSubscriptionPolicy.selectNetworkTypeSubscriptionId(
                effectiveDataSubscriptionId = effectiveDataSubscriptionId,
                presentationRootSubscriptionId = target?.subscriptionId,
                boundSubscriptionIds = activeBindingSubIds,
            )
        val networkType = resolvePresentedNetworkType(
            networkTypeSubscriptionId, activeBindings, pendingMobileTypeDrawable, bindings.isEmpty(),
        )

        return Snapshot(
            mode = mode,
            boundRoots = bindings.size,
            activeBoundRoots = activeBindings.size,
            visibleRoots = visible.size,
            activeSubscriptionIds = activeBindingSubIds.sorted(),
            slotSubscriptionIds = slotSubscriptionIds,
            activeSubsAuthoritative = resolvedActive.authoritative,
            platformActiveSubscriptionIds = platformActive,
            presentationRootSubscriptionId = target?.subscriptionId,
            effectiveDataSubscriptionId = effectiveDataSubscriptionId,
            networkTypeSubscriptionId = networkTypeSubscriptionId,
            networkType = networkType,
        )
    }

    private fun classifyPresentation(
        activeBindings: List<SysUiNetworkSource.MobilePresentationBinding>,
        visible: List<SysUiNetworkSource.MobilePresentationBinding>,
        activeSubscriptionCount: Int,
    ): Mode = NativeSubscriptionPolicy.classify(
        boundRoots = activeBindings.size,
        visibleRoots = visible.size,
        activeSubscriptions = activeSubscriptionCount,
        stackedVisible = visible.isEmpty() && activeSubscriptionCount == 2 &&
            hasVisibleStackedSibling(activeBindings.first().root),
    )

    /** Retain native binding order while collecting only semantically confirmed SIMs. */
    private fun collectBoundSubscriptionIds(
        state: StatusStateStore.Snapshot,
        bindings: List<SysUiNetworkSource.MobilePresentationBinding>,
        semanticActiveIds: MutableSet<Int>,
    ): List<Int> = bindings.map { binding ->
        val subscriptionId = binding.subscriptionId
        val signal = state.mobile[subscriptionId]?.signal
        if (signal != null && signal !is SignalStrength.Unknown) {
            semanticActiveIds.add(subscriptionId)
        }
        subscriptionId
    }

    // In stacked mode the OEM hides both per-SIM roots. The sibling is presentation evidence only.
    private fun hasVisibleStackedSibling(root: ViewGroup): Boolean {
        val group = root.parent as? ViewGroup ?: return false
        val stacked = NativeStatusSlots.findSlotView(group, "stacked_mobile") ?: return false
        return stacked.isAttachedToWindow && stacked.visibility == View.VISIBLE &&
            stacked.javaClass.name == "com.android.systemui.statusbar.pipeline.mobile.ui.view.ModernStatusBarStackedMobileView"
    }

    private fun selectNativePresentationRoot(
        mode: Mode,
        visible: List<SysUiNetworkSource.MobilePresentationBinding>,
        effectiveDataSubscriptionId: Int?,
    ): SysUiNetworkSource.MobilePresentationBinding? =
        when (mode) {
            Mode.DUAL_AGGREGATED, Mode.SINGLE -> visible.firstOrNull()
            Mode.DUAL_SEPARATE -> visible.firstOrNull {
                it.subscriptionId == effectiveDataSubscriptionId
            } ?: visible.firstOrNull()
            Mode.DUAL_STACKED -> null
            Mode.UNKNOWN -> visible.firstOrNull()
        }

    private fun resolvePresentedNetworkType(
        subscriptionId: Int?,
        activeBindings: List<SysUiNetworkSource.MobilePresentationBinding>,
        pendingMobileTypeDrawable: Drawable?,
        noNativeBindings: Boolean,
    ): NetworkType? {
        val target = subscriptionId?.let { id ->
            activeBindings.firstOrNull { it.subscriptionId == id }
        }
        return target?.let { binding ->
            NativeMobileTypePresentation.resolveNetworkType(
                root = binding.root,
                pendingMobileTypeDrawable = pendingMobileTypeDrawable,
            )
        } ?: if (noNativeBindings) {
            resolveUnboundNativeType(pendingMobileTypeDrawable)
        } else {
            null
        }
    }

    // Binder callbacks are not replayed for an existing SystemUI icon after Hot Reload.
    // A sole visible native mobile view supplies its label, not an invented SIM binding.
    private fun resolveUnboundNativeType(pendingMobileTypeDrawable: Drawable?): NetworkType? {
        val host = SysUiHostRegistry.current() ?: return null
        val group = NativeParticipantAccess.groupFor(host) ?: return null
        if (group.childCount > 64) return null

        var candidate: ViewGroup? = null
        for (index in 0 until group.childCount) {
            val root = group.getChildAt(index)
            if (
                root.javaClass.simpleName != "ModernStatusBarMobileView" ||
                NativeStatusSlots.resourceEntryName(root) != "mobile_combo" ||
                root !is ViewGroup ||
                !root.isAttachedToWindow ||
                root.visibility != View.VISIBLE
            ) {
                continue
            }
            if (candidate != null) return null
            candidate = root
        }
        return candidate?.let { NativeMobileTypePresentation.resolveNetworkType(it, pendingMobileTypeDrawable) }
    }

    internal data class ActiveBindingResolution(
        val subscriptionIds: Set<Int>,
        val authoritative: Boolean,
    )

    internal enum class Mode {
        SINGLE,
        DUAL_SEPARATE,
        DUAL_STACKED,
        DUAL_AGGREGATED,
        UNKNOWN,
    }

    internal enum class NetworkTypeSource {
        MOBILE_TYPE_DRAWABLE,
        MOBILE_TYPE_SINGLE,
    }

    internal data class NetworkType(
        val label: String,
        val enhanced: Boolean,
        val source: NetworkTypeSource,
        val typeface: Typeface? = null,
        val fontPath: String? = null,
        val weight: NativeFontWeight? = null,
    )


    private fun activeSubscriptions(context: Context): List<Pair<Int, Int>>? {
        val manager =
            context.getSystemService(SubscriptionManager::class.java)
                ?: return null

        // null means the platform source is unavailable; an empty list is authoritative.
        return SysUiPresentationRuntime.optionalNativeRead {
            manager.activeSubscriptionInfoList
                ?.mapNotNull { info ->
                    info.takeIf { it.subscriptionId >= 0 }
                        ?.let { it.subscriptionId to it.simSlotIndex }
                }
        }
    }

    internal data class Snapshot(
        val mode: Mode,
        val boundRoots: Int,
        val activeBoundRoots: Int = boundRoots,
        val visibleRoots: Int,
        val activeSubscriptionIds: List<Int>,
        val slotSubscriptionIds: Map<Int, Int> = emptyMap(),
        val activeSubsAuthoritative: Boolean = false,
        val platformActiveSubscriptionIds: Set<Int>? = null,
        val presentationRootSubscriptionId: Int?,
        val effectiveDataSubscriptionId: Int?,
        val networkTypeSubscriptionId: Int?,
        val networkType: NetworkType?,
        val mobileFont: NativeMobileFont? = null,
    ) {
        // Diagnostic values are stable; only the source fact controls rendering.
        val activeSubscriptionAuthority: String
            get() = if (activeSubsAuthoritative) {
                "subscription-manager"
            } else {
                "pipeline-semantic-fallback"
            }

        val nativeMobileReplacementReady: Boolean
            get() {
                val platform = platformActiveSubscriptionIds
                // A partially bound dual-SIM host must not masquerade as single SIM.
                if (platform != null &&
                    (platform.size != activeSubscriptionIds.size ||
                        activeSubscriptionIds.any { it !in platform })
                ) {
                    return false
                }
                return when (mode) {
                    Mode.SINGLE ->
                        activeSubscriptionIds.size == 1 &&
                            visibleRoots == 1

                    Mode.DUAL_AGGREGATED ->
                        activeSubscriptionIds.size >= 2 &&
                            visibleRoots == 1

                    Mode.DUAL_SEPARATE,
                    Mode.DUAL_STACKED,
                    Mode.UNKNOWN,
                    -> false
                }
            }
    }


}
