package com.chaners.guiyuan.xposed.network

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Manager fields are live native observations; only reflected accessors may be cached. */
class NativeStatusTintWitnessTest {
    private class NativeDispatcher(var mIconTint: Int)

    private class NativeManager(
        var mColor: Int,
        val mDarkIconDispatcher: NativeDispatcher,
    )

    private class DispatcherManager(val mDarkIconDispatcher: NativeDispatcher)

    private open class ManagerParent(private val mColor: Int)

    private class ShadowedManager(color: Int) : ManagerParent(color) {
        @Suppress("unused")
        private val mColor = "wrong-native-field-type"
    }

    @After
    fun reset() {
        NativeStatusTintResolver.resetCaches()
    }

    @Test
    fun liveManagerColorTakesPriorityOverDifferentDispatcherTint() {
        val manager = NativeManager(0xff214365.toInt(), NativeDispatcher(0xffabcdef.toInt()))
        assertEquals(0xff214365.toInt(), NativeStatusTintResolver.resolveManagerFallbackTint(manager))
    }

    @Test
    fun transparentManagerColorFallsBackToVisibleNativeDispatcherTint() {
        val manager = NativeManager(0x00214365, NativeDispatcher(0xffcdef12.toInt()))
        assertEquals(0xffcdef12.toInt(), NativeStatusTintResolver.resolveManagerFallbackTint(manager))
    }

    @Test
    fun noManagerOrTransparentDispatcherNeverInventsAVisibleTint() {
        assertNull(NativeStatusTintResolver.resolveManagerFallbackTint(null))
        assertNull(NativeStatusTintResolver.resolveManagerFallbackTint(Any()))
        assertNull(NativeStatusTintResolver.resolveManagerFallbackTint(
            DispatcherManager(NativeDispatcher(0x00123456)),
        ))
    }

    @Test
    fun cacheKeepsReflectionHandlesButNeverCachesLiveNativeColors() {
        val dispatcher = NativeDispatcher(0xff102030.toInt())
        val manager = NativeManager(0xff405060.toInt(), dispatcher)
        assertEquals(0xff405060.toInt(), NativeStatusTintResolver.resolveManagerFallbackTint(manager))
        manager.mColor = 0xff708090.toInt()
        assertEquals(0xff708090.toInt(), NativeStatusTintResolver.resolveManagerFallbackTint(manager))
        manager.mColor = 0x00000000
        assertEquals(0xff102030.toInt(), NativeStatusTintResolver.resolveManagerFallbackTint(manager))
        dispatcher.mIconTint = 0xff304050.toInt()
        assertEquals(0xff304050.toInt(), NativeStatusTintResolver.resolveManagerFallbackTint(manager))
        NativeStatusTintResolver.resetCaches()
        assertEquals(0xff304050.toInt(), NativeStatusTintResolver.resolveManagerFallbackTint(manager))
    }

    @Test
    fun invalidChildFieldDoesNotHideAnInheritedNativeColorWitness() {
        assertEquals(
            0xff28394a.toInt(),
            NativeStatusTintResolver.resolveManagerFallbackTint(ShadowedManager(0xff28394a.toInt())),
        )
    }

    @Test
    fun invalidTintAreaOrMissingViewCannotClaimLocationAwareAuthority() {
        val manager = NativeManager(0xff102030.toInt(), NativeDispatcher(0xff204060.toInt()))
        assertNull(NativeStatusTintResolver.resolveLocationAwareManagerTint(null, null))
        assertNull(NativeStatusTintResolver.resolveLocationAwareManagerTint(manager, null))
    }
}
