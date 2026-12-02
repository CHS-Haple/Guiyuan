package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.xposed.SysUiPresentationRuntime.optionalNativeRead
import java.lang.reflect.Field
import java.lang.reflect.Method

// Read-only exact-ROM reflection contracts. Native mutation, session ownership,
// Hook installation and rollback remain entirely in SysUiPresentationOwner.
internal object SysUiPresentationContracts {
    internal class InstallationFields(
        val ignoredSlotsField: Field,
        val addIgnoredSlotsMethod: Method,
        val setIgnoredSlotsMethod: Method,
        val batteryHideField: Field,
        val privacyStateField: Field,
    )

    // A complete five-method native Hook transaction is either installed or rolled back.
    internal class PresentationHookMethods(
        val onMeasure: Method,
        val onLayout: Method,
        val batterySetIsHide: Method,
        val getIslandShowing: Method,
        val nativePrivacyMethod: Method,
    )

    internal sealed interface InstallationResult {
        class Ready(
            val fields: InstallationFields,
            val methods: PresentationHookMethods,
        ) : InstallationResult

        data class Failure(val reason: String) : InstallationResult
    }

    // Resolve the complete contract before the owner publishes any handle or field.
    fun resolveInstallation(
        classLoader: ClassLoader,
        statusIconClassName: String,
        batteryContainerClassName: String,
    ): InstallationResult {
        val containerClass = optionalNativeRead { Class.forName(statusIconClassName, false, classLoader) }
            ?: return InstallationResult.Failure("status-icon-container-class-missing")
        val field = optionalNativeRead { ignoredSlotsField(containerClass) }
            ?: return InstallationResult.Failure("ignored-slots-field-missing")
        val addIgnoredSlots = optionalNativeRead {
            ignoredSlotsMethod(containerClass, "addIgnoredSlots")
        } ?: return InstallationResult.Failure("add-ignored-slots-contract-missing")
        val setIgnoredSlots = optionalNativeRead {
            ignoredSlotsMethod(containerClass, "setIgnoredSlots")
        } ?: return InstallationResult.Failure("set-ignored-slots-contract-missing")
        val batteryContainerClass = optionalNativeRead { Class.forName(batteryContainerClassName, false, classLoader) }
            ?: return InstallationResult.Failure("battery-container-class-missing")
        val hideField = optionalNativeRead {
            batteryHideField(batteryContainerClass)
        } ?: return InstallationResult.Failure("battery-hide-field-missing")
        val batterySetIsHide = optionalNativeRead {
            batteryHideMethod(batteryContainerClass)
        } ?: return InstallationResult.Failure("battery-hide-method-contract-missing")

        // Exact-ROM privacy layout state is independent of native battery hiding.
        val nativePrivacyField = optionalNativeRead {
            privacyField(batteryContainerClass)
        } ?: return InstallationResult.Failure("native-privacy-state-field-missing")
        val nativePrivacyMethod = optionalNativeRead {
            privacyMethod(batteryContainerClass, nativePrivacyField)
        } ?: return InstallationResult.Failure("native-privacy-state-method-missing")

        val onMeasure = optionalNativeRead { measureMethod(containerClass) }
            ?: return InstallationResult.Failure("on-measure-contract-missing")
        val onLayout = optionalNativeRead { layoutMethod(containerClass) }
            ?: return InstallationResult.Failure("on-layout-contract-missing")

        val getIslandShowing = optionalNativeRead {
            islandShowingMethod(containerClass)
        } ?: return InstallationResult.Failure("island-showing-contract-missing")

        return InstallationResult.Ready(
            InstallationFields(field, addIgnoredSlots, setIgnoredSlots, hideField, nativePrivacyField),
            PresentationHookMethods(onMeasure, onLayout, batterySetIsHide, getIslandShowing, nativePrivacyMethod),
        )
    }

    fun ignoredSlotsField(containerClass: Class<*>): Field? =
        inheritedField(containerClass, "ignoredSlots") { type ->
            List::class.java.isAssignableFrom(type)
        }

    // Retain subclass-first matching, but ignore a mismatched shadow before walking to its parent.
    private fun inheritedField(
        type: Class<*>,
        name: String,
        acceptsType: (Class<*>) -> Boolean,
    ): Field? =
        generateSequence(type) { clazz -> clazz.superclass }
            .mapNotNull { clazz ->
                clazz.declaredFields.firstOrNull { field ->
                    field.name == name && acceptsType(field.type)
                }
            }
            .firstOrNull()
            ?.apply { isAccessible = true }

    // Both native ignored-slot mutations require the same unique List contract.
    fun ignoredSlotsMethod(
        containerClass: Class<*>,
        name: String,
    ): Method? =
        containerClass.declaredMethods
            .filter { method ->
                method.name == name &&
                    method.parameterTypes.contentEquals(arrayOf(List::class.java)) &&
                    method.returnType == Void.TYPE
            }
            .singleOrNull()
            ?.apply { isAccessible = true }

    fun batteryHideField(batteryContainerClass: Class<*>): Field? =
        inheritedField(batteryContainerClass, "mIsHideBattery") { type ->
            type == java.lang.Boolean.TYPE
        }

    fun batteryHideMethod(batteryContainerClass: Class<*>): Method? =
        batteryContainerClass.declaredMethods
            .firstOrNull { method ->
                method.name == "setIsHideBattery" &&
                    method.parameterTypes.contentEquals(
                        arrayOf(Boolean::class.javaObjectType),
                    ) &&
                    method.returnType == Void.TYPE
            }
            ?.apply { isAccessible = true }

    fun privacyField(batteryContainerClass: Class<*>): Field? =
        batteryContainerClass.declaredFields.singleOrNull { candidate ->
            candidate.name == "mPrivacyState" &&
                candidate.type.name ==
                    "com.android.systemui.statusbar.phone.MiuiHomePrivacyController\$PrivacyState"
        }?.apply { isAccessible = true }

    fun privacyMethod(batteryContainerClass: Class<*>, nativePrivacyField: Field): Method? =
        batteryContainerClass.declaredMethods.singleOrNull { method ->
            method.name == "setPrivacyState" &&
                method.parameterTypes.contentEquals(arrayOf(nativePrivacyField.type)) &&
                method.returnType == Void.TYPE
        }?.apply { isAccessible = true }

    fun measureMethod(containerClass: Class<*>): Method? =
        containerClass.declaredMethods
            .firstOrNull { method ->
                method.name == "onMeasure" &&
                    method.parameterTypes.contentEquals(
                        arrayOf(
                            Int::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType,
                        ),
                    ) &&
                    method.returnType == Void.TYPE
            }
            ?.apply { isAccessible = true }

    fun layoutMethod(containerClass: Class<*>): Method? =
        containerClass.declaredMethods
            .firstOrNull { method ->
                method.name == "onLayout" &&
                    method.parameterTypes.contentEquals(
                        arrayOf(
                            Boolean::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType,
                        ),
                    ) &&
                    method.returnType == Void.TYPE
            }
            ?.apply { isAccessible = true }

    fun islandShowingMethod(containerClass: Class<*>): Method? =
        generateSequence(containerClass) { clazz -> clazz.superclass }
            .mapNotNull { clazz ->
                clazz.declaredMethods.firstOrNull { method ->
                    method.name == "getIslandShowing" &&
                        method.parameterCount == 0 &&
                        method.returnType == Boolean::class.javaPrimitiveType
                }
            }
            .firstOrNull()
            ?.apply { isAccessible = true }
}
