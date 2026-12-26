package com.chaners.guiyuan.update

import java.io.IOException
import java.net.HttpURLConnection
import javax.net.ssl.HttpsURLConnection

internal fun isRateLimitMessage(message: String): Boolean =
    message.contains("API rate limit exceeded", ignoreCase = true) ||
        message.contains("secondary rate limit", ignoreCase = true)

internal data class ReleaseRateLimitHeaders(
    val remaining: String? = null,
    val retryAfter: String? = null,
    val resetEpoch: String? = null,
)

internal fun classifyReleaseHttpFailure(
    code: Int,
    headers: ReleaseRateLimitHeaders,
    rateLimitMessage: Boolean,
    nowMillis: Long = System.currentTimeMillis(),
): ReleaseCheck.Failed {
    val reason = when {
        code == 404 || code == 410 -> UpdateFailure.NoRelease
        code == 429 || (code == 403 && (headers.remaining == "0" || !headers.retryAfter.isNullOrBlank() || rateLimitMessage)) ->
            UpdateFailure.RateLimited
        code == 401 || code == 403 -> UpdateFailure.AccessDenied
        code == 408 || code in 500..599 -> UpdateFailure.Network
        else -> UpdateFailure.InvalidRelease
    }
    val retryAt = if (reason == UpdateFailure.RateLimited) {
        rateLimitRetryAt(headers.retryAfter, headers.resetEpoch, nowMillis)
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
        code,
        ReleaseRateLimitHeaders(
            remaining = remaining,
            retryAfter = connection.getHeaderField("Retry-After"),
            resetEpoch = connection.getHeaderField("X-RateLimit-Reset").takeIf { primaryLimit },
        ),
        isRateLimitMessage(message),
    )
}

private fun readErrorBody(connection: HttpsURLConnection): String = try {
    connection.errorStream?.use { it.readNBytes(4096).toString(Charsets.UTF_8) }.orEmpty()
} catch (_: IOException) {
    ""
}
