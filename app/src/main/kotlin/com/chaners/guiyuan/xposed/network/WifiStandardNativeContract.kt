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
    private val stateFlowClass: Class<*>,
) {
    private val valueGetter = stateFlowClass.getMethod("getValue")

    fun producerFlow(receiver: Any?): Any? =
        optionalNativeRead {
            producerOwner.get(receiver)?.let(ownerFlow::get)?.takeIf(stateFlowClass::isInstance)
        }

    fun homeFlow(viewModel: Any?): Any? =
        optionalNativeRead {
            viewModel?.takeIf { it.javaClass.name == SysUiNetworkSource.HOME_WIFI_VIEW_MODEL_CLASS_NAME }
                ?.let { viewModelFlow.invoke(it) }
                ?.takeIf(stateFlowClass::isInstance)
        }

    fun filteredValue(flow: Any?): Int? =
        optionalNativeRead {
            flow?.takeIf(stateFlowClass::isInstance)
                ?.let { WifiStandardState.nativeValue(valueGetter.invoke(it)) }
        }

    companion object {
        private const val INJECT =
            "com.android.systemui.statusbar.pipeline.wifi.ui.viewmodel.WifiViewModelInject"
        private const val PRODUCER = INJECT + "\$wifiStandardFlow\$1"
        private const val STATE_FLOW = "kotlinx.coroutines.flow.StateFlow"
        private const val FLOW = "kotlinx.coroutines.flow.Flow"

        fun resolve(loader: ClassLoader): WifiStandardNativeContract {
            val producer = Class.forName(PRODUCER, false, loader)
            val owner = Class.forName(INJECT, false, loader)
            val stateFlow = Class.forName(STATE_FLOW, false, loader)
            val flow = Class.forName(FLOW, false, loader)
            val viewModel = Class.forName(SysUiNetworkSource.WIFI_LOCATION_VIEW_MODEL_CLASS_NAME, false, loader)
            return WifiStandardNativeContract(
                producerMethod = producer.getDeclaredMethod("invokeSuspend", Any::class.java).apply {
                    check(returnType == Any::class.java)
                    isAccessible = true
                },
                producerOwner = producer.getDeclaredField("this\$0").apply {
                    check(type == owner)
                    isAccessible = true
                },
                ownerFlow = owner.getDeclaredField("wifiStandardFlow").apply {
                    check(stateFlow.isAssignableFrom(type))
                    isAccessible = true
                },
                viewModelFlow = viewModel.getDeclaredMethod("getWifiStandard").apply {
                    check(returnType == flow)
                    isAccessible = true
                },
                stateFlowClass = stateFlow,
            )
        }
    }
}
