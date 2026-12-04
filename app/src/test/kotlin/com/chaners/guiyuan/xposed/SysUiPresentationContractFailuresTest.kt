package com.chaners.guiyuan.xposed

import com.android.systemui.statusbar.phone.MiuiHomePrivacyController
import org.junit.Assert.assertEquals
import org.junit.Test

/** JNI/reflection compatibility must reject a partial OEM contract before any mutation. */
class SysUiPresentationContractFailuresTest {
    @Suppress("unused", "UNUSED_PARAMETER")
    private class MissingSetSlots {
        private val ignoredSlots = mutableListOf<String>()
        fun addIgnoredSlots(slots: List<String>) {}
    }

    @Suppress("unused")
    private open class BatteryFields {
        private var mIsHideBattery = false
    }

    private class MissingHideSetter : BatteryFields()

    @Suppress("UNUSED_PARAMETER")
    private class MissingPrivacyField : BatteryFields() {
        fun setIsHideBattery(hidden: Boolean?) {}
    }

    @Suppress("unused", "UNUSED_PARAMETER")
    private class WrongPrivacySetter : BatteryFields() {
        private var mPrivacyState: MiuiHomePrivacyController.PrivacyState? = null
        fun setIsHideBattery(hidden: Boolean?) {}
        fun setPrivacyState(state: String?) {}
    }

    private fun failedReason(statusClass: Class<*>, batteryClass: Class<*>): String =
        (SysUiPresentationContracts.resolveInstallation(
            classLoader = requireNotNull(statusClass.classLoader),
            statusIconClassName = statusClass.name,
            batteryContainerClassName = batteryClass.name,
        ) as SysUiPresentationContracts.InstallationResult.Failure).reason

    @Test
    fun absentSecondIgnoredSlotsMethodFailsBeforeBatteryLookup() {
        assertEquals(
            "set-ignored-slots-contract-missing",
            failedReason(MissingSetSlots::class.java, MissingHideSetter::class.java),
        )
    }

    @Test
    fun missingBatteryHideMethodRejectsOtherwisePresentField() {
        assertEquals(
            "battery-hide-method-contract-missing",
            failedReason(SlotsComplete::class.java, MissingHideSetter::class.java),
        )
    }

    @Test
    fun missingPrivacyFieldRejectsBatteryHideOnlyContract() {
        assertEquals(
            "native-privacy-state-field-missing",
            failedReason(SlotsComplete::class.java, MissingPrivacyField::class.java),
        )
    }

    @Test
    fun wrongPrivacySetterTypeCannotClaimNativeOwnership() {
        assertEquals(
            "native-privacy-state-method-missing",
            failedReason(SlotsComplete::class.java, WrongPrivacySetter::class.java),
        )
    }

    @Suppress("unused", "UNUSED_PARAMETER")
    private class SlotsComplete {
        private val ignoredSlots = mutableListOf<String>()
        fun addIgnoredSlots(slots: List<String>) {}
        fun setIgnoredSlots(slots: List<String>) {}
    }
}
