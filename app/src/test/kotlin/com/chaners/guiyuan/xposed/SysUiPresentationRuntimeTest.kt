package com.chaners.guiyuan.xposed

import java.lang.reflect.InvocationTargetException
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

private const val TEST_DIAGNOSTIC_TAG = "Guiyuan[Test]"
private const val OPTIONAL_FAILURE_MESSAGE = "optional"

class SysUiPresentationRuntimeTest {
    @Test
    fun passiveDiagnosticSuppressesNonfatalButRetainsWrappedFatal() {
        SysUiPresentationRuntime.emitPassiveDiagnostic {
            throw IllegalStateException("diagnostic-logging-failed")
        }
        val fatal = OutOfMemoryError("diagnostic-fatal")
        assertSame(
            fatal,
            runCatching {
                SysUiPresentationRuntime.emitPassiveDiagnostic {
                    throw InvocationTargetException(fatal)
                }
            }.exceptionOrNull(),
        )
    }

    @Test
    fun diagnosticWarningReceiptDoesNotDisableLaterEventsOrSwallowFatalErrors() {
        val warned = AtomicBoolean(false)
        SysUiPresentationRuntime.emitPassiveDiagnostic(warned, TEST_DIAGNOSTIC_TAG) {
            throw IllegalStateException("diagnostic")
        }
        assertEquals(true, warned.get())
        var delivered = false
        SysUiPresentationRuntime.emitPassiveDiagnostic(warned, TEST_DIAGNOSTIC_TAG) {
            delivered = true
        }
        assertEquals(true, delivered)
        val fatal = OutOfMemoryError("diagnostic-fatal")
        assertSame(
            fatal,
            runCatching {
                SysUiPresentationRuntime.emitPassiveDiagnostic(warned, TEST_DIAGNOSTIC_TAG) {
                    throw InvocationTargetException(fatal)
                }
            }.exceptionOrNull(),
        )
    }

    @Test
    fun optionalNativeReadDistinguishesAbsenceFromSuccessfulLookup() {
        assertEquals(
            "native-field",
            SysUiPresentationRuntime.optionalNativeRead { "native-field" },
        )
        assertNull(
            SysUiPresentationRuntime.optionalNativeRead<String> {
                throw NoSuchFieldException("missing")
            },
        )
        assertNull(
            SysUiPresentationRuntime.optionalNativeRead<String> {
                throw InvocationTargetException(IllegalStateException(OPTIONAL_FAILURE_MESSAGE))
            },
        )
    }

    @Test
    fun optionalGeometryQueryFallsBackWithoutTreatingFatalAsFalse() {
        val known = SysUiPresentationRuntime.optionalNativeRead { true } == true
        val unavailable =
            SysUiPresentationRuntime.optionalNativeRead<Boolean> {
                throw IllegalStateException("location-unavailable")
            } == true
        assertEquals(true, known)
        assertEquals(false, unavailable)

        val fatal = OutOfMemoryError("geometry")
        assertSame(
            fatal,
            runCatching {
                SysUiPresentationRuntime.optionalNativeRead<Boolean> {
                    throw InvocationTargetException(fatal)
                } == true
            }.exceptionOrNull(),
        )
    }

    @Test
    fun optionalNativeReadPreservesDirectAndReflectedFatalErrors() {
        for (fatal in listOf<Throwable>(ThreadDeath(), OutOfMemoryError("native"))) {
            assertSame(
                fatal,
                runCatching {
                    SysUiPresentationRuntime.optionalNativeRead<String> { throw fatal }
                }.exceptionOrNull(),
            )
            assertSame(
                fatal,
                runCatching {
                    SysUiPresentationRuntime.optionalNativeRead<String> {
                        throw InvocationTargetException(fatal)
                    }
                }.exceptionOrNull(),
            )
        }
    }

    @Test
    fun sharedFatalRethrowPreservesDirectAndReflectedOriginalErrors() {
        for (fatal in listOf<Throwable>(ThreadDeath(), OutOfMemoryError("source-fatal"))) {
            assertSame(
                fatal,
                runCatching { SysUiFatal.rethrow(fatal) }.exceptionOrNull(),
            )
            assertSame(
                fatal,
                runCatching {
                    SysUiFatal.rethrow(InvocationTargetException(fatal))
                }.exceptionOrNull(),
            )
        }
        SysUiFatal.rethrow(IllegalArgumentException(OPTIONAL_FAILURE_MESSAGE))
        SysUiFatal.rethrow(InvocationTargetException(NoSuchMethodException(OPTIONAL_FAILURE_MESSAGE)))
    }

    @Test
    fun fatalClassificationCanPreserveTheOriginalNativeExceptionForTheCaller() {
        val fatal = OutOfMemoryError("native")
        val wrapped = InvocationTargetException(fatal)
        assertSame(fatal, SysUiFatal.cause(wrapped))
        assertSame(fatal, SysUiFatal.cause(fatal))
        assertNull(SysUiFatal.cause(InvocationTargetException(NoSuchMethodException(OPTIONAL_FAILURE_MESSAGE))))
        assertNull(SysUiFatal.cause(InvocationTargetException(wrapped)))
    }

}

// Distinguish installation transactions from optional native read and diagnostic contracts.
class SysUiHookInstallContractTest {
    @Test
    fun hookInstallRunsOnceOnSuccessWithoutFallback() {
        var installCalls = 0
        var fallbackCalls = 0
        val count =
            SysUiPresentationRuntime.attemptHookInstall {
                installCalls++
                3
            }.getOrElse {
                fallbackCalls++
                0
            }
        assertEquals(3, count)
        assertEquals(1, installCalls)
        assertEquals(0, fallbackCalls)
    }

    @Test
    fun hookInstallFailureUsesOnlyItsNonfatalNativeFallback() {
        val missing = IllegalStateException("missing-hook")
        var installCalls = 0
        var fallbackCalls = 0
        val count =
            SysUiPresentationRuntime.attemptHookInstall<Int> {
                installCalls++
                throw missing
            }.getOrElse { error ->
                assertSame(missing, error)
                fallbackCalls++
                -1
            }
        assertEquals(-1, count)
        assertEquals(1, installCalls)
        assertEquals(1, fallbackCalls)
    }

    @Test
    fun hookInstallDirectAndReflectedFatalsNeverReachFallback() {
        for (fatal in listOf<Throwable>(ThreadDeath(), OutOfMemoryError("hook-install"))) {
            for (error in listOf(fatal, InvocationTargetException(fatal))) {
                var fallbackCalls = 0
                val thrown =
                    runCatching {
                        SysUiPresentationRuntime.attemptHookInstall<Int> {
                            throw error
                        }.getOrElse {
                            fallbackCalls++
                            0
                        }
                    }.exceptionOrNull()
                assertSame(fatal, thrown)
                assertEquals(0, fallbackCalls)
            }
        }
    }

    @Test
    fun ordinaryInstallFailureAllowsFeatureNativeFallback() {
        SysUiPresentationRuntime.throwIfFatal(IllegalStateException("missing-contract"))
    }

    @Test
    fun fatalInstallErrorsKeepTheirIdentity() {
        val errors = listOf<Throwable>(ThreadDeath(), OutOfMemoryError("fatal-install"))
        errors.forEach { error ->
            val direct =
                runCatching { SysUiPresentationRuntime.throwIfFatal(error) }.exceptionOrNull()
            val wrapped =
                runCatching {
                    SysUiPresentationRuntime.throwIfFatal(InvocationTargetException(error))
                }.exceptionOrNull()
            assertSame(error, direct)
            assertSame(error, wrapped)
        }
        SysUiPresentationRuntime.throwIfFatal(
            InvocationTargetException(IllegalStateException("ordinary-install")),
        )
    }
}
