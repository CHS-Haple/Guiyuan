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
    fun requestHome(): Boolean
    fun externalHostVisible(): Boolean
}

internal class AndroidPerformanceSessionEnvironment(
    private val context: Context,
    private val readConfig: () -> RuntimeSnapshot,
    private val isHostVisible: () -> Boolean,
) : PerformanceSessionEnvironment {
    override fun readTimeout() = PerformanceEnvironment.screenOffTimeoutMs(context)
    override fun interactive() = PerformanceEnvironment.isInteractive(context)
    override fun observeInterruptions(onInterrupt: (PerformanceInterruption) -> Unit) =
        PerformanceEnvironment.observeInterruptions(context, onInterrupt)
    override fun conditions() = PerformanceEnvironment.snapshot(context)
    override fun config() = readConfig()
    override fun requestHome() = PerformanceEnvironment.requestHome(context)
    override fun externalHostVisible() = isHostVisible()
}

/** Runtime activity access is only available with its application context. */
internal data class PerformanceRuntimeAccess(val context: Context, val activityClient: PerformanceActivityClient)
