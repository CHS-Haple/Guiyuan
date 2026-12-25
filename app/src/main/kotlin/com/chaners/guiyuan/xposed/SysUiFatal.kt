package com.chaners.guiyuan.xposed

import java.lang.reflect.InvocationTargetException

// Shared by Preview and SystemUI without loading the Xposed runtime owner.
internal object SysUiFatal {
    fun cause(error: Throwable): Throwable? {
        val cause = (error as? InvocationTargetException)?.targetException ?: error
        return cause.takeIf { it is VirtualMachineError || it is ThreadDeath }
    }

    fun rethrow(error: Throwable) {
        cause(error)?.let { throw it }
    }
}
