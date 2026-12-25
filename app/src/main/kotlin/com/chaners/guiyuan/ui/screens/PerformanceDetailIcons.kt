package com.chaners.guiyuan.ui.screens

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerformanceState
import top.yukonga.miuix.kmp.basic.BasicComponent

/** The same measurement keeps its Material symbol in results, rounds and comparisons. */
private val detailIcons = mapOf(
    R.string.performance_env_charging to R.drawable.ic_material_symbol_electrical_services,
    R.string.performance_env_thermal to R.drawable.ic_material_symbol_device_thermostat,
    R.string.performance_env_power_save to R.drawable.ic_material_symbol_battery_saver,
    R.string.performance_env_orientation to R.drawable.ic_material_symbol_screen_rotation,
    R.string.performance_env_brightness_mode to R.drawable.ic_material_symbol_brightness_auto,
    R.string.performance_env_brightness to R.drawable.ic_material_symbol_light_mode,
    R.string.performance_category_model to R.drawable.ic_material_symbol_data_object,
    R.string.performance_group_timing to R.drawable.ic_material_symbol_timer,
    R.string.performance_group_state to R.drawable.ic_material_symbol_conversion_path,
    R.string.performance_category_dispatch to R.drawable.ic_material_symbol_playlist_play,
    R.string.performance_group_lifecycle to R.drawable.ic_material_symbol_cycle,
    R.string.performance_cpu_title to R.drawable.ic_material_symbol_monitoring,
    R.string.performance_system_trace to R.drawable.ic_material_symbol_query_stats,
    R.string.performance_sampling_plan to R.drawable.ic_material_symbol_schedule,
    R.string.performance_owned_visual to R.drawable.ic_material_symbol_palette,
    R.string.performance_owned_feature to R.drawable.ic_material_symbol_settings,
    R.string.performance_owned_font to R.drawable.ic_material_symbol_text_fields,
    R.string.performance_owned_inventory to R.drawable.ic_material_symbol_troubleshoot_outlined,
    R.string.performance_path_home_layout to R.drawable.ic_material_symbol_vertical_align_top,
    R.string.performance_path_keyguard_layout to R.drawable.ic_material_symbol_lock,
    R.string.performance_path_cc_layout to R.drawable.ic_material_symbol_dashboard,
    R.string.performance_path_cc_pre_draw to R.drawable.ic_material_symbol_draw,
    R.string.performance_path_cc_transition_draw to R.drawable.ic_material_symbol_draw,
    R.string.performance_dispatch_feature to R.drawable.ic_material_symbol_settings,
    R.string.performance_dispatch_visual to R.drawable.ic_material_symbol_palette,
    R.string.performance_dispatch_font to R.drawable.ic_material_symbol_text_fields,
    R.string.performance_dispatch_operations to R.drawable.ic_material_symbol_playlist_play,
    R.string.performance_listeners to R.drawable.ic_material_symbol_account_tree,
    R.string.performance_details_started to R.drawable.ic_material_symbol_play_circle,
    R.string.performance_details_ended to R.drawable.ic_material_symbol_stop_circle,
    R.string.performance_details_elapsed to R.drawable.ic_material_symbol_timer,
    R.string.performance_duration to R.drawable.ic_material_symbol_schedule,
    R.string.performance_completion_mode to R.drawable.ic_material_symbol_stop_circle,
    R.string.performance_details_app_build to R.drawable.ic_material_symbol_tag,
    R.string.performance_activity_runtime to R.drawable.ic_material_symbol_tag,
    R.string.device_name_label to R.drawable.ic_material_symbol_smartphone,
    R.string.android_version_label to R.drawable.ic_material_symbol_android,
    R.string.os_version_label to R.drawable.ic_material_symbol_layers,
    R.string.performance_details_systemui_version to R.drawable.ic_material_symbol_display_settings,
    R.string.performance_round_status to R.drawable.ic_material_symbol_warning,
    R.string.performance_app_config to R.drawable.ic_material_symbol_settings,
    R.string.performance_environment_title to R.drawable.ic_material_symbol_fact_check,
    R.string.performance_observed_environment_changes to R.drawable.ic_material_symbol_swap_horiz,
    R.string.performance_battery_temperature to R.drawable.ic_material_symbol_device_thermostat,
    R.string.performance_display_mode_refresh to R.drawable.ic_material_symbol_display_settings,
    R.string.performance_window_overlap to R.drawable.ic_material_symbol_join_inner,
    R.string.performance_cpu_failed to R.drawable.ic_material_symbol_warning,
    R.string.performance_cpu_time to R.drawable.ic_material_symbol_timer,
    R.string.performance_cpu_equivalent to R.drawable.ic_material_symbol_speed,
    R.string.performance_cpu_share to R.drawable.ic_material_symbol_donut_large,
    R.string.performance_rss to R.drawable.ic_material_symbol_memory_alt,
    R.string.performance_threads to R.drawable.ic_material_symbol_view_timeline,
    R.string.performance_actual_window to R.drawable.ic_material_symbol_timer,
    R.string.performance_cc_visibility to R.drawable.ic_material_symbol_visibility,
    R.string.performance_cc_native_fraction to R.drawable.ic_material_symbol_open_in_full,
    R.string.performance_activity_title to R.drawable.ic_material_symbol_data_object,
    R.string.performance_activity_unavailable to R.drawable.ic_material_symbol_warning,
    R.string.performance_findings_unavailable to R.drawable.ic_material_symbol_warning,
    R.string.performance_avoided_visibility to R.drawable.ic_material_symbol_refresh,
    R.string.performance_activity_window to R.drawable.ic_material_symbol_timer,
    R.string.performance_activity_evaluations to R.drawable.ic_material_symbol_data_object,
    R.string.performance_activity_model_changes to R.drawable.ic_material_symbol_swap_horiz,
    R.string.performance_model_locations to R.drawable.ic_material_symbol_view_quilt,
    R.string.performance_state_receipts to R.drawable.ic_material_symbol_conversion_path,
    R.string.performance_state_path_timing to R.drawable.ic_material_symbol_timer,
    R.string.performance_slow_paths to R.drawable.ic_material_symbol_timer,
    R.string.performance_lifecycle_stages to R.drawable.ic_material_symbol_history,
    R.string.performance_trace_result to R.drawable.ic_material_symbol_file_open,
    R.string.performance_activity_redraws to R.drawable.ic_material_symbol_refresh,
    R.string.performance_redraw_sources to R.drawable.ic_material_symbol_refresh,
    R.string.performance_redraw_direct to R.drawable.ic_material_symbol_refresh,
    R.string.performance_activity_draws to R.drawable.ic_material_symbol_draw,
    R.string.performance_activity_model_change_ratio to R.drawable.ic_material_symbol_swap_horiz,
    R.string.performance_activity_draw_request_ratio to R.drawable.ic_material_symbol_draw,
    R.string.performance_model_timing to R.drawable.ic_material_symbol_data_object,
    R.string.performance_draw_timing to R.drawable.ic_material_symbol_draw,
    R.string.performance_render_boundaries to R.drawable.ic_material_symbol_view_quilt,
    R.string.performance_layout_activity to R.drawable.ic_material_symbol_view_quilt,
    R.string.performance_compare_earlier to R.drawable.ic_material_symbol_history,
    R.string.performance_compare_later to R.drawable.ic_material_symbol_history,
)

@DrawableRes
internal fun performanceDetailIcon(@StringRes titleRes: Int): Int = detailIcons.getValue(titleRes)

@DrawableRes
internal fun performanceTerminalIcon(state: PerformanceState): Int = when (state) {
    is PerformanceState.Finished -> R.drawable.ic_material_symbol_fact_check
    is PerformanceState.Interrupted -> R.drawable.ic_material_symbol_warning
    is PerformanceState.Cancelled -> R.drawable.ic_material_symbol_cancel
    else -> R.drawable.ic_material_symbol_info
}

/** Bind the label and icon to the same resource identity, not to a translated string. */
@Composable
internal fun DetailSummaryRow(@StringRes titleRes: Int, summary: String) {
    BasicComponent(
        title = stringResource(titleRes),
        summary = summary,
        startAction = { SemanticLeadingIcon(performanceDetailIcon(titleRes)) },
    )
}
