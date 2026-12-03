package com.chaners.guiyuan.xposed.network

import com.chaners.guiyuan.xposed.SysUiPresentationRuntime.optionalNativeRead
import java.lang.reflect.Field
import java.lang.reflect.Method

// Read-only access to the native producer and the exact StateFlow shared by its
// filtered value and the Home view model. No Flow is collected or replaced here.
internal class WifiStandardNativeContract private constructor(
    val producerMethod: Method,
    private val producerOwner: Field,
    private val ownerFlow: Field,
    private val viewModelFlow: Method,
    private val valueGetter: Method,
) {
    private val nativeFlowType = ownerFlow.type

    fun producerFlow(receiver: Any?): Any? =
        optionalNativeRead {
            producerOwner.get(receiver)?.let(ownerFlow::get)?.takeIf(nativeFlowType::isInstance)
        }

    fun homeFlow(viewModel: Any?): Any? =
        optionalNativeRead {
            viewModel?.takeIf { it.javaClass.name == SysUiNetworkSource.HOME_WIFI_VIEW_MODEL_CLASS_NAME }
                ?.let { viewModelFlow.invoke(it) }
                ?.takeIf(nativeFlowType::isInstance)
        }

    fun filteredValue(flow: Any?): Int? =
        optionalNativeRead {
            flow?.takeIf(nativeFlowType::isInstance)
                ?.let { WifiStandardState.nativeValue(valueGetter.invoke(it)) }
        }

    companion object {
        private const val INJECT =
            "com.android.systemui.statusbar.pipeline.wifi.ui.viewmodel.WifiViewModelInject"
        private const val PRODUCER = INJECT + "\$wifiStandardFlow\$1"

        fun resolve(loader: ClassLoader): WifiStandardNativeContract {
            val producer = Class.forName(PRODUCER, false, loader)
            val owner = Class.forName(INJECT, false, loader)
            val viewModel = Class.forName(SysUiNetworkSource.WIFI_LOCATION_VIEW_MODEL_CLASS_NAME, false, loader)
            // Resolve the type graph from SystemUI members. R8 can rewrite literal
            // coroutine class names to the module's own obfuscated classes.
            val ownerFlow = owner.getDeclaredField("wifiStandardFlow").apply { isAccessible = true }
            val viewModelFlow = viewModel.getDeclaredMethod("getWifiStandard").apply {
                check(returnType.isInterface && returnType.isAssignableFrom(ownerFlow.type)) {
                    "Native Wi-Fi standard flow types do not match"
                }
                isAccessible = true
            }
            val valueGetter = ownerFlow.type.getMethod("getValue").apply {
                check(returnType == Any::class.java) { "Native Wi-Fi standard value signature changed" }
                isAccessible = true
            }
            return WifiStandardNativeContract(
                producerMethod = producer.getDeclaredMethod("invokeSuspend", Any::class.java).apply {
                    check(returnType == Any::class.java)
                    isAccessible = true
                },
                producerOwner = producer.getDeclaredField("this\$0").apply {
                    check(type == owner)
                    isAccessible = true
                },
                ownerFlow = ownerFlow,
                viewModelFlow = viewModelFlow,
                valueGetter = valueGetter,
            )
        }
    }
}
