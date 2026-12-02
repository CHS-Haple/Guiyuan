package com.chaners.guiyuan.xposed

import android.view.ViewGroup
import com.chaners.guiyuan.xposed.SysUiCcSource.TransitionEndpoints
import com.chaners.guiyuan.xposed.SysUiPresentationRuntime.optionalNativeRead
import java.lang.reflect.Field
import java.lang.reflect.Method

// Exact native CC reflection contracts only; runtime lifecycle stays with SysUiCcSource.
internal object CcNativeContract {
    private const val CONTROL_CENTER_CLASS =
        "com.miui.systemui.controlcenter.container.ControlCenterExpandControllerDelegate"
    private const val CONTROL_CENTER_EXPANSION_METHOD = "onExpansionChanged"
    private const val CONTROL_CENTER_APPEARANCE_METHOD = "onAppearanceChanged"
    private const val CONTROL_CENTER_VISIBLE_METHOD = "onVisibleChanged"
    private const val CONTROL_CENTER_HEADER_CALLBACK_CLASS =
        "com.android.systemui.controlcenter.shade.ControlCenterHeaderExpandController\$controlCenterCallback\$1"
    private const val CONTROL_CENTER_HEADER_CLASS =
        "com.android.systemui.controlcenter.shade.ControlCenterHeaderExpandController"
    private const val COMBINED_HEADER_CLASS =
        "com.android.systemui.controlcenter.shade.CombinedHeaderController"
    private const val CONTROL_CENTER_FAKE_STATUS_BAR_CLASS =
        "com.android.systemui.controlcenter.phone.widget.ControlCenterFakeStatusIcons"
    private const val DAGGER_LAZY_CLASS = "dagger.Lazy"

    /** Exact native method selection only; no listener, HookHandle or runtime state stored here. */
    class CcHookMethods private constructor(
        val ccClass: Class<*>,
        val visibleMethod: Method,
        val fakeAttachedMethod: Method,
        val expansionMethod: Method,
        val appearanceMethod: Method,
    ) {
        companion object {
            fun resolve(classLoader: ClassLoader): CcHookMethods {
                val ccClass =
                    Class.forName(CONTROL_CENTER_CLASS, false, classLoader)
                val visibleMethod =
                    ccClass
                        .getDeclaredMethod(
                            CONTROL_CENTER_VISIBLE_METHOD,
                            Boolean::class.javaPrimitiveType,
                        )
                        .apply { isAccessible = true }
                val fakeStatusBarClass =
                    Class.forName(
                        CONTROL_CENTER_FAKE_STATUS_BAR_CLASS,
                        false,
                        classLoader,
                    )
                val fakeAttachedMethod =
                    fakeStatusBarClass.declaredMethods
                        .firstOrNull { method ->
                            method.name == "onAttachedToWindow" &&
                                method.parameterCount == 0
                        }
                        ?.apply { isAccessible = true }
                        ?: error("control-center-fake-attached-method-missing")
                val headerCallbackClass =
                    Class.forName(
                        CONTROL_CENTER_HEADER_CALLBACK_CLASS,
                        false,
                        classLoader,
                    )
                val expansionMethod =
                    headerCallbackClass
                        .getDeclaredMethod(
                            CONTROL_CENTER_EXPANSION_METHOD,
                            Float::class.javaPrimitiveType,
                        )
                        .apply { isAccessible = true }
                val appearanceMethod =
                    headerCallbackClass
                        .getDeclaredMethod(
                            CONTROL_CENTER_APPEARANCE_METHOD,
                            Boolean::class.javaPrimitiveType,
                            Boolean::class.javaPrimitiveType,
                        )
                        .apply { isAccessible = true }

                return CcHookMethods(
                    ccClass, visibleMethod, fakeAttachedMethod, expansionMethod, appearanceMethod,
                )
            }
        }
    }

    // Group reflection lookups by their native contract role, not callback lifetime.
    // Preserve the same declaring classes, lookup order, and fail-native boundary.
    private class CallbackFields(
        val type: Class<*>,
        val callbacks: Field,
        val outer: Field,
    )

    private class HeaderFields(
        val batteryIsland: Field,
        val systemIcons: Field,
        val controller: Field,
    )

    private class CombinedHeaderFields(
        val fakeStatusBar: Field,
        val statusBar: Field,
    )

    class AnchorContract private constructor(
        private val callbackFields: CallbackFields,
        private val headerFields: HeaderFields,
        private val lazyGetMethod: Method,
        private val combinedHeaderFields: CombinedHeaderFields,
    ) {
        fun resolveHeader(delegate: Any): Any? {
            val callbacks =
                optionalNativeRead { callbackFields.callbacks.get(delegate) as? Iterable<*> }
                    ?: return null
            val callback =
                callbacks.firstOrNull { candidate ->
                    candidate != null && callbackFields.type.isInstance(candidate)
                } ?: return null
            return optionalNativeRead { callbackFields.outer.get(callback) }
        }

        fun realSystemIcons(header: Any): ViewGroup? =
            optionalNativeRead { headerFields.systemIcons.get(header) as? ViewGroup }

        fun fakePresentationRoot(header: Any): ViewGroup? =
            fakeStatusBar(header)

        fun transitionEndpoints(
            header: Any,
        ): TransitionEndpoints? {
            // Use the same native combined-header witness for both endpoints.
            val combined = combinedHeader(header) ?: return null
            val fakeRoot =
                optionalNativeRead { combinedHeaderFields.fakeStatusBar.get(combined) as? ViewGroup }
                    ?: return null
            val finalRoot =
                optionalNativeRead { combinedHeaderFields.statusBar.get(combined) as? ViewGroup }
                    ?: return null
            return TransitionEndpoints(
                fakeRoot = fakeRoot,
                finalRoot = finalRoot,
            )
        }

        fun batteryIslandActive(header: Any): Boolean? =
            readBoolean(headerFields.batteryIsland, header)

        fun headerFromCallback(callback: Any?): Any? =
            callback
                ?.let { candidate ->
                    optionalNativeRead { callbackFields.outer.get(candidate) }
                }

        private fun combinedHeader(header: Any): Any? {
            val lazy =
                optionalNativeRead { headerFields.controller.get(header) }
                    ?: return null
            return optionalNativeRead { lazyGetMethod.invoke(lazy) }
        }

        private fun fakeStatusBar(header: Any): ViewGroup? {
            val combinedHeader = combinedHeader(header) ?: return null
            return optionalNativeRead {
                combinedHeaderFields.fakeStatusBar.get(combinedHeader) as? ViewGroup
            }
        }

        private fun readBoolean(field: Field, target: Any): Boolean? =
            optionalNativeRead { field.getBoolean(target) }

        companion object {
            fun resolve(
                classLoader: ClassLoader,
                delegateClass: Class<*>,
            ): AnchorContract? =
                optionalNativeRead {
                    val callbackClass =
                        Class.forName(
                            CONTROL_CENTER_HEADER_CALLBACK_CLASS,
                            false,
                            classLoader,
                        )
                    val headerClass =
                        Class.forName(
                            CONTROL_CENTER_HEADER_CLASS,
                            false,
                            classLoader,
                        )
                    val combinedHeaderClass =
                        Class.forName(
                            COMBINED_HEADER_CLASS,
                            false,
                            classLoader,
                        )
                    val lazyClass =
                        Class.forName(
                            DAGGER_LAZY_CLASS,
                            false,
                            classLoader,
                        )
                    AnchorContract(
                        callbackFields = CallbackFields(
                            type = callbackClass,
                            callbacks = delegateClass.getDeclaredField("callbacks").accessible(),
                            outer = callbackClass.getDeclaredField("this\$0").accessible(),
                        ),
                        headerFields = HeaderFields(
                            batteryIsland = headerClass.getDeclaredField("isAddBatteryIsland").accessible(),
                            systemIcons = headerClass.getDeclaredField("realSystemIcons").accessible(),
                            controller = headerClass.getDeclaredField("headerController").accessible(),
                        ),
                        lazyGetMethod = lazyClass.getDeclaredMethod("get").apply {
                            isAccessible = true
                        },
                        combinedHeaderFields = CombinedHeaderFields(
                            fakeStatusBar = combinedHeaderClass
                                .getDeclaredField("controlCenterFakeStatusBar").accessible(),
                            statusBar = combinedHeaderClass
                                .getDeclaredField("controlCenterStatusBar").accessible(),
                        ),
                    )
                }
        }
    }

    private fun Field.accessible(): Field =
        apply { isAccessible = true }
}
