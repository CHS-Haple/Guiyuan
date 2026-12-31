package com.chaners.guiyuan

import android.app.Application
import android.os.RemoteException
import io.github.libxposed.service.XposedService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

private const val API_GETTER = "getApiVersion"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class GyApplicationServiceTest {
    @Test
    fun unavailableApiDoesNotEscapeOrAcquireOperationOwnership() {
        val calls = mutableListOf<String>()
        val app = applicationWithService { method ->
            calls += method
            throw RemoteException("service disconnected")
        }

        assertNull(app.enabledScopes())
        assertFalse(app.requestSysUiScope { error("No request was accepted") })
        assertFalse(app.hotReloadSysUi())
        assertFalse(app.scopeRequestActive)
        assertFalse(app.hotReloadActive)
        assertTrue(app.canRestartScopes())
        assertEquals(List(3) { API_GETTER }, calls)
    }

    @Test
    fun oldApiDoesNotQueryNewServiceContracts() {
        val calls = mutableListOf<String>()
        val app = applicationWithService { method ->
            calls += method
            101
        }

        assertNull(app.enabledScopes())
        assertFalse(app.requestSettingsScope { error("No request was accepted") })
        assertFalse(app.hotReloadSysUi())
        assertTrue(app.canRestartScopes())
        assertEquals(List(3) { API_GETTER }, calls)
    }

    @Test
    fun availableServiceStillProvidesAuthoritativeScope() {
        val app = applicationWithService { method ->
            when (method) {
                API_GETTER -> 102
                "getScope" -> listOf("com.android.settings")
                else -> error("Unexpected call: $method")
            }
        }

        assertEquals(setOf("com.android.settings"), app.enabledScopes())
        assertTrue(app.settingsInScope())
    }

    // Exercise the real libxposed Binder wrapper without registering a framework service.
    private fun applicationWithService(handle: (String) -> Any?): GyApplication {
        val constructor = XposedService::class.java.declaredConstructors.single()
        val binderType = constructor.parameterTypes.single()
        val remote = Proxy.newProxyInstance(binderType.classLoader, arrayOf(binderType)) { _, method, _ ->
            handle(method.name)
        }
        constructor.isAccessible = true
        val service = constructor.newInstance(remote) as XposedService
        return GyApplication().also { app ->
            GyApplication::class.java.getDeclaredField("xposedService").apply {
                isAccessible = true
                set(app, service)
            }
        }
    }
}
