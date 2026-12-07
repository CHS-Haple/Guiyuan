package com.chaners.guiyuan.system

import com.chaners.guiyuan.BuildConfig
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/** Shared naming only; document providers and capture owners retain their storage lifecycles. */
internal object GeneratedFileNames {
    private val timeFormat = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)

    /** Only UUID-suffixed automatic shares may enter managed cleanup. */
    fun isManagedShareName(name: String, sharePrefix: String): Boolean =
        Regex(Regex.escape(sharePrefix) +
            "[0-9]{8}-[0-9]+-[0-9]{8}-[0-9]{6}-" +
            "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}[.]txt"
        ).matches(name)

    fun create(
        prefix: String,
        extension: String,
        now: OffsetDateTime = OffsetDateTime.now(),
        unique: Boolean = false,
    ): String {
        val suffix = if (unique) "-${UUID.randomUUID()}" else ""
        return "$prefix${BuildConfig.BUILD_ID}-${now.format(timeFormat)}$suffix$extension"
    }
}
