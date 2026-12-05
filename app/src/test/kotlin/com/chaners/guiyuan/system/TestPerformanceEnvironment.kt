package com.chaners.guiyuan.system

import com.chaners.guiyuan.settings.RuntimeSnapshot

internal class TestPerformanceEnvironment : PerformanceSessionEnvironment {
    var timeout: () -> Long? = { 120_000L }
    var screenInteractive: () -> Boolean = { true }
    var observation: ((PerformanceInterruption) -> Unit) -> AutoCloseable = { AutoCloseable {} }
    var readConditions: () -> PerformanceConditions? = { null }
    var readConfig: () -> RuntimeSnapshot? = { null }
    var launchHome: () -> Boolean = { true }
    var hostVisible: () -> Boolean = { false }

    override fun readTimeout() = timeout()
    override fun interactive() = screenInteractive()
    override fun observeInterruptions(onInterrupt: (PerformanceInterruption) -> Unit) = observation(onInterrupt)
    override fun conditions() = readConditions()
    override fun config() = readConfig()
    override fun requestHome() = launchHome()
    override fun externalHostVisible() = hostVisible()
}
