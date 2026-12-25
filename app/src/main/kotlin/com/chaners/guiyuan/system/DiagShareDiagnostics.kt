package com.chaners.guiyuan.system

import android.util.Log
import com.chaners.guiyuan.BuildConfig

// Debug-only failure logs for the report share transport.
internal object DiagShareDiagnostics {
    private const val LOG_TAG = "CombinedStatusShare"

    fun logChooserFailure(error: Throwable) {
        if (!BuildConfig.DEBUG) return
        Log.e(LOG_TAG, "chooser launch=failed error=${error.javaClass.simpleName} message=${error.message.orEmpty()}")
    }

    fun logPrepareFailure(error: Throwable) {
        val message =
            "prepare transport=mediaStore result=failed " +
                "error=${error.javaClass.simpleName} message=${error.message.orEmpty()}"
        Log.e(LOG_TAG, message)
    }

    fun logCleanupFailure(error: Throwable) {
        val message =
            "cleanup transport=mediaStore result=failed " +
                "error=${error.javaClass.simpleName}"
        Log.w(LOG_TAG, message)
    }
}
