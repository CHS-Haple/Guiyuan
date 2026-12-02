package com.chaners.guiyuan.xposed

import java.lang.reflect.InvocationTargetException

// Reflection wrappers do not turn VM-fatal errors into recoverable failures.
internal object SysUiFatal {
    fun cause(error: Throwable): Throwable? {
        val cause = (error as? InvocationTargetException)?.targetException ?: error
        return cause.takeIf { it is VirtualMachineError || it is ThreadDeath }
    }

    fun rethrow(error: Throwable) {
        cause(error)?.let { throw it }
    }
}
