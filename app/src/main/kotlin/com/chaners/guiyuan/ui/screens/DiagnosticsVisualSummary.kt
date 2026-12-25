package com.chaners.guiyuan.ui.screens

import android.content.Context
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.BatteryColorSlot
import com.chaners.guiyuan.settings.FontFamilyChoice
import com.chaners.guiyuan.settings.FontWeightMode
import com.chaners.guiyuan.system.LogEntry
import java.util.Locale

/** Render current deltas and retain compatibility with older single-adjustment logs. */
internal fun visualSettingChangeSummary(context: Context, entry: LogEntry, separator: String): String? {
    val singleKey = entry.fields["setting"]
    val from = entry.fields["previousValue"]
    val to = entry.fields["finalValue"]
    if (singleKey != null && from != null && to != null) {
        return visualTransition(context, singleKey, from, to)
    }
    return entry.fields.filterKeys { it.startsWith("change.") }.mapNotNull { (key, value) ->
        val endpoints = value.split(" → ", limit = 2)
        if (endpoints.size == 2) visualTransition(context, key.removePrefix("change."), endpoints[0], endpoints[1])
        else null
    }.joinToString(separator).takeIf(String::isNotBlank)
}

private fun visualTransition(context: Context, key: String, from: String, to: String): String {
    val colorSlot = BatteryColorSlot.entries.firstOrNull { key.endsWith(".${it.name}") }
    val label = visualSettingLabels[key]?.let(context::getString)
        ?: colorSlot?.let {
            val kind = if (key.startsWith("batteryMode.")) R.string.battery_color_source else R.string.battery_colors
            context.getString(batteryColorSlotLabel(it)) + " · " + context.getString(kind)
        }
        ?: key
    return "$label: ${visualValue(context, key, from)} → ${visualValue(context, key, to)}"
}

private fun visualValue(context: Context, key: String, value: String): String {
    val res = when {
        key == "fontFamily" -> FontFamilyChoice.entries.firstOrNull { it.name == value }?.let(::fontFamilyLabel)
        key == "fontWeightMode" -> FontWeightMode.entries.firstOrNull { it.name == value }?.let(::fontWeightMethodLabel)
        key == "topChargingIconOnLeft" -> if (value == "true") R.string.battery_charging_position_left else R.string.battery_charging_position_right
        key == "fixedLowerOpening" -> if (value == "true") R.string.battery_lower_opening_fixed else R.string.battery_lower_opening_follow
        value == "true" -> R.string.diagnostics_log_switch_on
        value == "false" -> R.string.diagnostics_log_switch_off
        else -> null
    }
    if (res != null) return context.getString(res)
    if (key == "vpnNetworkColor" || key.startsWith("batteryColor.")) {
        return value.toIntOrNull()?.let { String.format(Locale.ROOT, "#%08X", it) }
            ?: if (value == "none") context.getString(R.string.battery_color_no_fixed_color) else value
    }
    return value
}

private val visualSettingLabels = mapOf(
    "layout" to R.string.content_layout_title,
    "dualSignal" to R.string.dual_signal_title,
    "dualRowDotArrangement" to R.string.dual_row_signal_dot_arrangement_title,
    "singleRowDotArrangement" to R.string.single_row_signal_dot_arrangement_title,
    "bothSidesShowActivity" to R.string.both_sides_activity_title,
    "bothSidesHideIdleActivity" to R.string.both_sides_idle_activity_title,
    "bothSidesBottomCharging" to R.string.both_sides_charging_title,
    "fixedLowerOpening" to R.string.battery_lower_opening_title,
    "mobileFollowsBatteryColor" to R.string.mobile_follow_battery_color,
    "centerFollowsBatteryColor" to R.string.center_follow_battery_color,
    "showTopReadout" to R.string.battery_top_readout,
    "topTextFollowsBatteryColor" to R.string.battery_text_follow_battery_color,
    "showChargingIcon" to R.string.battery_charging_icon,
    "topChargingIconOnLeft" to R.string.battery_top_charging_icon_position,
    "topChargingIconFollowsBatteryColor" to R.string.charging_icon_follow_battery_color,
    "fillFollowsRetract" to R.string.battery_fill_follow_retract,
    "ccTintTransition" to R.string.control_center_tint_transition,
    "fontFamily" to R.string.font_family_title,
    "fontWeightMode" to R.string.font_weight_mode_title,
    "wifiStandardMode" to R.string.wifi_standard_display,
    "batteryColorPreset" to R.string.battery_colors,
    "bothSidesActivityScale" to R.string.both_sides_activity_size,
    "bothSidesActivityOffsetY" to R.string.both_sides_activity_vertical_offset,
    "bothSidesChargingOffsetY" to R.string.both_sides_charging_vertical_offset,
    "mobileTypeBottomOffsetY" to R.string.mobile_type_bottom_offset,
    "topTextScale" to R.string.battery_top_text_size,
    "topTextWeight" to R.string.battery_top_text_weight,
    "topOffsetY" to R.string.top_info_vertical_offset,
    "wifiOffsetY" to R.string.wifi_vertical_offset,
    "mobileTypeOffsetY" to R.string.mobile_type_vertical_offset,
    "curvedSignalDotOffsetY" to R.string.mobile_signal_dot_vertical_offset,
    "horizontalSignalDotOffsetY" to R.string.mobile_signal_dot_vertical_offset,
    "bothSidesSignalDotOffsetY" to R.string.mobile_signal_dot_vertical_offset,
    "topChargingIconScale" to R.string.battery_top_charging_icon_size,
    "combinedScale" to R.string.combined_size,
    "outerWeightScale" to R.string.outer_weight,
    "wifiScale" to R.string.wifi_size,
    "wifiWeight" to R.string.wifi_weight,
    "airplaneScale" to R.string.airplane_size,
    "airplaneWeight" to R.string.airplane_weight,
    "noSimScale" to R.string.no_sim_size,
    "mobileTypeScale" to R.string.mobile_type_size,
    "mobileTypeWeight" to R.string.mobile_type_weight,
    "wifiStandardScale" to R.string.wifi_standard_size,
    "wifiStandardWeight" to R.string.wifi_standard_weight,
    "vpnNetworkColor" to R.string.vpn_network_color,
)
