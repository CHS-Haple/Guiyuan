package com.chaners.guiyuan.xposed.network

import android.view.ViewGroup
import com.chaners.guiyuan.xposed.SysUiFatal.rethrow as rethrowFatal
import com.chaners.guiyuan.xposed.network.SysUiNetworkSource.MOBILE_BINDER_CLASS_NAME
import com.chaners.guiyuan.xposed.network.SysUiNetworkSource.MOBILE_BIND_METHOD_NAME
import com.chaners.guiyuan.xposed.network.SysUiNetworkSource.MOBILE_ICON_VIEW_MODEL_CLASS_NAME
import com.chaners.guiyuan.xposed.network.SysUiNetworkSource.MOBILE_LOCATION_VIEW_MODEL_CLASS_NAME
import com.chaners.guiyuan.xposed.network.SysUiNetworkSource.MOBILE_SIGNAL_EMITTER_CLASS_NAME
import com.chaners.guiyuan.xposed.network.SysUiNetworkSource.MOBILE_SIGNAL_EMIT_METHOD_NAME
import com.chaners.guiyuan.xposed.network.SysUiNetworkSource.MOBILE_VIEW_LOGGER_CLASS_NAME
import com.chaners.guiyuan.xposed.network.SysUiNetworkSource.WIFI_BINDER_CLASS_NAME
import com.chaners.guiyuan.xposed.network.SysUiNetworkSource.WIFI_BIND_METHOD_NAME
import com.chaners.guiyuan.xposed.network.SysUiNetworkSource.WIFI_ICON_EMITTER_CLASS_NAME
import com.chaners.guiyuan.xposed.network.SysUiNetworkSource.WIFI_ICON_EMIT_METHOD_NAME
import com.chaners.guiyuan.xposed.network.SysUiNetworkSource.WIFI_LOCATION_VIEW_MODEL_CLASS_NAME
import com.chaners.guiyuan.xposed.network.WifiNativeSemantic.ICON_RESOURCE_CLASS_NAME
import com.chaners.guiyuan.xposed.network.WifiNativeSemantic.IconResourceIdAccessor
import com.chaners.guiyuan.xposed.network.WifiNativeSemantic.WIFI_ICON_VISIBLE_CLASS_NAME
import com.chaners.guiyuan.xposed.network.WifiNativeSemantic.resolveIconResourceIdAccessor
import java.lang.reflect.Field
import java.lang.reflect.Method

// Native signature resolution only; installation, binding and rollback stay with the source.
internal object NetworkNativeHookContract {
    const val COLLECTOR_CLASS_ID_FIELD_NAME = "\$r8\$classId"

    data class WifiSeedContract(
        val wifiIconGetter: Method?,
        val wifiVisibleIconField: Field,
        val iconResourceIdAccessor: IconResourceIdAccessor,
    )

    class InstallStageException(
        val stage: String,
        cause: Throwable,
    ) : RuntimeException(cause)

    class EmitterHooks(
        val emitMethod: Method,
        val imageField: Field,
        val classIdField: Field,
    )

    class WifiHooks(
        val wifiBindMethod: Method,
        val emitter: EmitterHooks,
        val seedContract: WifiSeedContract,
    )

    fun resolveWifiHooks(classLoader: ClassLoader): WifiHooks {
        val wifiBinderClass =
            atStage("wifi.resolve.binderClass") {
                Class.forName(WIFI_BINDER_CLASS_NAME, false, classLoader)
            }
        val wifiLocationVmClass =
            atStage("wifi.resolve.locationViewModelClass") {
                Class.forName(WIFI_LOCATION_VIEW_MODEL_CLASS_NAME, false, classLoader)
            }
        val wifiBindMethod =
            atStage("wifi.resolve.bindMethod") {
                wifiBinderClass.getDeclaredMethod(
                    WIFI_BIND_METHOD_NAME,
                    ViewGroup::class.java,
                    wifiLocationVmClass,
                )
            }
        val wifiVisibleClass =
            atStage("wifi.resolve.visibleClass") {
                Class.forName(WIFI_ICON_VISIBLE_CLASS_NAME, false, classLoader)
            }
        val iconResourceClass =
            atStage("wifi.resolve.iconResourceClass") {
                Class.forName(ICON_RESOURCE_CLASS_NAME, false, classLoader)
            }
        val wifiVisibleIconField =
            atStage("wifi.resolve.visibleIconField") {
                wifiVisibleClass
                    .getDeclaredField("icon")
                    .apply { isAccessible = true }
            }
        val iconResourceIdAccessor =
            atStage("wifi.resolve.iconResourceIdAccessor") {
                resolveIconResourceIdAccessor(iconResourceClass)
            }
        val emitter = resolveWifiEmitter(classLoader)
        val wifiIconGetter =
            wifiLocationVmClass.methods
                .firstOrNull { method ->
                    method.name == "getWifiIcon" &&
                        method.parameterCount == 0
                }
                ?.apply { isAccessible = true }
        val seedContract =
            WifiSeedContract(
                wifiIconGetter = wifiIconGetter,
                wifiVisibleIconField = wifiVisibleIconField,
                iconResourceIdAccessor = iconResourceIdAccessor,
            )
        return WifiHooks(
            wifiBindMethod = wifiBindMethod,
            emitter = emitter,
            seedContract = seedContract,
        )
    }

    // Source and emitter contracts resolve independently; preserve stage labels.
    private fun resolveWifiEmitter(classLoader: ClassLoader): EmitterHooks {
        val wifiIconEmitterClass =
            atStage("wifi.resolve.iconEmitterClass") {
                Class.forName(WIFI_ICON_EMITTER_CLASS_NAME, false, classLoader)
            }
        val wifiIconEmitMethod =
            atStage("wifi.resolve.iconEmitMethod") {
                resolveEmitterMethod(
                    emitterClass = wifiIconEmitterClass,
                    methodName = WIFI_ICON_EMIT_METHOD_NAME,
                )
            }
        val wifiIconImageField =
            atStage("wifi.resolve.iconViewField") {
                wifiIconEmitterClass
                    .getDeclaredField("\$iconView")
                    .apply { isAccessible = true }
            }
        val wifiIconClassIdField =
            atStage("wifi.resolve.classIdField") {
                wifiIconEmitterClass
                    .getDeclaredField(COLLECTOR_CLASS_ID_FIELD_NAME)
                    .apply { isAccessible = true }
            }
        return EmitterHooks(wifiIconEmitMethod, wifiIconImageField, wifiIconClassIdField)
    }

    class MobileHooks(
        val mobileBindMethod: Method,
        val emitter: EmitterHooks,
        val subscriptionIdMethod: Method,
    )

    // The stack-aware binder appends location and visibility flow. Never hook an unknown overload.
    private fun matchesMobileBind(parameters: Array<Class<*>>, prefix: List<Class<*>>): Boolean {
        if (parameters.take(4) != prefix) return false
        return parameters.size == 4 ||
            (parameters.size == 6 &&
                parameters[4].name == "com.android.systemui.statusbar.phone.StatusBarLocation" &&
                parameters[5].name == "kotlinx.coroutines.flow.StateFlow")
    }

    fun resolveMobileHooks(classLoader: ClassLoader): MobileHooks {
        val mobileBinderClass =
            atStage("mobile.resolve.binderClass") {
                Class.forName(MOBILE_BINDER_CLASS_NAME, false, classLoader)
            }
        val mobileLocationVmClass =
            atStage("mobile.resolve.locationViewModelClass") {
                Class.forName(MOBILE_LOCATION_VIEW_MODEL_CLASS_NAME, false, classLoader)
            }
        val mobileIconVmClass =
            atStage("mobile.resolve.iconViewModelClass") {
                Class.forName(MOBILE_ICON_VIEW_MODEL_CLASS_NAME, false, classLoader)
            }
        val mobileLoggerClass =
            atStage("mobile.resolve.loggerClass") {
                Class.forName(MOBILE_VIEW_LOGGER_CLASS_NAME, false, classLoader)
            }
        val mobileBindMethod =
            atStage("mobile.resolve.bindMethod") {
                val prefix = listOf(ViewGroup::class.java, mobileLocationVmClass, mobileIconVmClass, mobileLoggerClass)
                mobileBinderClass.declaredMethods.singleOrNull { method ->
                    method.name == MOBILE_BIND_METHOD_NAME && matchesMobileBind(method.parameterTypes, prefix)
                } ?: throw NoSuchMethodException("Expected one supported MiuiMobileIconBinder.bind")
            }
        val emitter = resolveMobileEmitter(classLoader)
        val subscriptionIdMethod =
            atStage("mobile.resolve.subscriptionIdMethod") {
                mobileLocationVmClass
                    .getDeclaredMethod("getSubscriptionId")
                    .apply { isAccessible = true }
            }
        return MobileHooks(
            mobileBindMethod = mobileBindMethod,
            emitter = emitter,
            subscriptionIdMethod = subscriptionIdMethod,
        )
    }

    private fun resolveMobileEmitter(classLoader: ClassLoader): EmitterHooks {
        val mobileSignalEmitterClass =
            atStage("mobile.resolve.signalEmitterClass") {
                Class.forName(MOBILE_SIGNAL_EMITTER_CLASS_NAME, false, classLoader)
            }
        val mobileSignalEmitMethod =
            atStage("mobile.resolve.signalEmitMethod") {
                resolveEmitterMethod(
                    emitterClass = mobileSignalEmitterClass,
                    methodName = MOBILE_SIGNAL_EMIT_METHOD_NAME,
                )
            }
        val mobileImageField =
            atStage("mobile.resolve.imageField") {
                mobileSignalEmitterClass
                    .getDeclaredField("\$mobile")
                    .apply { isAccessible = true }
            }
        val mobileClassIdField =
            atStage("mobile.resolve.classIdField") {
                mobileSignalEmitterClass
                    .getDeclaredField(COLLECTOR_CLASS_ID_FIELD_NAME)
                    .apply { isAccessible = true }
            }
        return EmitterHooks(mobileSignalEmitMethod, mobileImageField, mobileClassIdField)
    }

    fun resolveEmitterMethod(
        emitterClass: Class<*>,
        methodName: String,
    ): Method {
        val candidates =
            emitterClass.declaredMethods.filter { method ->
                method.name == methodName &&
                    method.parameterCount == 2 &&
                    method.parameterTypes.firstOrNull() == Any::class.java
            }

        val method =
            when (candidates.size) {
                1 -> candidates.single()
                0 -> throw NoSuchMethodException(
                    emitterClass.name + "#" + methodName + "(Object, <continuation>)",
                )
                else -> throw NoSuchMethodException(
                    emitterClass.name + "#" + methodName +
                        " is ambiguous candidates=" +
                        candidates.joinToString(",") { candidate -> candidate.toGenericString() },
                )
            }

        return method.apply { isAccessible = true }
    }

    // Capture any nonfatal install error with its stage; fatal errors propagate.
    @Suppress("TooGenericExceptionCaught")
    inline fun <T> atStage(
        stage: String,
        block: () -> T,
    ): T =
        try {
            block()
        } catch (error: Throwable) {
            rethrowFatal(error)
            throw InstallStageException(stage, error)
        }
}
