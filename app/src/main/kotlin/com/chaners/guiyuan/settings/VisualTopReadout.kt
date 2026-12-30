package com.chaners.guiyuan.settings

internal fun topReadoutDefault(layout: ContentLayout): Boolean =
    layout == ContentLayout.BATTERY_CENTER

internal fun topTextScaleRaw(uiScale: Float): Float =
    (uiScale.finiteIn(
        TOP_TEXT_UI_SCALE_MIN,
        TOP_TEXT_UI_SCALE_MAX,
        BATTERY_TOP_TEXT_UI_SCALE_DEFAULT,
    ) * TOP_TEXT_UI_SCALE_REF).coerceIn(
        BATTERY_TOP_TEXT_SCALE_MIN,
        BATTERY_TOP_TEXT_SCALE_MAX,
    )

internal fun topChargingIconScaleRaw(uiScale: Float): Float =
    (uiScale.finiteIn(
        TOP_CHARGE_ICON_UI_SCALE_MIN,
        TOP_CHARGE_ICON_UI_SCALE_MAX,
        TOP_CHARGE_ICON_UI_SCALE_DEFAULT,
    ) * TOP_CHARGE_ICON_UI_SCALE_REF).coerceIn(
        TOP_CHARGE_ICON_SCALE_MIN,
        TOP_CHARGE_ICON_SCALE_MAX,
    )

internal fun topTextUiScale(rawScale: Float): Float =
    (rawScale / TOP_TEXT_UI_SCALE_REF)
        .coerceIn(
            TOP_TEXT_UI_SCALE_MIN,
            TOP_TEXT_UI_SCALE_MAX,
        )

internal fun topChargingIconUiScale(rawScale: Float): Float =
    (rawScale / TOP_CHARGE_ICON_UI_SCALE_REF)
        .coerceIn(
            TOP_CHARGE_ICON_UI_SCALE_MIN,
            TOP_CHARGE_ICON_UI_SCALE_MAX,
        )

internal fun topOffsetYUi(rawOffset: Float): Float =
    (rawOffset - BATTERY_TOP_OFFSET_UI_REF)
        .coerceIn(
            BATTERY_TOP_OFFSET_UI_MIN,
            BATTERY_TOP_OFFSET_UI_MAX,
        )

internal fun topOffsetYRaw(uiOffset: Float): Float =
    (
        uiOffset.coerceIn(
            BATTERY_TOP_OFFSET_UI_MIN,
            BATTERY_TOP_OFFSET_UI_MAX,
        ) + BATTERY_TOP_OFFSET_UI_REF
    ).coerceIn(
        BATTERY_TOP_OFFSET_Y_MIN,
        BATTERY_TOP_OFFSET_Y_MAX,
    )

internal fun topOffsetYDefault(layout: ContentLayout): Float =
    if (layout != ContentLayout.BATTERY_CENTER) {
        topOffsetYRaw(3f)
    } else {
        BATTERY_TOP_OFFSET_Y_DEFAULT
    }
