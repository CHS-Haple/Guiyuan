package com.chaners.guiyuan.xposed.network

import android.view.View
import com.chaners.guiyuan.xposed.StatusStateStore
import com.chaners.guiyuan.xposed.SysUiPresentationRuntime.optionalNativeRead
import java.lang.reflect.Field
import java.lang.reflect.Method

// Read-only native Wi-Fi decoding. Binding, event receipts and delivery stay with SysUiNetworkSource.
internal object WifiNativeSemantic {
    const val ICON_RESOURCE_CLASS_NAME =
        "com.android.systemui.common.shared.model.Icon\$Resource"
    private const val WIFI_ICON_HIDDEN_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.wifi.ui.model.WifiIcon\$Hidden"
    const val WIFI_ICON_VISIBLE_CLASS_NAME =
        "com.android.systemui.statusbar.pipeline.wifi.ui.model.WifiIcon\$Visible"

    data class IconResourceIdAccessor(
        val method: Method? = null,
        val field: Field? = null,
        val description: String,
    ) {
        fun read(target: Any): Int? {
            val value = when {
                method != null -> method.invoke(target)
                field != null -> field.get(target)
                else -> null
            }
            return (value as? Number)?.toInt()?.takeIf { it != 0 }
        }
    }

    data class WifiSemanticValue(
        val state: StatusStateStore.WifiState?,
        val resourceId: Int?,
        val resourceName: String?,
        val valueType: String,
    )

    fun resolveIconResourceIdAccessor(
        iconResourceClass: Class<*>,
    ): IconResourceIdAccessor {
        listOf("getResId", "getRes").forEach { name ->
            val method =
                iconResourceClass.methods
                    .firstOrNull { candidate ->
                        candidate.name == name &&
                            candidate.parameterCount == 0 &&
                            (
                                candidate.returnType == Int::class.javaPrimitiveType ||
                                    Number::class.java.isAssignableFrom(candidate.returnType)
                            )
                    }
            if (method != null) {
                method.isAccessible = true
                return IconResourceIdAccessor(
                    method = method,
                    description = "method:" + method.name,
                )
            }
        }

        listOf("resId", "res").forEach { name ->
            val field =
                optionalNativeRead {
                    iconResourceClass.getDeclaredField(name)
                }
            if (
                field != null &&
                (
                    field.type == Int::class.javaPrimitiveType ||
                        Number::class.java.isAssignableFrom(field.type)
                )
            ) {
                field.isAccessible = true
                return IconResourceIdAccessor(
                    field = field,
                    description = "field:" + field.name,
                )
            }
        }

        throw NoSuchFieldException(
            "No supported resource-id accessor in " + iconResourceClass.name +
                " methods=" +
                iconResourceClass.methods
                    .filter { it.parameterCount == 0 }
                    .joinToString(",") { it.name + ":" + it.returnType.simpleName } +
                " fields=" +
                iconResourceClass.declaredFields
                    .joinToString(",") { it.name + ":" + it.type.simpleName },
        )
    }

    fun decodeWifiSemantic(
        value: Any?,
        sourceView: View,
        wifiVisibleIconField: Field,
        iconResourceIdAccessor: IconResourceIdAccessor,
    ): WifiSemanticValue {
        val valueType = value?.javaClass?.name
        if (valueType == WIFI_ICON_HIDDEN_CLASS_NAME) {
            return WifiSemanticValue(
                state = StatusStateStore.WifiState.Hidden,
                resourceId = null,
                resourceName = null,
                valueType = value.javaClass.simpleName,
            )
        }

        if (valueType != WIFI_ICON_VISIBLE_CLASS_NAME) {
            return WifiSemanticValue(
                state = null,
                resourceId = null,
                resourceName = null,
                valueType = value?.javaClass?.simpleName ?: "null",
            )
        }

        val modelResId =
            optionalNativeRead {
                val icon = wifiVisibleIconField.get(value)
                if (icon?.javaClass?.name == ICON_RESOURCE_CLASS_NAME) {
                    iconResourceIdAccessor.read(icon)
                } else {
                    null
                }
            }
        val modelResourceName =
            modelResId?.let { id -> NetworkNativeEvidence.resourceName(sourceView, id) }

        return WifiSemanticValue(
            state =
                StatusStateStore.WifiState.Visible(
                    iconResId = modelResId,
                    signal = SysUiSignalParser.wifi(modelResourceName),
                    internetValidated =
                        SysUiSignalParser.wifiInternetValidated(
                            modelResourceName,
                        ),
                ),
            resourceId = modelResId,
            resourceName = modelResourceName,
            valueType = value.javaClass.simpleName,
        )
    }

    /** Only a verified changed native hotspot tag can override Hidden semantics. */
    fun effectiveAppliedWifiSemantic(
        semantic: WifiSemanticValue,
        taggedResId: Int?,
        taggedResource: String?,
        hotspotAppliedFallback: Boolean,
    ): WifiSemanticValue =
        if (hotspotAppliedFallback) {
            WifiSemanticValue(
                state =
                    StatusStateStore.WifiState.Visible(
                        iconResId = taggedResId,
                        signal = SysUiSignalParser.wifi(taggedResource),
                        internetValidated = SysUiSignalParser.wifiInternetValidated(taggedResource),
                    ),
                resourceId = taggedResId,
                resourceName = taggedResource,
                valueType = semantic.valueType + "+AppliedHotspot",
            )
        } else {
            semantic
        }
}
