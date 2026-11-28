package com.chaners.guiyuan.xposed

import io.github.libxposed.api.XposedInterface.Chain
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedInterface.Hooker
import io.github.libxposed.api.XposedModule
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.atomic.AtomicBoolean

internal object FullAodTransitionSource {
    const val HOOK_COUNT = 1

    private const val CONTROLLER_CLASS =
        "com.android.systemui.statusbar.phone.KeyguardStatusBarViewControllerInject"
    private const val ANIMATE_FULL_AOD_METHOD = "animateFullAod"
    private const val HOOK_ID =
        "combinedstatus.keyguardAod.animateFullAod"

    @Suppress("TooGenericExceptionCaught")
    fun install(
        module: XposedModule,
        classLoader: ClassLoader,
        keyguardSinks: SysUiPresentationRuntime.KeyguardSinks,
        // Do not substitute keyguardSinks.onRuntimeFailure: this hook reports
        // through the presentation runtime's distinct failure authority.
        onRuntimeFailure: (String, Throwable) -> Unit,
        diagnostics: HookDiagnostics,
    ): List<HookHandle> {
        val controllerClass = Class.forName(CONTROLLER_CLASS, false, classLoader)
        val method =
            SysUiPresentationRuntime.requireUniqueHookMethod(
                controllerClass,
                ANIMATE_FULL_AOD_METHOD,
                "full-aod-animation-method-contract-",
            ) { method ->
                matchesSignature(
                    parameterTypes = method.parameterTypes,
                    returnType = method.returnType,
                )
            }

        val warned = AtomicBoolean(false)
        fun fallback(stage: String, error: Throwable) {
            SysUiPresentationRuntime.throwIfFatal(error)
            SysUiPresentationRuntime.emitPassiveDiagnostic {
                onRuntimeFailure(stage, error)
            }
        }
        val handle =
            module
                .hook(method)
                .setId(HOOK_ID)
                .intercept(
                    Hooker { chain ->
                        // Open the native transition scope before HyperOS runs.
                        // animateIconContainer may be invoked inside proceed(),
                        // so waiting until animateFullAod returns would miss the
                        // actual status-icon visual lifecycle event.
                        var startFailure: Throwable? = null
                        try {
                            keyguardSinks.onFullAodStarted()
                        } catch (error: Throwable) {
                            SysUiPresentationRuntime.throwIfFatal(error)
                            startFailure = error
                        }
                        val result =
                            try {
                                chain.proceed()
                            } catch (error: Throwable) {
                                // Keep the native exception unchanged even when reflection wraps it.
                                val cause = (error as? InvocationTargetException)?.targetException ?: error
                                if (cause !is VirtualMachineError && cause !is ThreadDeath) {
                                    fallback("full-aod-native", error)
                                }
                                throw error
                            }

                        // Do not commit a start that did not complete.
                        if (startFailure != null) {
                            fallback("full-aod-start", startFailure)
                        } else {
                            try {
                                // Native mToLockScreen is readable after proceed.
                                keyguardSinks.onFullAodCommitted()
                            } catch (error: Throwable) {
                                fallback("full-aod-commit", error)
                            }
                        }
                        reportOptionalDiagnostic(
                            chain, diagnostics, warned,
                        )
                        result
                    },
                )
        return listOf(handle)
    }

    // A Chain is used synchronously within the current hook callback, never retained.
    private fun reportOptionalDiagnostic(
        chain: Chain,
        diagnostics: HookDiagnostics,
        warned: AtomicBoolean,
    ) {
        SysUiPresentationRuntime.emitPassiveDiagnostic(warned, "Guiyuan[FullAod]") {
            val onEvent = diagnostics.onEvent
            if (onEvent != null && diagnostics.isDetailedDiagnosticsEnabled()) {
                val rawArg0 = chain.getArg(0) as? Boolean
                val rawArg1 = chain.getArg(1) as? Boolean
                onEvent(
                    "keyguardFullAod source=animateFullAod" +
                        " arg0=" + (rawArg0 ?: "unavailable") +
                        " arg1=" + (rawArg1 ?: "unavailable"),
                )
            }
        }
    }

    internal fun matchesSignature(
        parameterTypes: Array<Class<*>>,
        returnType: Class<*>,
    ): Boolean =
        parameterTypes.size == 2 &&
            isBooleanType(parameterTypes[0]) &&
            isBooleanType(parameterTypes[1]) &&
            returnType == Void.TYPE

    private fun isBooleanType(type: Class<*>): Boolean =
        type == Boolean::class.javaPrimitiveType ||
            type == Boolean::class.javaObjectType
}
