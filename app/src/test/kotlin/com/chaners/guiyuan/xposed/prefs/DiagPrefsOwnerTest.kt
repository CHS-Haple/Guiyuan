package com.chaners.guiyuan.xposed.prefs

import android.content.SharedPreferences
import com.chaners.guiyuan.settings.DIAG_LEVEL_KEY
import com.chaners.guiyuan.settings.DIAG_SNAPSHOT_REQUEST_KEY
import com.chaners.guiyuan.settings.DiagLevel
import java.lang.reflect.InvocationTargetException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Test

class DiagPrefsOwnerTest {
    @After
    fun tearDown() {
        DiagPrefsOwner.unbind()
    }

    @Test
    fun bindPropagatesDetail() {
        val prefs = FakePreferences()
        val observed = mutableListOf<Boolean>()

        val result =
            DiagPrefsOwner.bind(
                prefs = prefs,
                forceDetailed = false,
                onChanged = observed::add,
            )

        assertFalse(result.detailed)
        assertTrue(DiagPrefsOwner.isBound)
        assertEquals(1, prefs.listenerCount)
        assertEquals(listOf(false), observed)

        prefs.setLevel(DiagLevel.Detailed.name)

        assertEquals(listOf(false, true), observed)
    }

    @Test
    fun healthRequestDoesNotReplayOrChangeDiagnosticLevel() {
        val prefs = FakePreferences()
        prefs.requestSnapshot("old")
        val levels = mutableListOf<Boolean>()
        val requests = mutableListOf<String>()
        DiagPrefsOwner.bind(
            prefs, forceDetailed = false,
            onSnapshotRequested = requests::add,
            onChanged = levels::add,
        )
        assertTrue(requests.isEmpty())
        prefs.requestSnapshot("fresh")
        prefs.requestSnapshot(null)
        assertEquals(listOf("fresh"), requests)
        assertEquals(listOf(false), levels)

        val stale = prefs.lastListener
        DiagPrefsOwner.unbind()
        prefs.requestSnapshot("late")
        stale?.onSharedPreferenceChanged(prefs, DIAG_SNAPSHOT_REQUEST_KEY)
        assertEquals(listOf("fresh"), requests)
    }

    @Test
    fun clearingPreferenceReturnsToGeneral() {
        val prefs = FakePreferences()
        val observed = mutableListOf<Boolean>()
        DiagPrefsOwner.bind(prefs, forceDetailed = false, onChanged = observed::add)

        prefs.setLevel(DiagLevel.Detailed.name)
        prefs.clearLevel()

        assertEquals(listOf(false, true, false), observed)
        assertEquals(1, prefs.listenerCount)
    }

    @Test
    fun unbindRejectsStaleCallback() {
        val prefs = FakePreferences()
        val observed = mutableListOf<Boolean>()

        DiagPrefsOwner.bind(
            prefs = prefs,
            forceDetailed = false,
            onChanged = observed::add,
        )
        val staleListener = prefs.lastListener

        DiagPrefsOwner.unbind()

        assertFalse(DiagPrefsOwner.isBound)
        assertEquals(0, prefs.listenerCount)

        prefs.setRaw(DiagLevel.Detailed.name)
        staleListener?.onSharedPreferenceChanged(
            prefs,
            DIAG_LEVEL_KEY,
        )

        assertEquals(listOf(false), observed)
    }

    @Test
    fun rebindingDropsOldListenerAndReadsNewPreferences() {
        val old = FakePreferences()
        val next = FakePreferences()
        val observed = mutableListOf<Boolean>()

        DiagPrefsOwner.bind(old, forceDetailed = false, onChanged = observed::add)
        val stale = old.lastListener
        next.setRaw(DiagLevel.Detailed.name)
        DiagPrefsOwner.bind(next, forceDetailed = false, onChanged = observed::add)

        assertEquals(0, old.listenerCount)
        assertEquals(1, next.listenerCount)

        old.setRaw(DiagLevel.Detailed.name)
        stale?.onSharedPreferenceChanged(old, DIAG_LEVEL_KEY)
        assertEquals(listOf(false, true), observed)

        next.setLevel(DiagLevel.General.name)
        assertEquals(listOf(false, true, false), observed)
    }

    @Test
    fun failedInitialCallbackReleasesPreferenceListener() {
        val prefs = FakePreferences()
        val failure = IllegalStateException("initial callback failed")
        val thrown = runCatching {
            DiagPrefsOwner.bind(
                prefs = prefs,
                forceDetailed = false,
                onChanged = { throw failure },
            )
        }.exceptionOrNull()

        assertEquals(failure, thrown)
        assertFalse(DiagPrefsOwner.isBound)
        assertEquals(0, prefs.listenerCount)

        prefs.setRaw(DiagLevel.Detailed.name)
        prefs.lastListener?.onSharedPreferenceChanged(prefs, DIAG_LEVEL_KEY)
        assertFalse(DiagPrefsOwner.isBound)
    }

    @Test
    fun reflectedFatalUnregisterFailureEscapesFailedInitialBinding() {
        val prefs = FakePreferences()
        val ordinary = IllegalStateException("initial-delivery")
        val fatal = OutOfMemoryError("unregister-fatal")
        prefs.unregisterFailure = InvocationTargetException(fatal)
        try {
            val actual =
                runCatching {
                    DiagPrefsOwner.bind(
                    prefs = prefs,
                    forceDetailed = false,
                    onChanged = { throw ordinary },
                )
                }.exceptionOrNull()
            assertSame(fatal, actual)
            assertFalse(DiagPrefsOwner.isBound)
            assertEquals(1, prefs.listenerCount)
        } finally {
            // The failed listener unregister must remain retryable after the fatal.
            prefs.unregisterFailure = null
            DiagPrefsOwner.unbind()
        }
        assertEquals(0, prefs.listenerCount)
    }

    @Test
    fun devProbeForcesDetail() {
        val prefs = FakePreferences()
        val observed = mutableListOf<Boolean>()

        val result =
            DiagPrefsOwner.bind(
                prefs = prefs,
                forceDetailed = true,
                onChanged = observed::add,
            )

        assertTrue(result.detailed)
        assertEquals(listOf(true), observed)

        prefs.setLevel(DiagLevel.General.name)

        assertEquals(listOf(true, true), observed)
    }

    @Test
    fun failedUnregisterKeepsOldListenerUntilNewBindingCanStart() {
        val old = FakePreferences()
        val next = FakePreferences()
        next.setRaw(DiagLevel.Detailed.name)
        val delivered = mutableListOf<Boolean>()
        DiagPrefsOwner.bind(old, forceDetailed = false, onChanged = delivered::add)

        val failure = IllegalStateException("unregister-diagnostic")
        old.unregisterFailure = failure
        assertSame(failure, runCatching { DiagPrefsOwner.unbind() }.exceptionOrNull())
        assertFalse(DiagPrefsOwner.isBound)
        assertEquals(1, old.listenerCount)
        old.setLevel(DiagLevel.Detailed.name)
        assertEquals(listOf(false), delivered)

        assertSame(
            failure,
            runCatching {
                DiagPrefsOwner.bind(next, forceDetailed = false, onChanged = delivered::add)
            }.exceptionOrNull(),
        )
        assertEquals(0, next.listenerCount)

        old.unregisterFailure = null
        DiagPrefsOwner.bind(next, forceDetailed = false, onChanged = delivered::add)
        assertEquals(0, old.listenerCount)
        assertEquals(1, next.listenerCount)
        assertEquals(listOf(false, true), delivered)
    }

    // Android SharedPreferences requires this full method surface in a test double.
    @Suppress("TooManyFunctions")
    private class FakePreferences : SharedPreferences {
        private var level: String = DiagLevel.General.name
        private var snapshotRequest: String? = null
        private val listeners =
            linkedSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

        var lastListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
            private set

        var unregisterFailure: Throwable? = null

        val listenerCount: Int
            get() = listeners.size

        fun setLevel(value: String) {
            level = value
            listeners.toList().forEach { listener ->
                listener.onSharedPreferenceChanged(
                    this,
                    DIAG_LEVEL_KEY,
                )
            }
        }

        fun requestSnapshot(value: String?) {
            snapshotRequest = value
            listeners.toList().forEach { it.onSharedPreferenceChanged(this, DIAG_SNAPSHOT_REQUEST_KEY) }
        }

        fun setRaw(value: String) {
            level = value
        }

        fun clearLevel() {
            level = DiagLevel.General.name
            listeners.toList().forEach { it.onSharedPreferenceChanged(this, null) }
        }

        override fun getString(
            key: String?,
            defValue: String?,
        ): String? =
            when (key) {
                DIAG_LEVEL_KEY -> level
                DIAG_SNAPSHOT_REQUEST_KEY -> snapshotRequest ?: defValue
                else -> defValue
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
            if (listener != null) {
                listeners -= listener
            }
        }

        override fun getAll(): MutableMap<String, *> = mutableMapOf<String, Any?>()

        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = defValues

        override fun getInt(
            key: String?,
            defValue: Int,
        ): Int = defValue

        override fun getLong(
            key: String?,
            defValue: Long,
        ): Long = defValue

        override fun getFloat(
            key: String?,
            defValue: Float,
        ): Float = defValue

        override fun getBoolean(
            key: String?,
            defValue: Boolean,
        ): Boolean = defValue

        override fun contains(key: String?): Boolean = key == DIAG_LEVEL_KEY

        override fun edit(): SharedPreferences.Editor =
            throw UnsupportedOperationException("not needed by this test")
    }
}
