package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.xposed.network.SignalStrength

// Network evidence excludes typeface identities and weights, which have their own record.
internal fun mobilePresentationFields(
    presentation: NativePresentationResolver.Snapshot,
    mobile: Map<Int, StatusStateStore.MobileState>,
): List<Pair<String, Any?>> {
    val platformIds = presentation.platformActiveSubscriptionIds?.sorted()
    return listOf(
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
