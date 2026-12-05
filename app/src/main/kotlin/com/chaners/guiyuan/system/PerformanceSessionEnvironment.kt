package com.chaners.guiyuan.system

import android.content.Context
import com.chaners.guiyuan.settings.RuntimeSnapshot

/** Read-only scene and environment observations scoped to a performance session. */
internal interface PerformanceSessionEnvironment {
    fun readTimeout(): Long?
    fun interactive(): Boolean
    fun observeInterruptions(onInterrupt: (PerformanceInterruption) -> Unit): AutoCloseable
    fun conditions(): PerformanceConditions?
    fun config(): RuntimeSnapshot?
}

internal class AndroidPerformanceSessionEnvironment(
    private val context: Context,
    private val readConfig: () -> RuntimeSnapshot,
) : PerformanceSessionEnvironment {
    override fun readTimeout() = PerformanceEnvironment.screenOffTimeoutMs(context)
    override fun interactive() = PerformanceEnvironment.isInteractive(context)
    override fun observeInterruptions(onInterrupt: (PerformanceInterruption) -> Unit) =
        PerformanceEnvironment.observeInterruptions(context, onInterrupt)
    override fun conditions() = PerformanceEnvironment.snapshot(context)
    override fun config() = readConfig()
}

/** Runtime activity access is only available with its application context. */
internal data class PerformanceRuntimeAccess(val context: Context, val activityClient: PerformanceActivityClient)
