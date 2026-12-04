package com.chaners.guiyuan.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Native removal fallback precedence must not guess unsupported OEM signatures. */
class NativeStatusSlotsFallbackTest {
    @Suppress("UNUSED_PARAMETER")
    private class MultipleFallbacks {
        fun removeIcon(slot: String, tag: Int) {}
        fun removeAllIconsForSlot(slot: String) {}
        fun removeIcon(slot: String) {}
    }

    @Suppress("UNUSED_PARAMETER")
    private open class ParentRemove {
        fun removeIcon(slot: String) {}
    }

    private class InheritedRemove : ParentRemove()

    @Suppress("UNUSED_PARAMETER")
    private class MismatchedRemoval {
        fun removeIcon(slot: Int) {}
        fun removeAllIconsForSlot(slot: String, pipeline: Int) {}
    }

    @Test
    fun slotWideRemovalTakesPrecedenceOverTaggedAndSingleSlotFallbacks() {
        val removal = requireNotNull(NativeStatusSlots.removal(MultipleFallbacks::class.java))
        assertEquals(NativeStatusSlots.RemovalMode.REMOVE_ALL_SLOT, removal.mode)
        assertEquals("removeAllIconsForSlot", removal.method.name)
    }

    @Test
    fun inheritedRemovalIsAvailableWhenConcreteClassDoesNotOverrideIt() {
        val removal = requireNotNull(NativeStatusSlots.removal(InheritedRemove::class.java))
        assertEquals(NativeStatusSlots.RemovalMode.REMOVE_SLOT, removal.mode)
        assertEquals(ParentRemove::class.java, removal.method.declaringClass)
    }

    @Test
    fun unknownOverloadsNeverAuthorizeNativeIconRemoval() {
        assertNull(NativeStatusSlots.removal(MismatchedRemoval::class.java))
    }
}
