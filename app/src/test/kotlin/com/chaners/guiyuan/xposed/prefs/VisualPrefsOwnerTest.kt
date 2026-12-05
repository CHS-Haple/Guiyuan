package com.chaners.guiyuan.xposed.prefs

import android.content.SharedPreferences
import com.chaners.guiyuan.performance.PERFORMANCE_REQUEST_KEY
import com.chaners.guiyuan.settings.DUAL_SIGNAL_ENABLED_KEY
import com.chaners.guiyuan.settings.NativeFontAxis
import com.chaners.guiyuan.settings.VisualCfg
import java.lang.reflect.InvocationTargetException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class VisualPrefsOwnerTest {
    @After
    fun tearDown() {
        VisualPrefsOwner.unbind()
    }

    @Test
    fun previousBindingCannotOverwriteCurrentConfiguration() {
        val old = FakePreferences(dual = false)
        val next = FakePreferences(dual = true)
        val observed = mutableListOf<VisualCfg>()

        VisualPrefsOwner.bind(old, onChanged = observed::add)
        val stale = old.lastListener
        VisualPrefsOwner.bind(next, onChanged = observed::add)

        assertEquals(0, old.listenerCount)
        assertEquals(1, next.listenerCount)
        assertEquals(listOf(false, true), observed.map { it.dualSignal })

        old.setDual(true)
        stale?.onSharedPreferenceChanged(old, DUAL_SIGNAL_ENABLED_KEY)

        assertEquals(true, VisualPrefsOwner.current().dualSignal)
        assertEquals(listOf(false, true), observed.map { it.dualSignal })
    }

    @Test
    fun unbindRejectsLateCallbacks() {
        val prefs = FakePreferences(dual = true)
        val observed = mutableListOf<VisualCfg>()
        VisualPrefsOwner.bind(prefs, onChanged = observed::add)
        val stale = prefs.lastListener

        VisualPrefsOwner.unbind()
        prefs.setDual(false)
        stale?.onSharedPreferenceChanged(prefs, DUAL_SIGNAL_ENABLED_KEY)

        assertEquals(0, prefs.listenerCount)
        assertEquals(VisualCfg(), VisualPrefsOwner.current())
        assertEquals(listOf(true), observed.map { it.dualSignal })
    }

    @Test
    fun unchangedAndUnrelatedNotificationsDoNotEmit() {
        val prefs = FakePreferences(dual = false)
        val observed = mutableListOf<VisualCfg>()
        VisualPrefsOwner.bind(prefs, onChanged = observed::add)

        prefs.notify("unrelated")
        prefs.notify(DUAL_SIGNAL_ENABLED_KEY)
        assertEquals(listOf(false), observed.map { it.dualSignal })

        prefs.setDual(true)
        prefs.notify(DUAL_SIGNAL_ENABLED_KEY)
        assertEquals(listOf(false, true), observed.map { it.dualSignal })
    }

    @Test
    fun failedVisualDeliveryRollsBackAndCanRetry() {
        val prefs = FakePreferences(dual = false)
        val observed = mutableListOf<Boolean>()
        val failure = IllegalStateException("visual-delivery")
        var reject = true
        VisualPrefsOwner.bind(prefs, onChanged = {
            if (it.dualSignal && reject) throw failure
            observed += it.dualSignal
        })

        assertSame(failure, runCatching { prefs.setDual(true) }.exceptionOrNull())
        assertEquals(false, VisualPrefsOwner.current().dualSignal)
        assertEquals(listOf(false), observed)
        assertEquals(1, prefs.listenerCount)

        reject = false
        prefs.notify(DUAL_SIGNAL_ENABLED_KEY)
        assertEquals(true, VisualPrefsOwner.current().dualSignal)
        assertEquals(listOf(false, true), observed)
    }
}

class VisualPrefsRetirementTest {
    @After
    fun tearDown() {
        VisualPrefsOwner.unbind()
    }

    @Test
    fun reflectedFatalUnregisterFailureEscapesFailedInitialBinding() {
        val prefs = FakePreferences(dual = false)
        val ordinary = IllegalStateException("initial-delivery")
        val fatal = OutOfMemoryError("unregister-fatal")
        prefs.unregisterFailure = InvocationTargetException(fatal)
        try {
            val actual =
                runCatching {
                    VisualPrefsOwner.bind(
                    prefs,
                    onChanged = { throw ordinary },
                )
                }.exceptionOrNull()
            assertSame(fatal, actual)
            assertEquals(VisualCfg(), VisualPrefsOwner.current())
            assertEquals(1, prefs.listenerCount)
        } finally {
            // The failed listener unregister must remain retryable after the fatal.
            prefs.unregisterFailure = null
            VisualPrefsOwner.unbind()
        }
        assertEquals(0, prefs.listenerCount)
    }

    @Test
    fun failedUnregisterBlocksRebindUntilOldListenerLeaves() {
        val old = FakePreferences(dual = false)
        val next = FakePreferences(dual = true)
        val delivered = mutableListOf<Boolean>()
        VisualPrefsOwner.bind(old, onChanged = { delivered += it.dualSignal })

        val failure = IllegalStateException("unregister-visual")
        old.unregisterFailure = failure
        assertSame(failure, runCatching { VisualPrefsOwner.unbind() }.exceptionOrNull())
        assertEquals(1, old.listenerCount)
        old.setDual(true)
        assertEquals(listOf(false), delivered)

        assertSame(
            failure,
            runCatching {
                VisualPrefsOwner.bind(next, onChanged = { delivered += it.dualSignal })
            }.exceptionOrNull(),
        )
        assertEquals(0, next.listenerCount)

        old.unregisterFailure = null
        VisualPrefsOwner.bind(next, onChanged = { delivered += it.dualSignal })
        assertEquals(0, old.listenerCount)
        assertEquals(1, next.listenerCount)
        assertEquals(listOf(false, true), delivered)
    }

    @Test
    fun failedExplicitUnbindDropsStaleVisualSettings() {
        val prefs = FakePreferences(dual = true)
        VisualPrefsOwner.bind(prefs, onChanged = {})
        assertEquals(true, VisualPrefsOwner.current().dualSignal)

        val failure = IllegalStateException("unregister-stale-visual")
        prefs.unregisterFailure = failure
        assertSame(failure, runCatching { VisualPrefsOwner.unbind() }.exceptionOrNull())
        assertEquals(VisualCfg(), VisualPrefsOwner.current())
        assertEquals(1, prefs.listenerCount)

        prefs.unregisterFailure = null
        VisualPrefsOwner.unbind()
        assertEquals(0, prefs.listenerCount)
    }

    @Test
    fun failedInitialDeliveryRetiresListenerAndAllowsRebind() {
        val prefs = FakePreferences(dual = true)
        val failure = IllegalStateException("initial-visual-delivery")
        assertSame(
            failure,
            runCatching { VisualPrefsOwner.bind(prefs, onChanged = { throw failure }) }
                .exceptionOrNull(),
        )
        assertEquals(0, prefs.listenerCount)
        assertEquals(VisualCfg(), VisualPrefsOwner.current())

        val observed = mutableListOf<Boolean>()
        VisualPrefsOwner.bind(prefs, onChanged = { observed += it.dualSignal })
        assertEquals(listOf(true), observed)
        assertEquals(1, prefs.listenerCount)
    }

    @Test
    fun ordinaryCleanupFailureIsSuppressedAndRetirementCanRetry() {
        val prefs = FakePreferences(dual = true)
        val failure = IllegalStateException("initial-delivery")
        val cleanup = IllegalStateException("unregister")
        prefs.unregisterFailure = cleanup
        try {
            assertSame(
                failure,
                runCatching { VisualPrefsOwner.bind(prefs, onChanged = { throw failure }) }
                    .exceptionOrNull(),
            )
            assertEquals(listOf(cleanup), failure.suppressed.toList())
            assertEquals(VisualCfg(), VisualPrefsOwner.current())
            assertEquals(1, prefs.listenerCount)
        } finally {
            prefs.unregisterFailure = null
            VisualPrefsOwner.unbind()
        }
        assertEquals(0, prefs.listenerCount)
    }
}

class VisualPrefsRequestTest {
    @After
    fun tearDown() {
        VisualPrefsOwner.unbind()
    }

    @Test
    fun fontAxisRequestOnlyNotifiesTheBoundGeneration() {
        val old = FakePreferences(dual = false)
        val next = FakePreferences(dual = false)
        val seen = mutableListOf<VisualCfg>()
        var requests = 0
        VisualPrefsOwner.bind(old, onAxisRequest = { requests++ }, onChanged = seen::add)

        old.requestAxis(100L)
        old.notify(NativeFontAxis.REQUEST_KEY)
        assertEquals(1, requests)
        assertEquals(1, seen.size)

        val stale = old.lastListener
        VisualPrefsOwner.bind(next, onAxisRequest = { requests++ }, onChanged = seen::add)
        old.requestAxis(101L)
        stale?.onSharedPreferenceChanged(old, NativeFontAxis.REQUEST_KEY)
        assertEquals(1, requests)

        next.requestAxis(102L)
        assertEquals(2, requests)
        assertEquals(2, seen.size)
    }

    @Test
    fun requestWrittenBeforeBindIsDeliveredOnce() {
        val prefs = FakePreferences(dual = false)
        prefs.requestAxis(200L)
        var requests = 0

        VisualPrefsOwner.bind(prefs, onAxisRequest = { requests++ }, onChanged = {})
        assertEquals(1, requests)

        prefs.notify(NativeFontAxis.REQUEST_KEY)
        assertEquals(1, requests)

        prefs.requestAxis(201L)
        assertEquals(2, requests)
        VisualPrefsOwner.unbind()

        // Rebinding must resynchronize a pending request in this new owner generation.
        VisualPrefsOwner.bind(prefs, onAxisRequest = { requests++ }, onChanged = {})
        assertEquals(3, requests)
    }

    @Test
    fun failedAxisRequestCanRetrySameId() {
        val prefs = FakePreferences(dual = false)
        val failure = IllegalStateException("axis-request")
        var deliveries = 0
        VisualPrefsOwner.bind(
            prefs,
            onAxisRequest = {
                deliveries++
                if (deliveries == 1) throw failure
            },
            onChanged = {},
        )
        assertSame(
            failure,
            runCatching { prefs.requestAxis(300L) }.exceptionOrNull(),
        )
        prefs.notify(NativeFontAxis.REQUEST_KEY)
        assertEquals(2, deliveries)
        prefs.notify(NativeFontAxis.REQUEST_KEY)
        assertEquals(2, deliveries)
    }

    @Test
    fun performanceRequestsUseExistingPreferenceListenerAndIgnoreRetiredOwners() {
        val old = FakePreferences(dual = false)
        val next = FakePreferences(dual = true)
        val received = mutableListOf<String?>()
        val beforeBind = "before-bind"
        val firstRequest = "first"
        old.setPerformance(beforeBind)

        VisualPrefsOwner.bind(
            old,
            onPerformanceRequest = received::add,
            onChanged = {},
        )
        assertEquals(listOf(beforeBind), received)
        assertEquals(1, old.listenerCount)

        old.setPerformance(firstRequest)
        assertEquals(listOf(beforeBind, firstRequest), received)
        val stale = old.lastListener
        VisualPrefsOwner.bind(
            next,
            onPerformanceRequest = received::add,
            onChanged = {},
        )
        assertEquals(0, old.listenerCount)
        assertEquals(1, next.listenerCount)
        assertEquals(listOf(beforeBind, firstRequest, null), received)

        stale?.onSharedPreferenceChanged(old, PERFORMANCE_REQUEST_KEY)
        assertEquals(listOf(beforeBind, firstRequest, null), received)
        next.setPerformance("second")
        assertEquals(listOf(beforeBind, firstRequest, null, "second"), received)
    }
}

// Android SharedPreferences requires this full method surface in a test double.
@Suppress("TooManyFunctions")
private class FakePreferences(private var dual: Boolean) : SharedPreferences {
    private val listeners =
        linkedSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

    var lastListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
        private set

    var unregisterFailure: Throwable? = null
    private var requestId = 0L
    private var performanceRequest: String? = null

    fun setPerformance(value: String?) {
        performanceRequest = value
        notify(PERFORMANCE_REQUEST_KEY)
    }

    fun requestAxis(id: Long) {
        requestId = id
        notify(NativeFontAxis.REQUEST_KEY)
    }

    val listenerCount: Int
        get() = listeners.size

    fun setDual(value: Boolean) {
        dual = value
        notify(DUAL_SIGNAL_ENABLED_KEY)
    }

    fun notify(key: String?) {
        listeners.toList().forEach { it.onSharedPreferenceChanged(this, key) }
    }

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) {
        if (listener != null) {
            listeners += listener
            lastListener = listener
        }
    }

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) {
        unregisterFailure?.let { throw it }
        if (listener != null) listeners -= listener
    }

    override fun getBoolean(key: String?, defValue: Boolean): Boolean =
        if (key == DUAL_SIGNAL_ENABLED_KEY) dual else defValue

    override fun getAll(): MutableMap<String, *> =
        mutableMapOf<String, Any>(DUAL_SIGNAL_ENABLED_KEY to dual)

    override fun contains(key: String?): Boolean = key == DUAL_SIGNAL_ENABLED_KEY
    override fun getString(key: String?, defValue: String?): String? =
        if (key == PERFORMANCE_REQUEST_KEY) performanceRequest else defValue
    override fun getStringSet(
        key: String?,
        defValues: MutableSet<String>?,
    ): MutableSet<String>? = defValues

    override fun getInt(key: String?, defValue: Int): Int = defValue
    override fun getLong(key: String?, defValue: Long): Long =
        if (key == NativeFontAxis.REQUEST_KEY) requestId else defValue
    override fun getFloat(key: String?, defValue: Float): Float = defValue
    override fun edit(): SharedPreferences.Editor =
        throw UnsupportedOperationException("Not required")
}
