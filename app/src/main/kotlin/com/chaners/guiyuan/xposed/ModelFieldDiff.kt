package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.ModelField

/** Describes differing presentation fields, not the callback or root cause. */
internal fun changedModelFields(before: RenderModel?, after: RenderModel?, preview: Boolean): Int {
    fun bit(field: ModelField) = 1 shl field.ordinal
    if (preview) return bit(ModelField.PREVIEW)
    if (before == null || after == null) return bit(ModelField.INITIAL)
    var mask = 0
    if (before.batteryPercent != after.batteryPercent ||
        before.charging != after.charging ||
        before.chargingIconResId != after.chargingIconResId ||
        before.batterySemanticState != after.batterySemanticState ||
        before.batterySystemSemanticColor != after.batterySystemSemanticColor) {
        mask = mask or bit(ModelField.BATTERY)
    }
    if (before.centerIndicator != after.centerIndicator) mask = mask or bit(ModelField.CENTER)
    if (before.networkActivityResId != after.networkActivityResId) mask = mask or bit(ModelField.NETWORK_ACTIVITY)
    if (before.mobileLevel != after.mobileLevel ||
        before.mobileUnavailableMark != after.mobileUnavailableMark ||
        before.dualMobileLevels != after.dualMobileLevels) {
        mask = mask or bit(ModelField.MOBILE_SIGNAL)
    }
    if (before.effectiveDataSubscriptionId != after.effectiveDataSubscriptionId) {
        mask = mask or bit(ModelField.SUBSCRIPTION)
    }
    if (before.vpnVisible != after.vpnVisible) mask = mask or bit(ModelField.VPN)
    return if (mask == 0) bit(ModelField.OTHER) else mask
}
