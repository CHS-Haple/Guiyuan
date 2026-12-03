package com.chaners.guiyuan.xposed

import com.android.systemui.statusbar.phone.MiuiHomePrivacyController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

// Reused in the positive and negative exact-ROM selector assertions.
private const val ADD_IGNORED_SLOTS = "addIgnoredSlots"

// Minimal native lookalikes: reflection is tested, not any SystemUI behavior.
private open class TestSlotsParent {
    @Suppress("unused")
    private val ignoredSlots = mutableListOf<String>()
}

private class TestSlotsHost : TestSlotsParent() {
    @Suppress("UNUSED_PARAMETER")
    fun addIgnoredSlots(slots: List<String>) {}

    @Suppress("UNUSED_PARAMETER")
    fun setIgnoredSlots(slots: List<String>) {}

    @Suppress("UNUSED_PARAMETER")
    fun onMeasure(width: Int, height: Int) {}

    @Suppress("UNUSED_PARAMETER")
    fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {}

    fun getIslandShowing(): Boolean = false
}

private open class TestBatteryParent {
    @Suppress("unused")
    private var mIsHideBattery = false
}

private class TestBatteryHost : TestBatteryParent() {
    @Suppress("unused")
    private var mPrivacyState: MiuiHomePrivacyController.PrivacyState? = null

    @Suppress("UNUSED_PARAMETER")
    fun setIsHideBattery(hidden: Boolean?) {}

    @Suppress("UNUSED_PARAMETER")
    fun setPrivacyState(state: MiuiHomePrivacyController.PrivacyState?) {}
}

private class ShadowedSlotsHost : TestSlotsParent() {
    @Suppress("unused")
    private val ignoredSlots = setOf<String>()
}

private class ShadowedBatteryHost : TestBatteryParent() {
    @Suppress("unused")
    private var mIsHideBattery = "not-a-native-boolean"
}

private class WrongSlotsHost {
    @Suppress("unused")
    private val ignoredSlots = setOf<String>()

    @Suppress("UNUSED_PARAMETER")
    fun addIgnoredSlots(slots: Set<String>) {}
}

private class WrongBatteryHost {
    @Suppress("unused")
    private var mIsHideBattery = "false"

    @Suppress("UNUSED_PARAMETER")
    fun setIsHideBattery(hidden: Boolean) {}
}

private class WrongReturnTypeHost {
    @Suppress("UNUSED_PARAMETER")
    fun addIgnoredSlots(slots: List<String>): Boolean = true

    @Suppress("UNUSED_PARAMETER")
    fun onMeasure(width: Int, height: Int): Int = 0

    @Suppress("UNUSED_PARAMETER")
    fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int): Boolean = true

    @Suppress("UNUSED_PARAMETER")
    fun setIsHideBattery(hidden: Boolean?): Boolean = true
}

class SysUiPresentationContractsTest {
    @Test
    fun completeInstallationContractResolvesWithoutPublishingRuntimeState() {
        val result = SysUiPresentationContracts.resolveInstallation(
            requireNotNull(TestSlotsHost::class.java.classLoader),
            TestSlotsHost::class.java.name,
            TestBatteryHost::class.java.name,
        ) as SysUiPresentationContracts.InstallationResult.Ready
        assertEquals("ignoredSlots", result.fields.ignoredSlotsField.name)
        assertEquals("mPrivacyState", result.fields.privacyStateField.name)
        assertEquals("onMeasure", result.methods.onMeasure.name)
        assertEquals("setPrivacyState", result.methods.nativePrivacyMethod.name)
    }

    @Test
    fun installationFailurePreservesNativeContractCheckOrder() {
        val loader = requireNotNull(TestSlotsHost::class.java.classLoader)
        val missingBatteryClass = "missing.Battery"
        fun failure(status: String, battery: String): String =
            (SysUiPresentationContracts.resolveInstallation(loader, status, battery)
                as SysUiPresentationContracts.InstallationResult.Failure).reason

        assertEquals("status-icon-container-class-missing", failure("missing.StatusIcons", missingBatteryClass))
        assertEquals("ignored-slots-field-missing", failure(WrongSlotsHost::class.java.name, missingBatteryClass))
        assertEquals("battery-container-class-missing", failure(TestSlotsHost::class.java.name, missingBatteryClass))
        assertEquals("battery-hide-field-missing", failure(TestSlotsHost::class.java.name, WrongBatteryHost::class.java.name))
    }

    @Test
    fun nativeSlotContractsMatchExactSignaturesAndInheritedField() {
        val source = TestSlotsHost::class.java
        assertEquals("ignoredSlots", SysUiPresentationContracts.ignoredSlotsField(source)?.name)
        assertEquals(
            ADD_IGNORED_SLOTS,
            SysUiPresentationContracts.ignoredSlotsMethod(source, ADD_IGNORED_SLOTS)?.name,
        )
        assertEquals(
            "setIgnoredSlots",
            SysUiPresentationContracts.ignoredSlotsMethod(source, "setIgnoredSlots")?.name,
        )
        assertEquals("onMeasure", SysUiPresentationContracts.measureMethod(source)?.name)
        assertEquals("onLayout", SysUiPresentationContracts.layoutMethod(source)?.name)
        assertEquals("getIslandShowing", SysUiPresentationContracts.islandShowingMethod(source)?.name)
    }

    @Test
    fun nativeBatteryAndPrivacyContractsMatchWithoutGuessing() {
        val source = TestBatteryHost::class.java
        assertEquals("mIsHideBattery", SysUiPresentationContracts.batteryHideField(source)?.name)
        assertEquals("setIsHideBattery", SysUiPresentationContracts.batteryHideMethod(source)?.name)

        val field = SysUiPresentationContracts.privacyField(source)
        assertNotNull(field)
        assertEquals("mPrivacyState", field?.name)
        assertEquals(
            "setPrivacyState",
            SysUiPresentationContracts.privacyMethod(source, requireNotNull(field))?.name,
        )
    }

    @Test
    fun mismatchedChildFieldsDoNotMaskAnInheritedValidNativeContract() {
        assertEquals(
            TestSlotsParent::class.java,
            SysUiPresentationContracts.ignoredSlotsField(ShadowedSlotsHost::class.java)?.declaringClass,
        )
        assertEquals(
            TestBatteryParent::class.java,
            SysUiPresentationContracts.batteryHideField(ShadowedBatteryHost::class.java)?.declaringClass,
        )
    }

    @Test
    fun mismatchedNativeContractsFailClosed() {
        val badSlots = WrongSlotsHost::class.java
        assertNull(SysUiPresentationContracts.ignoredSlotsField(badSlots))
        assertNull(SysUiPresentationContracts.ignoredSlotsMethod(badSlots, ADD_IGNORED_SLOTS))
        assertNull(SysUiPresentationContracts.measureMethod(badSlots))
        assertNull(SysUiPresentationContracts.layoutMethod(badSlots))
        assertNull(SysUiPresentationContracts.islandShowingMethod(badSlots))

        val badBattery = WrongBatteryHost::class.java
        assertNull(SysUiPresentationContracts.batteryHideField(badBattery))
        assertNull(SysUiPresentationContracts.batteryHideMethod(badBattery))
        assertNull(SysUiPresentationContracts.privacyField(badBattery))
    }

    @Test
    fun exactNativeVoidSelectorsRejectNonVoidOverloads() {
        val source = WrongReturnTypeHost::class.java
        assertNull(SysUiPresentationContracts.ignoredSlotsMethod(source, ADD_IGNORED_SLOTS))
        assertNull(SysUiPresentationContracts.measureMethod(source))
        assertNull(SysUiPresentationContracts.layoutMethod(source))
        assertNull(SysUiPresentationContracts.batteryHideMethod(source))
    }
}
