package com.chaners.guiyuan.update

import java.io.IOException
import java.net.HttpURLConnection
import javax.net.ssl.HttpsURLConnection

internal fun isRateLimitMessage(message: String): Boolean =
    message.contains("API rate limit exceeded", ignoreCase = true) ||
        message.contains("secondary rate limit", ignoreCase = true)

internal fun classifyReleaseHttpFailure(
    code: Int,
    remaining: String?,
    retryAfter: String?,
    rateLimitMessage: Boolean,
    resetEpoch: String? = null,
    nowMillis: Long = System.currentTimeMillis(),
): ReleaseCheck.Failed {
    val reason = when {
        code == 404 -> UpdateFailure.NoRelease
        code == 429 || (code == 403 && (remaining == "0" || !retryAfter.isNullOrBlank() || rateLimitMessage)) ->
            UpdateFailure.RateLimited
        code == 403 -> UpdateFailure.AccessDenied
        else -> UpdateFailure.Network
    }
    val retryAt = if (reason == UpdateFailure.RateLimited) {
        rateLimitRetryAt(retryAfter, resetEpoch, nowMillis)
    } else null
    return ReleaseCheck.Failed(reason, code, retryAt)
}

private fun rateLimitRetryAt(retryAfter: String?, resetEpoch: String?, nowMillis: Long): Long? {
    val retryDelay = retryAfter?.toLongOrNull()?.takeIf { it >= 0 }?.let { seconds ->
        runCatching { Math.addExact(nowMillis, Math.multiplyExact(seconds, 1_000L)) }.getOrNull()
    }
    val resetTime = resetEpoch?.toLongOrNull()?.takeIf { it >= 0 }?.let { seconds ->
        runCatching { Math.multiplyExact(seconds, 1_000L) }.getOrNull()
    }
    return listOfNotNull(retryDelay, resetTime).filter { it > nowMillis }.maxOrNull()
}

internal fun releaseHttpFailure(connection: HttpsURLConnection): ReleaseCheck.Failed {
    val code = connection.responseCode
    val remaining = connection.getHeaderField("X-RateLimit-Remaining")
    val message = if (code == HttpURLConnection.HTTP_FORBIDDEN) readErrorBody(connection) else ""
    val primaryLimit = remaining == "0" || message.contains("API rate limit exceeded", ignoreCase = true)
    return classifyReleaseHttpFailure(
        code, remaining, connection.getHeaderField("Retry-After"), isRateLimitMessage(message),
        resetEpoch = connection.getHeaderField("X-RateLimit-Reset").takeIf { primaryLimit },
    )
}

private fun readErrorBody(connection: HttpsURLConnection): String = try {
    connection.errorStream?.use { it.readNBytes(4096).toString(Charsets.UTF_8) }.orEmpty()
} catch (_: IOException) {
    ""
}
